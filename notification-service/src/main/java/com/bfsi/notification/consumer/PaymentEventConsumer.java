package com.bfsi.notification.consumer;

import com.bfsi.notification.service.NotificationService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.Acknowledgment;
import org.springframework.kafka.support.KafkaHeaders;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class PaymentEventConsumer {

    private final NotificationService notificationService;
    private final ObjectMapper        objectMapper;

    /**
     * Manual ACK: offset committed only after successful dispatch.
     * Guarantees at-least-once delivery — service crash = Kafka replays on restart.
     */
    @KafkaListener(
        topics           = "${kafka.topics.payment-settled:payment.settled}",
        groupId          = "${spring.kafka.consumer.group-id:notification-service}",
        containerFactory = "kafkaListenerContainerFactory"
    )
    public void onPaymentSettled(
            @Payload String message,
            @Header(KafkaHeaders.RECEIVED_TOPIC) String topic,
            @Header(KafkaHeaders.RECEIVED_PARTITION) int partition,
            @Header(KafkaHeaders.OFFSET) long offset,
            Acknowledgment ack) {

        log.debug("[CONSUMER] Received topic={} partition={} offset={}", topic, partition, offset);
        try {
            JsonNode node = objectMapper.readTree(message);
            notificationService.notifySettled(
                node.path("transactionId").asText(),
                node.path("fromAccountId").asText(),
                node.path("toAccountId").asText(),
                node.path("amount").asText(),
                node.path("currency").asText("ZAR")
            );
            ack.acknowledge();
        } catch (Exception e) {
            log.error("[CONSUMER] Failed to process settled event: {}", e.getMessage(), e);
            // No ack — Kafka redelivers or routes to DLQ
        }
    }

    @KafkaListener(
        topics           = "${kafka.topics.payment-failed:payment.failed}",
        groupId          = "${spring.kafka.consumer.group-id:notification-service}",
        containerFactory = "kafkaListenerContainerFactory"
    )
    public void onPaymentFailed(@Payload String message, Acknowledgment ack) {
        try {
            JsonNode node = objectMapper.readTree(message);
            notificationService.notifyFailed(
                node.path("transactionId").asText(),
                node.path("fromAccountId").asText(),
                node.path("reason").asText("Unknown reason")
            );
            ack.acknowledge();
        } catch (Exception e) {
            log.error("[CONSUMER] Failed to process failed event: {}", e.getMessage(), e);
        }
    }

    @KafkaListener(
        topics           = "${kafka.topics.audit:payment.audit}",
        groupId          = "${spring.kafka.consumer.group-id:notification-service}",
        containerFactory = "kafkaListenerContainerFactory"
    )
    public void onAuditEvent(@Payload String message, Acknowledgment ack) {
        try {
            JsonNode node = objectMapper.readTree(message);
            log.info("[AUDIT] type={} entityId={} ts={}",
                node.path("eventType").asText(),
                node.path("entityId").asText(),
                node.path("timestamp").asText());
            ack.acknowledge();
        } catch (Exception e) {
            log.error("[CONSUMER] Audit event error: {}", e.getMessage());
        }
    }
}
