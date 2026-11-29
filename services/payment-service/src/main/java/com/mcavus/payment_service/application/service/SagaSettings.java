package com.mcavus.payment_service.application.service;

import java.time.Duration;

public record SagaSettings(Duration stepTimeout, int maxRetries) {

    public SagaSettings {
        if (stepTimeout == null || stepTimeout.isNegative() || stepTimeout.isZero()) {
            stepTimeout = Duration.ofSeconds(30);
        }
        if (maxRetries <= 0) {
            maxRetries = 3;
        }
    }
}
