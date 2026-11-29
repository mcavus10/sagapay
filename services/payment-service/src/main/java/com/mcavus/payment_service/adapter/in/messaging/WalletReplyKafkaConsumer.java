package com.mcavus.payment_service.adapter.in.messaging;

import com.mcavus.payment_service.application.port.in.HandleWalletReplyUseCase;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.header.Header;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

@Component
public class WalletReplyKafkaConsumer {

    private final HandleWalletReplyUseCase handleWalletReplyUseCase;
    private final ObjectMapper objectMapper;

    public WalletReplyKafkaConsumer(HandleWalletReplyUseCase handleWalletReplyUseCase, ObjectMapper objectMapper) {
        this.handleWalletReplyUseCase = handleWalletReplyUseCase;
        this.objectMapper = objectMapper;
    }

    @KafkaListener(topics = "wallet.events", groupId = "payment-service")
    public void onMessage(ConsumerRecord<String, String> record) {
        Header header = record.headers().lastHeader("eventType");
        if (header == null) {
            throw new IllegalArgumentException("Missing eventType header on wallet event");
        }
        String eventType = new String(header.value(), StandardCharsets.UTF_8);
        String payload = record.value();

        switch (eventType) {
            case "WalletHoldPlacedEvent" -> {
                HoldPlacedPayload e = objectMapper.readValue(payload, HoldPlacedPayload.class);
                handleWalletReplyUseCase.onHoldPlaced(e.eventId(), e.sagaId(), e.holdId());
            }
            case "WalletHoldRejectedEvent" -> {
                ReasonPayload e = objectMapper.readValue(payload, ReasonPayload.class);
                handleWalletReplyUseCase.onHoldRejected(e.eventId(), e.sagaId(), e.reason());
            }
            case "WalletHoldCapturedEvent" -> {
                BasicPayload e = objectMapper.readValue(payload, BasicPayload.class);
                handleWalletReplyUseCase.onHoldCaptured(e.eventId(), e.sagaId());
            }
            case "WalletCaptureRejectedEvent" -> {
                ReasonPayload e = objectMapper.readValue(payload, ReasonPayload.class);
                handleWalletReplyUseCase.onCaptureRejected(e.eventId(), e.sagaId(), e.reason());
            }
            case "WalletHoldReleasedEvent" -> {
                BasicPayload e = objectMapper.readValue(payload, BasicPayload.class);
                handleWalletReplyUseCase.onHoldReleased(e.eventId(), e.sagaId());
            }
            case "WalletReleaseRejectedEvent" -> {
                ReasonPayload e = objectMapper.readValue(payload, ReasonPayload.class);
                handleWalletReplyUseCase.onHoldReleaseFailed(e.eventId(), e.sagaId(), e.reason());
            }
            case "WalletCaptureReversedEvent" -> {
                BasicPayload e = objectMapper.readValue(payload, BasicPayload.class);
                handleWalletReplyUseCase.onWalletCaptureReversed(e.eventId(), e.sagaId());
            }
            case "WalletCaptureReversalRejectedEvent" -> {
                ReasonPayload e = objectMapper.readValue(payload, ReasonPayload.class);
                handleWalletReplyUseCase.onWalletCaptureReversalFailed(e.eventId(), e.sagaId(), e.reason());
            }
            default -> throw new IllegalArgumentException("Unsupported wallet event type: " + eventType);
        }
    }

    private record HoldPlacedPayload(UUID eventId, UUID sagaId, UUID holdId) {
    }

    private record BasicPayload(UUID eventId, UUID sagaId) {
    }

    private record ReasonPayload(UUID eventId, UUID sagaId, String reason) {
    }
}
