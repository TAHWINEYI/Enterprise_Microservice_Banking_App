package com.bfsi.account.DTOs;

import com.bfsi.account.model.Account;
import lombok.Builder;


@Builder
public record AccountResponse(
         String     id,
         String     accountNumber,
         String     ownerName,
         String     email,
         BigDecimal balance,
         String     currency,
         String     status,
         Instant    createdAt,
         Long       version
) {
    public static DTOs.AccountResponse from(Account account) {
        return AccountDtos.AccountResponse.builder()
                .id(account.getId())
                .accountNumber(account.getAccountNumber())
                .ownerName(account.getOwnerName())
                .email(account.getEmail())
                .balance(account.getBalance())
                .currency(account.getCurrency())
                .status(account.getStatus().name())
                .createdAt(account.getCreatedAt())
                .version(account.getVersion())
                .build();
    }
}
