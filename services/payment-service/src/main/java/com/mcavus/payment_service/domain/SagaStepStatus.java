package com.mcavus.payment_service.domain;

public enum SagaStepStatus {
    STARTED,
    SUCCEEDED,
    FAILED,
    COMPENSATED,
    TIMED_OUT
}
