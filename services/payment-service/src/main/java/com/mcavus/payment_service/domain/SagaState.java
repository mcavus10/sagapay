package com.mcavus.payment_service.domain;

public enum SagaState {
    STARTED,
    AWAITING_HOLD,
    CHARGING_PSP,
    AWAITING_CAPTURE,
    AWAITING_LEDGER,
    COMPLETED,
    COMPENSATING_PSP_REFUND,
    COMPENSATING_HOLD_RELEASE,
    COMPENSATING_WALLET_REVERSAL,
    COMPENSATING_LEDGER_REVERSAL,
    FAILED,
    MANUAL_INTERVENTION;

    public boolean isTerminal() {
        return this == COMPLETED || this == FAILED || this == MANUAL_INTERVENTION;
    }

    public boolean isCompensating() {
        return this == COMPENSATING_PSP_REFUND
                || this == COMPENSATING_HOLD_RELEASE
                || this == COMPENSATING_WALLET_REVERSAL
                || this == COMPENSATING_LEDGER_REVERSAL;
    }
}
