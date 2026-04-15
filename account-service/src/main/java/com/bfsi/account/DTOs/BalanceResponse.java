package com.bfsi.account.DTOs;

import lombok.Builder;
import lombok.Data;

@Builder
public record BalanceResponse(
        String     accountId,
        String     accountNumber,
        BigDecimal balance,
        String     currency,
        String     source
) {
}
