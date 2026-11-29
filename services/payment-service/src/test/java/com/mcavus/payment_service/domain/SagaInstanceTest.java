package com.mcavus.payment_service.domain;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SagaInstanceTest {

    private static final Duration TIMEOUT = Duration.ofSeconds(30);

    @Test
    void happyPathReachesCompleted() {
        PaymentOrder order = PaymentOrder.initiate(
                UUID.randomUUID(), Money.of("100", "TRY"), "tok_visa", "idem-1");
        SagaInstance saga = SagaInstance.start(order, TIMEOUT, 3);

        UUID holdId = UUID.randomUUID();
        UUID chargeId = UUID.randomUUID();
        UUID entryId = UUID.randomUUID();

        saga.onHoldPlaced(holdId, TIMEOUT);
        assertEquals(SagaState.CHARGING_PSP, saga.state());

        saga.onPspCharged(chargeId, TIMEOUT);
        assertEquals(SagaState.AWAITING_CAPTURE, saga.state());

        saga.onHoldCaptured(TIMEOUT);
        assertEquals(SagaState.AWAITING_LEDGER, saga.state());

        saga.onLedgerRecorded(entryId);
        assertEquals(SagaState.COMPLETED, saga.state());
        assertNull(saga.stepDeadlineAt());
        assertTrue(saga.state().isTerminal());
    }

    @Test
    void pspFailureBeforeChargeTriggersOnlyHoldRelease() {
        PaymentOrder order = PaymentOrder.initiate(
                UUID.randomUUID(), Money.of("100", "TRY"), "tok_decline", "idem-2");
        SagaInstance saga = SagaInstance.start(order, TIMEOUT, 3);
        saga.onHoldPlaced(UUID.randomUUID(), TIMEOUT);

        saga.onPspChargeFailed("CARD_DECLINED", TIMEOUT);
        assertEquals(SagaState.COMPENSATING_HOLD_RELEASE, saga.state());

        saga.onHoldReleased();
        assertEquals(SagaState.FAILED, saga.state());
        assertNull(saga.pspRefundId());
    }

    @Test
    void captureRejectionAfterPspChargeTriggersRefundThenRelease() {
        PaymentOrder order = PaymentOrder.initiate(
                UUID.randomUUID(), Money.of("100", "TRY"), "tok_visa", "idem-3");
        SagaInstance saga = SagaInstance.start(order, TIMEOUT, 3);
        saga.onHoldPlaced(UUID.randomUUID(), TIMEOUT);
        saga.onPspCharged(UUID.randomUUID(), TIMEOUT);

        saga.onCaptureRejected("Optimistic lock exhausted", TIMEOUT);
        assertEquals(SagaState.COMPENSATING_PSP_REFUND, saga.state());

        saga.onPspRefunded(UUID.randomUUID(), TIMEOUT);
        assertEquals(SagaState.COMPENSATING_HOLD_RELEASE, saga.state());

        saga.onHoldReleased();
        assertEquals(SagaState.FAILED, saga.state());
    }

    @Test
    void refundAfterCompletionCompensatesPspLedgerAndWallet() {
        PaymentOrder order = PaymentOrder.initiate(
                UUID.randomUUID(), Money.of("100", "TRY"), "tok_visa", "idem-4");
        SagaInstance saga = SagaInstance.start(order, TIMEOUT, 3);
        saga.onHoldPlaced(UUID.randomUUID(), TIMEOUT);
        saga.onPspCharged(UUID.randomUUID(), TIMEOUT);
        saga.onHoldCaptured(TIMEOUT);
        saga.onLedgerRecorded(UUID.randomUUID());

        saga.requestRefund("Customer requested refund", TIMEOUT);
        assertEquals(SagaState.COMPENSATING_PSP_REFUND, saga.state());

        saga.onPspRefunded(UUID.randomUUID(), TIMEOUT);
        assertEquals(SagaState.COMPENSATING_LEDGER_REVERSAL, saga.state());

        saga.onLedgerReversed(TIMEOUT);
        assertEquals(SagaState.COMPENSATING_WALLET_REVERSAL, saga.state());

        saga.onWalletCaptureReversed();
        assertEquals(SagaState.FAILED, saga.state());
    }

    @Test
    void rejectsInvalidStateTransition() {
        PaymentOrder order = PaymentOrder.initiate(
                UUID.randomUUID(), Money.of("100", "TRY"), "tok_visa", "idem-5");
        SagaInstance saga = SagaInstance.start(order, TIMEOUT, 3);

        assertThrows(PaymentRuleViolationException.class, () -> saga.onHoldCaptured(TIMEOUT));
    }
}
