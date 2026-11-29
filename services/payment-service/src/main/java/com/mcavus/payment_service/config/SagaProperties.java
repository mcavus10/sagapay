package com.mcavus.payment_service.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

@ConfigurationProperties(prefix = "sagapay.saga")
public record SagaProperties(Duration stepTimeout, int maxRetries) {

    public SagaProperties {
        if (stepTimeout == null || stepTimeout.isNegative() || stepTimeout.isZero()) {
            stepTimeout = Duration.ofSeconds(30);
        }
        if (maxRetries <= 0) {
            maxRetries = 3;
        }
    }
}
