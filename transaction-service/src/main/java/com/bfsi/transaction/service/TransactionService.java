package com.bfsi.transaction.service;

import com.bfsi.transaction.exception.TransactionException;
import com.bfsi.transaction.kafka.PaymentEventProducer;
import com.bfsi.transaction.model.Transaction;
import com.bfsi.transaction.model.Transaction.TransactionStatus;
import com.bfsi.transaction.model.TransactionDtos.PaymentRequest;
import com.bfsi.transaction.model.TransactionDtos.PaymentResponse;
import com.bfsi.transaction.repository.TransactionRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestTemplate;

import java.time.Instant;
import java.util.Optional;

@Slf4j
@Service
@RequiredArgsConstructor
public class TransactionService {

    private final TransactionRepository transactionRepository;
    private final PaymentEventProducer  kafkaProducer;
    private final RestTemplate          restTemplate;

    @Value("${services.account-service.url:http://localhost:8082}")
    private String accountServiceUrl;

    // ─── Core payment processing ───────────────────────────────────────────

    /**
     * Main payment entry point. Guarantees:
     *
     *  1. Idempotency — duplicate keys return the original result immediately.
     *  2. ACID atomicity — transaction row is persisted before account mutation.
     *  3. Event sourcing — every outcome is published to Kafka for downstream consumers.
     *  4. Auditability — all state transitions are logged.
     */
    @Transactional
    public PaymentResponse processPayment(PaymentRequest request) {
        log.info("[TX] Processing payment: idem={}, from={}, to={}, amount={} {}",
            request.getIdempotencyKey(), request.getFromAccountId(),
            request.getToAccountId(), request.getAmount(), request.getCurrency());

        // ── Step 1: Idempotency check ─────────────────────────────────────
        Optional<Transaction> existing = transactionRepository.findByIdempotencyKey(request.getIdempotencyKey());
        if (existing.isPresent()) {
            Transaction dup = existing.get();
            log.info("[TX] Duplicate detected for idem={}, returning cached result txnId={}",
                request.getIdempotencyKey(), dup.getId());
            kafkaProducer.publishDuplicate(dup.getId(), request.getIdempotencyKey());
            return PaymentResponse.from(dup, true);
        }

        // ── Step 2: Persist transaction as PENDING (guarantees at-least-once) ──
        Transaction txn = Transaction.builder()
            .idempotencyKey(request.getIdempotencyKey())
            .fromAccountId(request.getFromAccountId())
            .toAccountId(request.getToAccountId())
            .amount(request.getAmount())
            .currency(request.getCurrency().toUpperCase())
            .status(TransactionStatus.PENDING)
            .reference(request.getReference())
            .build();
        transactionRepository.save(txn);
        log.info("[TX] Transaction persisted as PENDING: txnId={}", txn.getId());

        // ── Step 3: Validation ────────────────────────────────────────────
        if (request.getFromAccountId().equals(request.getToAccountId())) {
            return fail(txn, "Source and destination accounts must differ");
        }

        // ── Step 4: Delegate balance mutation to Account Service ──────────
        txn.setStatus(TransactionStatus.PROCESSING);
        transactionRepository.save(txn);

        try {
            String transferUrl = accountServiceUrl + "/accounts/internal/transfer"
                + "?fromId=" + request.getFromAccountId()
                + "&toId="   + request.getToAccountId()
                + "&amount=" + request.getAmount();

            ResponseEntity<Void> response = restTemplate.postForEntity(
                transferUrl, null, Void.class);

            if (!response.getStatusCode().is2xxSuccessful()) {
                return fail(txn, "Account service returned: " + response.getStatusCode());
            }

        } catch (HttpClientErrorException.UnprocessableEntity ex) {
            // Insufficient funds or account not active
            String reason = extractErrorMessage(ex.getResponseBodyAsString());
            return fail(txn, reason);
        } catch (Exception ex) {
            log.error("[TX] Account service call failed: {}", ex.getMessage());
            return fail(txn, "Account service unavailable — please retry");
        }

        // ── Step 5: Mark settled ──────────────────────────────────────────
        txn.setStatus(TransactionStatus.SETTLED);
        txn.setProcessedAt(Instant.now());
        transactionRepository.save(txn);

        kafkaProducer.publishSettled(
            txn.getId(),
            txn.getFromAccountId(),
            txn.getToAccountId(),
            txn.getAmount().toPlainString(),
            txn.getCurrency(),
            txn.getIdempotencyKey()
        );

        log.info("[TX] Payment settled: txnId={}, amount={} {}", txn.getId(), txn.getAmount(), txn.getCurrency());
        return PaymentResponse.from(txn, false);
    }

    // ─── Queries ───────────────────────────────────────────────────────────

    public PaymentResponse getTransaction(String transactionId) {
        Transaction txn = transactionRepository.findById(transactionId)
            .orElseThrow(() -> new TransactionException("Transaction not found: " + transactionId));
        return PaymentResponse.from(txn, false);
    }

    public Page<PaymentResponse> getAccountTransactions(String accountId, Pageable pageable) {
        return transactionRepository
            .findByFromAccountIdOrToAccountIdOrderByCreatedAtDesc(accountId, accountId, pageable)
            .map(t -> PaymentResponse.from(t, false));
    }

    // ─── Internal helpers ──────────────────────────────────────────────────

    private PaymentResponse fail(Transaction txn, String reason) {
        log.warn("[TX] Payment failed: txnId={}, reason={}", txn.getId(), reason);
        txn.setStatus(TransactionStatus.FAILED);
        txn.setFailureReason(reason);
        txn.setProcessedAt(Instant.now());
        transactionRepository.save(txn);
        kafkaProducer.publishFailed(txn.getId(), txn.getFromAccountId(), reason, txn.getIdempotencyKey());
        return PaymentResponse.from(txn, false);
    }

    private String extractErrorMessage(String body) {
        try {
            // Simple extraction — in production use ObjectMapper
            if (body != null && body.contains("\"message\"")) {
                int start = body.indexOf("\"message\"") + 11;
                int end   = body.indexOf("\"", start + 1);
                return body.substring(start, end);
            }
        } catch (Exception ignored) {}
        return "Payment could not be processed";
    }
}
