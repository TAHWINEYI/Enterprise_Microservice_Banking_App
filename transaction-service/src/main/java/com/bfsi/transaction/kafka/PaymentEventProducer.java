package com.bfsi.transaction.kafka;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

@Slf4j
@Component
@RequiredArgsConstructor
public class PaymentEventProducer {

    @Value("${kafka.topics.payment-settled:payment.settled}")
    private String settledTopic;

    @Value("${kafka.topics.payment-failed:payment.failed}")
    private String failedTopic;

    @Value("${kafka.topics.audit:payment.audit}")
    private String auditTopic;

    private final KafkaTemplate<String, String> kafkaTemplate;
    private final ObjectMapper objectMapper;

    public void publishSettled(String transactionId, String fromId, String toId,
                               String amount, String currency, String idempotencyKey) {
        Map<String, Object> event = Map.of(
            "eventType",      "PAYMENT_SETTLED",
            "transactionId",  transactionId,
            "fromAccountId",  fromId,
            "toAccountId",    toId,
            "amount",         amount,
            "currency",       currency,
            "idempotencyKey", idempotencyKey,
            "timestamp",      Instant.now().toString()
        );
        send(settledTopic, transactionId, event);
        publishAudit("PAYMENT_SETTLED", transactionId, event);
    }

    public void publishFailed(String transactionId, String fromId, String reason, String idempotencyKey) {
        Map<String, Object> event = Map.of(
            "eventType",      "PAYMENT_FAILED",
            "transactionId",  transactionId,
            "fromAccountId",  fromId,
            "reason",         reason,
            "idempotencyKey", idempotencyKey,
            "timestamp",      Instant.now().toString()
        );
        send(failedTopic, transactionId, event);
        publishAudit("PAYMENT_FAILED", transactionId, event);
    }

    public void publishDuplicate(String transactionId, String idempotencyKey) {
        Map<String, Object> event = Map.of(
            "eventType",      "IDEMPOTENT_RESPONSE",
            "transactionId",  transactionId,
            "idempotencyKey", idempotencyKey,
            "timestamp",      Instant.now().toString()
        );
        publishAudit("IDEMPOTENT_RESPONSE", transactionId, event);
    }

    private void publishAudit(String eventType, String key, Map<String, Object> payload) {
        Map<String, Object> auditEvent = Map.of(
            "eventType", eventType,
            "entityId",  key,
            "payload",   payload,
            "timestamp", Instant.now().toString()
        );
        send(auditTopic, key, auditEvent);
    }

    private void send(String topic, String key, Map<String, Object> payload) {
        try {
            String json = objectMapper.writeValueAsString(payload);
            CompletableFuture<SendResult<String, String>> future = kafkaTemplate.send(topic, key, json);
            future.whenComplete((result, ex) -> {
                if (ex != null) {
                    log.error("[KAFKA] Failed to publish to topic={}, key={}: {}", topic, key, ex.getMessage());
                } else {
                    log.debug("[KAFKA] Published to topic={}, partition={}, offset={}",
                        topic,
                        result.getRecordMetadata().partition(),
                        result.getRecordMetadata().offset());
                }
            });
        } catch (Exception e) {
            log.error("[KAFKA] Serialization error for topic={}: {}", topic, e.getMessage());
        }
    }
}
