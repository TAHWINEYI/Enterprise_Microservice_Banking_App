package com.bfsi.notification.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * Notification dispatcher. Pluggable channels — swap method bodies for your provider.
 * Current impl: structured log output (audit trail in dev/staging).
 *
 * Production hooks:
 *   Email   -> Spring Mail / SendGrid
 *   SMS     -> Africa's Talking / Twilio
 *   Push    -> Firebase FCM
 *   Webhook -> outbound HTTP POST to merchant callback URL
 */
@Slf4j
@Service
public class NotificationService {

    public void notifySettled(String txnId, String fromId, String toId, String amount, String currency) {
        log.info("[NOTIFY][SETTLED] txn={} | {} {} : {} -> {}", txnId, amount, currency, fromId, toId);
        // emailSender.send(toAddress, "Payment confirmed", template(...));
        // africasTalking.sms().send(phone, "ZAR " + amount + " payment confirmed.");
    }

    public void notifyFailed(String txnId, String fromId, String reason) {
        log.warn("[NOTIFY][FAILED] txn={} | from={} reason='{}'", txnId, fromId, reason);
        // emailSender.send(toAddress, "Payment failed", template(...));
    }

    public void notifyDuplicate(String txnId, String idempotencyKey) {
        log.info("[NOTIFY][DUPLICATE] txn={} idem={}", txnId, idempotencyKey);
    }
}
