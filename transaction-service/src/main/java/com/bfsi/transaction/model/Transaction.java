package com.bfsi.transaction.model;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.UuidGenerator;

import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "transactions",
       indexes = {
           @Index(name = "idx_txn_idem",       columnList = "idempotency_key", unique = true),
           @Index(name = "idx_txn_from",        columnList = "from_account_id"),
           @Index(name = "idx_txn_to",          columnList = "to_account_id"),
           @Index(name = "idx_txn_status",      columnList = "status"),
           @Index(name = "idx_txn_created",     columnList = "created_at")
       })
@Getter @Setter @Builder @NoArgsConstructor @AllArgsConstructor
public class Transaction {

    @Id
    @UuidGenerator
    @Column(length = 36, nullable = false, updatable = false)
    private String id;

    @Column(name = "idempotency_key", length = 100, unique = true, nullable = false, updatable = false)
    private String idempotencyKey;

    @Column(name = "from_account_id", length = 36, nullable = false, updatable = false)
    private String fromAccountId;

    @Column(name = "to_account_id", length = 36, nullable = false, updatable = false)
    private String toAccountId;

    @Column(nullable = false, precision = 19, scale = 4)
    private BigDecimal amount;

    @Column(length = 3, nullable = false)
    @Builder.Default
    private String currency = "ZAR";

    @Enumerated(EnumType.STRING)
    @Column(length = 20, nullable = false)
    @Builder.Default
    private TransactionStatus status = TransactionStatus.PENDING;

    @Column(name = "failure_reason", columnDefinition = "TEXT")
    private String failureReason;

    @Column(length = 255)
    private String reference;

    @Column(name = "created_at", nullable = false, updatable = false)
    @Builder.Default
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    @Builder.Default
    private Instant updatedAt = Instant.now();

    @Column(name = "processed_at")
    private Instant processedAt;

    @PreUpdate
    protected void onUpdate() { this.updatedAt = Instant.now(); }

    public enum TransactionStatus {
        PENDING, PROCESSING, SETTLED, FAILED, REVERSED
    }
}
