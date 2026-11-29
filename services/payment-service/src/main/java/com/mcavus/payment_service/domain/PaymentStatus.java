package com.mcavus.payment_service.domain;

public enum PaymentStatus {
    INITIATED,
    PROCESSING,
    COMPLETED,
    COMPENSATING,
    FAILED,
    MANUAL_INTERVENTION
}
