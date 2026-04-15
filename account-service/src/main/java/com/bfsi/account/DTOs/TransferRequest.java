package com.bfsi.account.DTOs;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;

public record TransferRequest(
        @NotBlank
        String fromAccountId,

        @NotBlank
        String toAccountId,

        @NotNull @DecimalMin(value = "0.01", message = "Amount must be positive")
        @Digits(integer = 15, fraction = 4)
        BigDecimal amount,

        @NotBlank @Size(min = 3, max = 3)
        String currency,

        @NotBlank @Size(max = 100)
        String idempotencyKey
) {
}
