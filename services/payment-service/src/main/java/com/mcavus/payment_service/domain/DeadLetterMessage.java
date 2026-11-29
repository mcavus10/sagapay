package com.mcavus.payment_service.domain;

import java.time.Instant;
import java.util.UUID;

public record DeadLetterMessage(
        UUID id,
        String sourceTopic,
        String dlqTopic,
        String messageKey,
        String eventType,
        String payload,
        String exceptionClass,
        String errorMessage,
        Status status,
        Instant receivedAt,
        Instant replayedAt) {

    public enum Status { PENDING, REPLAYED }
}
