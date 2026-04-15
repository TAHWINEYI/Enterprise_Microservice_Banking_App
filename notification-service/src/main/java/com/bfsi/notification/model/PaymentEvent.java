package com.bfsi.notification.model;

import lombok.Data;

import java.time.Instant;

@Data
public class PaymentEvent {
    private String  eventType;
    private String  transactionId;
    private String  fromAccountId;
    private String  toAccountId;
    private String  amount;
    private String  currency;
    private String  idempotencyKey;
    private String  reason;
    private Instant timestamp;
}
