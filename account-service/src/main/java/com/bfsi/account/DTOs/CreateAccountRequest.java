package com.bfsi.account.DTOs;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

public record CreateAccountRequest(
        @NotBlank(message = "Owner name is required")
        @Size(max = 100)
        String ownerName,

        @NotBlank @Email(message = "Valid email is required")
        String email,

        @NotNull @DecimalMin(value = "0.0", inclusive = true)
        BigDecimal initialBalance,

        @NotBlank @Size(min = 3, max = 3)
        String currency
) {
}
