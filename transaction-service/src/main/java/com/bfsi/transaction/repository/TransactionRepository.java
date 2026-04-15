package com.bfsi.transaction.repository;

import com.bfsi.transaction.model.Transaction;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.Optional;

@Repository
public interface TransactionRepository extends JpaRepository<Transaction, String> {

    Optional<Transaction> findByIdempotencyKey(String idempotencyKey);

    Page<Transaction> findByFromAccountIdOrToAccountIdOrderByCreatedAtDesc(
        String fromAccountId, String toAccountId, Pageable pageable);

    @Query("""
        SELECT t FROM Transaction t
        WHERE (t.fromAccountId = :accountId OR t.toAccountId = :accountId)
          AND t.createdAt BETWEEN :from AND :to
        ORDER BY t.createdAt DESC
        """)
    Page<Transaction> findByAccountIdAndDateRange(
        @Param("accountId") String accountId,
        @Param("from")      Instant from,
        @Param("to")        Instant to,
        Pageable pageable);

    long countByFromAccountIdAndStatus(String accountId, Transaction.TransactionStatus status);
}
