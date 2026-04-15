package com.bfsi.account.model;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.UuidGenerator;

import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "accounts",
       indexes = {
           @Index(name = "idx_acc_number", columnList = "account_number"),
           @Index(name = "idx_acc_status",  columnList = "status")
       })
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Account {

    @Id
    @UuidGenerator
    @Column(length = 36, nullable = false, updatable = false)
    private String id;

    @Column(name = "account_number", length = 20, unique = true, nullable = false)
    private String accountNumber;

    @Column(name = "owner_name", length = 100, nullable = false)
    private String ownerName;

    @Column(length = 150, unique = true, nullable = false)
    private String email;

    /**
     * Balance uses NUMERIC(19,4) — exact decimal arithmetic, no floating-point errors.
     * ACID-compliant via row-level locking + optimistic version control.
     */
    @Column(nullable = false, precision = 19, scale = 4)
    private BigDecimal balance;

    @Column(length = 3, nullable = false)
    @Builder.Default
    private String currency = "ZAR";

    @Enumerated(EnumType.STRING)
    @Column(length = 20, nullable = false)
    @Builder.Default
    private AccountStatus status = AccountStatus.ACTIVE;

    @Column(name = "created_at", nullable = false, updatable = false)
    @Builder.Default
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    @Builder.Default
    private Instant updatedAt = Instant.now();

    /**
     * Optimistic locking — prevents lost updates under concurrent transactions.
     * If two threads attempt to update the same account row simultaneously,
     * one will get an OptimisticLockException and must retry.
     */
    @Version
    private Long version;

    @PreUpdate
    protected void onUpdate() {
        this.updatedAt = Instant.now();
    }

    public boolean hasSufficientBalance(BigDecimal amount) {
        return this.balance.compareTo(amount) >= 0;
    }

    public void debit(BigDecimal amount) {
        if (!hasSufficientBalance(amount)) {
            throw new IllegalStateException("Insufficient balance: available=" + balance + ", requested=" + amount);
        }
        this.balance = this.balance.subtract(amount);
    }

    public void credit(BigDecimal amount) {
        this.balance = this.balance.add(amount);
    }


}
