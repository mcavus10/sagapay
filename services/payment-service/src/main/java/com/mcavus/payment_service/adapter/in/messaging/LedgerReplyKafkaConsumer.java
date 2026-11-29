package com.mcavus.payment_service.adapter.in.messaging;

import com.mcavus.payment_service.application.port.in.HandleLedgerReplyUseCase;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.header.Header;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

@Component
public class LedgerReplyKafkaConsumer {

    private final HandleLedgerReplyUseCase handleLedgerReplyUseCase;
    private final ObjectMapper objectMapper;

    public LedgerReplyKafkaConsumer(HandleLedgerReplyUseCase handleLedgerReplyUseCase, ObjectMapper objectMapper) {
        this.handleLedgerReplyUseCase = handleLedgerReplyUseCase;
        this.objectMapper = objectMapper;
    }

    @KafkaListener(topics = "ledger.events", groupId = "payment-service")
    public void onMessage(ConsumerRecord<String, String> record) {
        Header header = record.headers().lastHeader("eventType");
        if (header == null) {
            throw new IllegalArgumentException("Missing eventType header on ledger event");
        }
        String eventType = new String(header.value(), StandardCharsets.UTF_8);
        String payload = record.value();

        switch (eventType) {
            case "LedgerTopUpRecordedEvent" -> {
                TopUpRecordedPayload e = objectMapper.readValue(payload, TopUpRecordedPayload.class);
                handleLedgerReplyUseCase.onTopUpRecorded(e.eventId(), e.sagaId(), e.entryId());
            }
            case "LedgerTopUpRejectedEvent" -> {
                ReasonPayload e = objectMapper.readValue(payload, ReasonPayload.class);
                handleLedgerReplyUseCase.onTopUpRejected(e.eventId(), e.sagaId(), e.reason());
            }
            case "LedgerTopUpReversedEvent" -> {
                BasicPayload e = objectMapper.readValue(payload, BasicPayload.class);
                handleLedgerReplyUseCase.onTopUpReversed(e.eventId(), e.sagaId());
            }
            case "LedgerReversalRejectedEvent" -> {
                ReasonPayload e = objectMapper.readValue(payload, ReasonPayload.class);
                handleLedgerReplyUseCase.onReversalRejected(e.eventId(), e.sagaId(), e.reason());
            }
            default -> throw new IllegalArgumentException("Unsupported ledger event type: " + eventType);
        }
    }

    private record TopUpRecordedPayload(UUID eventId, UUID sagaId, UUID entryId) {
    }

    private record BasicPayload(UUID eventId, UUID sagaId) {
    }

    private record ReasonPayload(UUID eventId, UUID sagaId, String reason) {
    }
}
