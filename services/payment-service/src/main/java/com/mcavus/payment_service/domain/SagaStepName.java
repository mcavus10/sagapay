package com.mcavus.payment_service.domain;

public enum SagaStepName {
    HOLD_WALLET,
    CHARGE_PSP,
    CAPTURE_HOLD,
    RECORD_LEDGER,
    REFUND_PSP,
    RELEASE_HOLD,
    REVERSE_WALLET_CAPTURE,
    REVERSE_LEDGER
}
