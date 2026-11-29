package com.mcavus.payment_service.domain;

import java.time.Instant;
import java.util.UUID;

public record OutboxMessage(
        UUID id,
        String aggregateType,
        UUID aggregateId,
        String eventType,
        String topic,
        String messageKey,
        String payload,
        Instant createdAt) {

    public static OutboxMessage create(
            String aggregateType,
            UUID aggregateId,
            String eventType,
            String topic,
            String messageKey,
            String payload) {
        return new OutboxMessage(
                UUID.randomUUID(),
                aggregateType,
                aggregateId,
                eventType,
                topic,
                messageKey,
                payload,
                Instant.now());
    }
}
