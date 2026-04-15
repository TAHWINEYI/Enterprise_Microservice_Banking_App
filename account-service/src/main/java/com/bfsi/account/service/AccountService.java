package com.bfsi.account.service;

import com.bfsi.account.exception.AccountException;
import com.bfsi.account.model.Account;
import com.bfsi.account.repository.AccountRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.retry.annotation.Backoff;
import org.springframework.retry.annotation.Retryable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class AccountService {

    private static final String BALANCE_KEY_PREFIX = "balance:";
    private static final Duration CACHE_TTL = Duration.ofMinutes(5);

    private final AccountRepository accountRepository;
    private final StringRedisTemplate redisTemplate;

    // ─── Queries ───────────────────────────────────────────────────────────

    public AccountResponse getAccount(String accountId) {
        Account account = findOrThrow(accountId);
        return AccountResponse.from(account);
    }

    public List<AccountResponse> getAllAccounts() {
        return accountRepository.findAll().stream()
            .map(AccountResponse::from)
            .toList();
    }

    /**
     * Cache-aside pattern: check Redis first, fall back to PostgreSQL.
     * Balance is a hot read path — caching reduces DB load significantly.
     */
    public BalanceResponse getBalance(String accountId) {
        String cacheKey = BALANCE_KEY_PREFIX + accountId;
        String cached   = redisTemplate.opsForValue().get(cacheKey);

        if (cached != null) {
            log.debug("[ACCT] Cache hit for accountId={}", accountId);
            Account account = findOrThrow(accountId);
            return BalanceResponse.builder()
                .accountId(accountId)
                .accountNumber(account.getAccountNumber())
                .balance(new BigDecimal(cached))
                .currency(account.getCurrency())
                .source("cache")
                .build();
        }

        log.debug("[ACCT] Cache miss for accountId={} — loading from DB", accountId);
        Account account = findOrThrow(accountId);
        cacheBalance(accountId, account.getBalance());

        return BalanceResponse.builder()
            .accountId(accountId)
            .accountNumber(account.getAccountNumber())
            .balance(account.getBalance())
            .currency(account.getCurrency())
            .source("database")
            .build();
    }

    // ─── Mutations ─────────────────────────────────────────────────────────

    @Transactional
    public AccountResponse createAccount(CreateAccountRequest request) {
        String accountNumber = generateAccountNumber();

        Account account = Account.builder()
            .accountNumber(accountNumber)
            .ownerName(request.getOwnerName())
            .email(request.getEmail().toLowerCase().trim())
            .balance(request.getInitialBalance())
            .currency(request.getCurrency().toUpperCase())
            .status(Account.AccountStatus.ACTIVE)
            .build();

        Account saved = accountRepository.save(account);
        log.info("[ACCT] Created account={} for owner={}", saved.getAccountNumber(), saved.getOwnerName());
        return AccountResponse.from(saved);
    }

    /**
     * ACID-compliant debit/credit.
     *
     * Isolation level SERIALIZABLE prevents phantom reads.
     * Accounts are locked in a canonical order (by id ASC) to prevent deadlocks
     * when two concurrent transfers involve the same pair of accounts.
     *
     * Retryable on optimistic lock failure — automatically retries up to 3 times
     * with exponential backoff before propagating the exception.
     */
    @Transactional(isolation = Isolation.SERIALIZABLE)
    @Retryable(
        retryFor  = ObjectOptimisticLockingFailureException.class,
        maxAttempts = 3,
        backoff     = @Backoff(delay = 50, multiplier = 2)
    )
    public void transfer(String fromId, String toId, BigDecimal amount) {
        log.info("[ACCT] Transfer start: from={}, to={}, amount={}", fromId, toId, amount);

        // Lock in canonical order to avoid deadlock
        List<Account> locked = accountRepository.findByIdsForUpdate(
            List.of(fromId, toId).stream().sorted().toList()
        );

        if (locked.size() != 2) {
            throw new AccountException("One or both accounts not found: from=" + fromId + ", to=" + toId);
        }

        Account from = locked.stream().filter(a -> a.getId().equals(fromId)).findFirst().orElseThrow();
        Account to   = locked.stream().filter(a -> a.getId().equals(toId)).findFirst().orElseThrow();

        if (from.getStatus() != Account.AccountStatus.ACTIVE) {
            throw new AccountException("Source account is not active: " + fromId);
        }
        if (to.getStatus() != Account.AccountStatus.ACTIVE) {
            throw new AccountException("Destination account is not active: " + toId);
        }

        from.debit(amount);
        to.credit(amount);

        accountRepository.save(from);
        accountRepository.save(to);

        // Invalidate cache — next read will refresh from DB
        evictBalanceCache(fromId);
        evictBalanceCache(toId);

        log.info("[ACCT] Transfer complete: from={} new_balance={}, to={} new_balance={}",
            fromId, from.getBalance(), toId, to.getBalance());
    }

    // ─── Internal helpers ──────────────────────────────────────────────────

    private Account findOrThrow(String accountId) {
        return accountRepository.findById(accountId)
            .orElseThrow(() -> new AccountException("Account not found: " + accountId));
    }

    private void cacheBalance(String accountId, BigDecimal balance) {
        redisTemplate.opsForValue().set(
            BALANCE_KEY_PREFIX + accountId,
            balance.toPlainString(),
            CACHE_TTL
        );
    }

    private void evictBalanceCache(String accountId) {
        redisTemplate.delete(BALANCE_KEY_PREFIX + accountId);
        log.debug("[ACCT] Cache evicted for accountId={}", accountId);
    }

    private String generateAccountNumber() {
        String uuid = UUID.randomUUID().toString().replace("-", "").substring(0, 8).toUpperCase();
        return "ZA-10001-" + uuid;
    }
}
