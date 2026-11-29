package com.mcavus.payment_service.adapter.out.psp;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

@ConfigurationProperties(prefix = "sagapay.psp")
public record PspProperties(
        String baseUrl,
        Duration timeout,
        int maxAttempts,
        Duration retryWait) {

    public PspProperties {
        if (baseUrl == null || baseUrl.isBlank()) {
            baseUrl = "http://localhost:8084";
        }
        if (timeout == null) {
            timeout = Duration.ofSeconds(2);
        }
        if (maxAttempts <= 0) {
            maxAttempts = 3;
        }
        if (retryWait == null) {
            retryWait = Duration.ofMillis(200);
        }
    }
}
