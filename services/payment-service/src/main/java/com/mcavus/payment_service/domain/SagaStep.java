package com.mcavus.payment_service.domain;

import java.time.Instant;
import java.util.UUID;

public record SagaStep(
        UUID id,
        SagaStepName stepName,
        SagaStepStatus status,
        String detail,
        Instant occurredAt) {

    public static SagaStep of(SagaStepName stepName, SagaStepStatus status, String detail) {
        return new SagaStep(UUID.randomUUID(), stepName, status, detail, Instant.now());
    }
}
