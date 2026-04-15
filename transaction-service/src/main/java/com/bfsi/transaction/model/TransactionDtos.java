package com.bfsi.transaction.model;

import jakarta.validation.constraints.*;
import lombok.Builder;
import lombok.Data;

import java.math.BigDecimal;
import java.time.Instant;

public class TransactionDtos {

    @Data
    public static class PaymentRequest {

        @NotBlank(message = "Idempotency key is required — prevents duplicate transactions")
        @Size(min = 8, max = 100, message = "Idempotency key must be 8–100 characters")
        private String idempotencyKey;

        @NotBlank(message = "Source account ID is required")
        private String fromAccountId;

        @NotBlank(message = "Destination account ID is required")
        private String toAccountId;

        @NotNull(message = "Amount is required")
        @DecimalMin(value = "0.01", message = "Amount must be greater than zero")
        @Digits(integer = 15, fraction = 4, message = "Amount exceeds maximum precision")
        private BigDecimal amount;

        @NotBlank @Size(min = 3, max = 3)
        @Builder.Default
        private String currency = "ZAR";

        @Size(max = 255)
        private String reference;
    }

    @Data
    @Builder
    public static class PaymentResponse {
        private String            transactionId;
        private String            idempotencyKey;
        private String            fromAccountId;
        private String            toAccountId;
        private BigDecimal        amount;
        private String            currency;
        private String            status;
        private String            failureReason;
        private String            reference;
        private Instant           createdAt;
        private Instant           processedAt;
        private boolean           duplicate;

        public static PaymentResponse from(Transaction txn, boolean duplicate) {
            return PaymentResponse.builder()
                .transactionId(txn.getId())
                .idempotencyKey(txn.getIdempotencyKey())
                .fromAccountId(txn.getFromAccountId())
                .toAccountId(txn.getToAccountId())
                .amount(txn.getAmount())
                .currency(txn.getCurrency())
                .status(txn.getStatus().name())
                .failureReason(txn.getFailureReason())
                .reference(txn.getReference())
                .createdAt(txn.getCreatedAt())
                .processedAt(txn.getProcessedAt())
                .duplicate(duplicate)
                .build();
        }
    }
}
