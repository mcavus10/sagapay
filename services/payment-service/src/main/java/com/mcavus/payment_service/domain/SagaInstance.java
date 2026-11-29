package com.mcavus.payment_service.domain;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

public class SagaInstance {

    private final UUID id;
    private final UUID paymentId;
    private final UUID walletId;
    private final Money amount;
    private final String cardToken;
    private final String idempotencyKey;
    private SagaState state;
    private UUID holdId;
    private UUID pspChargeId;
    private UUID pspRefundId;
    private UUID ledgerEntryId;
    private String failureReason;
    private int retryCount;
    private final int maxRetries;
    private Instant stepDeadlineAt;
    private final Instant createdAt;
    private Instant updatedAt;
    private final Long version;
    private final List<SagaStep> steps;

    private SagaInstance(
            UUID id,
            UUID paymentId,
            UUID walletId,
            Money amount,
            String cardToken,
            String idempotencyKey,
            SagaState state,
            UUID holdId,
            UUID pspChargeId,
            UUID pspRefundId,
            UUID ledgerEntryId,
            String failureReason,
            int retryCount,
            int maxRetries,
            Instant stepDeadlineAt,
            Instant createdAt,
            Instant updatedAt,
            Long version,
            List<SagaStep> steps) {
        this.id = id;
        this.paymentId = paymentId;
        this.walletId = walletId;
        this.amount = amount;
        this.cardToken = cardToken;
        this.idempotencyKey = idempotencyKey;
        this.state = state;
        this.holdId = holdId;
        this.pspChargeId = pspChargeId;
        this.pspRefundId = pspRefundId;
        this.ledgerEntryId = ledgerEntryId;
        this.failureReason = failureReason;
        this.retryCount = retryCount;
        this.maxRetries = maxRetries;
        this.stepDeadlineAt = stepDeadlineAt;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
        this.version = version;
        this.steps = new ArrayList<>(steps);
    }

    public static SagaInstance start(PaymentOrder order, Duration stepTimeout, int maxRetries) {
        Objects.requireNonNull(order, "order must not be null");
        Objects.requireNonNull(stepTimeout, "stepTimeout must not be null");
        if (maxRetries < 0) {
            throw new IllegalArgumentException("maxRetries must be non-negative");
        }
        Instant now = Instant.now();
        List<SagaStep> initialSteps = new ArrayList<>();
        initialSteps.add(SagaStep.of(SagaStepName.HOLD_WALLET, SagaStepStatus.STARTED, "PlaceHoldCommand queued"));
        return new SagaInstance(
                UUID.randomUUID(),
                order.id(),
                order.walletId(),
                order.amount(),
                order.cardToken(),
                order.idempotencyKey(),
                SagaState.AWAITING_HOLD,
                null,
                null,
                null,
                null,
                null,
                0,
                maxRetries,
                now.plus(stepTimeout),
                now,
                now,
                null,
                initialSteps);
    }

    public static SagaInstance reconstitute(
            UUID id,
            UUID paymentId,
            UUID walletId,
            Money amount,
            String cardToken,
            String idempotencyKey,
            SagaState state,
            UUID holdId,
            UUID pspChargeId,
            UUID pspRefundId,
            UUID ledgerEntryId,
            String failureReason,
            int retryCount,
            int maxRetries,
            Instant stepDeadlineAt,
            Instant createdAt,
            Instant updatedAt,
            Long version,
            List<SagaStep> steps) {
        return new SagaInstance(
                id, paymentId, walletId, amount, cardToken, idempotencyKey, state, holdId, pspChargeId,
                pspRefundId, ledgerEntryId, failureReason, retryCount, maxRetries, stepDeadlineAt,
                createdAt, updatedAt, version, steps);
    }

    public void onHoldPlaced(UUID holdId, Duration stepTimeout) {
        requireState(SagaState.AWAITING_HOLD);
        Objects.requireNonNull(holdId, "holdId must not be null");
        this.holdId = holdId;
        this.retryCount = 0;
        addStep(SagaStepName.HOLD_WALLET, SagaStepStatus.SUCCEEDED, "holdId=" + holdId);
        transitionTo(SagaState.CHARGING_PSP, stepTimeout);
        addStep(SagaStepName.CHARGE_PSP, SagaStepStatus.STARTED, "idempotencyKey=" + idempotencyKey);
    }

    public void onHoldRejected(String reason) {
        requireState(SagaState.AWAITING_HOLD);
        this.failureReason = reason;
        addStep(SagaStepName.HOLD_WALLET, SagaStepStatus.FAILED, reason);
        completeTerminal(SagaState.FAILED);
    }

    public void onPspCharged(UUID chargeId, Duration stepTimeout) {
        requireState(SagaState.CHARGING_PSP);
        Objects.requireNonNull(chargeId, "chargeId must not be null");
        this.pspChargeId = chargeId;
        this.retryCount = 0;
        addStep(SagaStepName.CHARGE_PSP, SagaStepStatus.SUCCEEDED, "chargeId=" + chargeId);
        transitionTo(SagaState.AWAITING_CAPTURE, stepTimeout);
        addStep(SagaStepName.CAPTURE_HOLD, SagaStepStatus.STARTED, "holdId=" + holdId);
    }

    public void onPspChargeFailed(String reason, Duration stepTimeout) {
        requireState(SagaState.CHARGING_PSP);
        this.failureReason = reason;
        this.retryCount = 0;
        addStep(SagaStepName.CHARGE_PSP, SagaStepStatus.FAILED, reason);
        transitionTo(SagaState.COMPENSATING_HOLD_RELEASE, stepTimeout);
        addStep(SagaStepName.RELEASE_HOLD, SagaStepStatus.STARTED, "Compensating after PSP failure");
    }

    public void onHoldCaptured(Duration stepTimeout) {
        requireState(SagaState.AWAITING_CAPTURE);
        this.retryCount = 0;
        addStep(SagaStepName.CAPTURE_HOLD, SagaStepStatus.SUCCEEDED, "holdId=" + holdId);
        transitionTo(SagaState.AWAITING_LEDGER, stepTimeout);
        addStep(SagaStepName.RECORD_LEDGER, SagaStepStatus.STARTED, "paymentId=" + paymentId);
    }

    public void onCaptureRejected(String reason, Duration stepTimeout) {
        requireState(SagaState.AWAITING_CAPTURE);
        this.failureReason = reason;
        this.retryCount = 0;
        addStep(SagaStepName.CAPTURE_HOLD, SagaStepStatus.FAILED, reason);
        transitionTo(SagaState.COMPENSATING_PSP_REFUND, stepTimeout);
        addStep(SagaStepName.REFUND_PSP, SagaStepStatus.STARTED, "Compensating after capture rejection");
    }

    public void onLedgerRecorded(UUID ledgerEntryId) {
        requireState(SagaState.AWAITING_LEDGER);
        Objects.requireNonNull(ledgerEntryId, "ledgerEntryId must not be null");
        this.ledgerEntryId = ledgerEntryId;
        this.retryCount = 0;
        addStep(SagaStepName.RECORD_LEDGER, SagaStepStatus.SUCCEEDED, "entryId=" + ledgerEntryId);
        completeTerminal(SagaState.COMPLETED);
    }

    public void onLedgerRejected(String reason, Duration stepTimeout) {
        requireState(SagaState.AWAITING_LEDGER);
        this.failureReason = reason;
        this.retryCount = 0;
        addStep(SagaStepName.RECORD_LEDGER, SagaStepStatus.FAILED, reason);
        transitionTo(SagaState.COMPENSATING_PSP_REFUND, stepTimeout);
        addStep(SagaStepName.REFUND_PSP, SagaStepStatus.STARTED, "Compensating after ledger rejection");
    }

    public void requestRefund(String reason, Duration stepTimeout) {
        requireState(SagaState.COMPLETED);
        this.failureReason = reason;
        this.retryCount = 0;
        transitionTo(SagaState.COMPENSATING_PSP_REFUND, stepTimeout);
        addStep(SagaStepName.REFUND_PSP, SagaStepStatus.STARTED, reason);
    }

    public void onPspRefunded(UUID refundId, Duration stepTimeout) {
        requireState(SagaState.COMPENSATING_PSP_REFUND);
        Objects.requireNonNull(refundId, "refundId must not be null");
        this.pspRefundId = refundId;
        this.retryCount = 0;
        addStep(SagaStepName.REFUND_PSP, SagaStepStatus.COMPENSATED, "refundId=" + refundId);
        if (ledgerEntryId != null) {
            transitionTo(SagaState.COMPENSATING_LEDGER_REVERSAL, stepTimeout);
            addStep(SagaStepName.REVERSE_LEDGER, SagaStepStatus.STARTED, "entryId=" + ledgerEntryId);
        } else if (hasCapturedHold()) {
            transitionTo(SagaState.COMPENSATING_WALLET_REVERSAL, stepTimeout);
            addStep(SagaStepName.REVERSE_WALLET_CAPTURE, SagaStepStatus.STARTED, "holdId=" + holdId);
        } else {
            transitionTo(SagaState.COMPENSATING_HOLD_RELEASE, stepTimeout);
            addStep(SagaStepName.RELEASE_HOLD, SagaStepStatus.STARTED, "holdId=" + holdId);
        }
    }

    public void onPspRefundFailed(String reason) {
        requireState(SagaState.COMPENSATING_PSP_REFUND);
        this.failureReason = reason;
        addStep(SagaStepName.REFUND_PSP, SagaStepStatus.FAILED, reason);
        completeTerminal(SagaState.MANUAL_INTERVENTION);
    }

    public void onLedgerReversed(Duration stepTimeout) {
        requireState(SagaState.COMPENSATING_LEDGER_REVERSAL);
        this.retryCount = 0;
        addStep(SagaStepName.REVERSE_LEDGER, SagaStepStatus.COMPENSATED, "entryId=" + ledgerEntryId);
        transitionTo(SagaState.COMPENSATING_WALLET_REVERSAL, stepTimeout);
        addStep(SagaStepName.REVERSE_WALLET_CAPTURE, SagaStepStatus.STARTED, "holdId=" + holdId);
    }

    public void onLedgerReversalFailed(String reason) {
        requireState(SagaState.COMPENSATING_LEDGER_REVERSAL);
        this.failureReason = reason;
        addStep(SagaStepName.REVERSE_LEDGER, SagaStepStatus.FAILED, reason);
        completeTerminal(SagaState.MANUAL_INTERVENTION);
    }

    public void onWalletCaptureReversed() {
        requireState(SagaState.COMPENSATING_WALLET_REVERSAL);
        this.retryCount = 0;
        addStep(SagaStepName.REVERSE_WALLET_CAPTURE, SagaStepStatus.COMPENSATED, "holdId=" + holdId);
        completeTerminal(SagaState.FAILED);
    }

    public void onWalletCaptureReversalFailed(String reason) {
        requireState(SagaState.COMPENSATING_WALLET_REVERSAL);
        this.failureReason = reason;
        addStep(SagaStepName.REVERSE_WALLET_CAPTURE, SagaStepStatus.FAILED, reason);
        completeTerminal(SagaState.MANUAL_INTERVENTION);
    }

    public void onHoldReleased() {
        requireState(SagaState.COMPENSATING_HOLD_RELEASE);
        this.retryCount = 0;
        addStep(SagaStepName.RELEASE_HOLD, SagaStepStatus.COMPENSATED, "holdId=" + holdId);
        completeTerminal(SagaState.FAILED);
    }

    public void onHoldReleaseFailed(String reason) {
        requireState(SagaState.COMPENSATING_HOLD_RELEASE);
        this.failureReason = reason;
        addStep(SagaStepName.RELEASE_HOLD, SagaStepStatus.FAILED, reason);
        completeTerminal(SagaState.MANUAL_INTERVENTION);
    }

    public boolean canRetryCurrentStep() {
        return !state.isTerminal() && retryCount < maxRetries;
    }

    public void recordRetryAttempt(Duration stepTimeout, String detail) {
        if (state.isTerminal()) {
            throw new PaymentRuleViolationException("Cannot retry terminal saga " + id);
        }
        if (retryCount >= maxRetries) {
            throw new PaymentRuleViolationException("Max retries exceeded for saga " + id);
        }
        this.retryCount++;
        Instant now = Instant.now();
        this.stepDeadlineAt = now.plus(stepTimeout);
        this.updatedAt = now;
        addStep(currentStepName(), SagaStepStatus.TIMED_OUT, detail + " (retry " + retryCount + "/" + maxRetries + ")");
    }

    public void escalateManualIntervention(String reason) {
        this.failureReason = reason;
        addStep(currentStepName(), SagaStepStatus.TIMED_OUT, reason);
        completeTerminal(SagaState.MANUAL_INTERVENTION);
    }

    public void timeoutBeforePsp(Duration stepTimeout, String reason) {
        requireState(SagaState.AWAITING_HOLD);
        this.failureReason = reason;
        this.retryCount = 0;
        addStep(SagaStepName.HOLD_WALLET, SagaStepStatus.TIMED_OUT, reason);
        transitionTo(SagaState.COMPENSATING_HOLD_RELEASE, stepTimeout);
        addStep(SagaStepName.RELEASE_HOLD, SagaStepStatus.STARTED, "Defensive release after hold timeout");
    }

    public boolean hasCapturedHold() {
        return steps.stream()
                .anyMatch(s -> s.stepName() == SagaStepName.CAPTURE_HOLD && s.status() == SagaStepStatus.SUCCEEDED);
    }

    private SagaStepName currentStepName() {
        return switch (state) {
            case STARTED, AWAITING_HOLD -> SagaStepName.HOLD_WALLET;
            case CHARGING_PSP -> SagaStepName.CHARGE_PSP;
            case AWAITING_CAPTURE -> SagaStepName.CAPTURE_HOLD;
            case AWAITING_LEDGER -> SagaStepName.RECORD_LEDGER;
            case COMPENSATING_PSP_REFUND -> SagaStepName.REFUND_PSP;
            case COMPENSATING_HOLD_RELEASE -> SagaStepName.RELEASE_HOLD;
            case COMPENSATING_WALLET_REVERSAL -> SagaStepName.REVERSE_WALLET_CAPTURE;
            case COMPENSATING_LEDGER_REVERSAL -> SagaStepName.REVERSE_LEDGER;
            case COMPLETED, FAILED, MANUAL_INTERVENTION -> SagaStepName.RECORD_LEDGER;
        };
    }

    private void transitionTo(SagaState target, Duration stepTimeout) {
        Instant now = Instant.now();
        this.state = target;
        this.stepDeadlineAt = now.plus(stepTimeout);
        this.updatedAt = now;
    }

    private void completeTerminal(SagaState terminalState) {
        this.state = terminalState;
        this.stepDeadlineAt = null;
        this.updatedAt = Instant.now();
    }

    private void addStep(SagaStepName name, SagaStepStatus status, String detail) {
        this.steps.add(SagaStep.of(name, status, detail));
    }

    private void requireState(SagaState expected) {
        if (this.state != expected) {
            throw new PaymentRuleViolationException(
                    "Saga " + id + " expected state " + expected + " but was " + this.state);
        }
    }

    public UUID id() {
        return id;
    }

    public UUID paymentId() {
        return paymentId;
    }

    public UUID walletId() {
        return walletId;
    }

    public Money amount() {
        return amount;
    }

    public String cardToken() {
        return cardToken;
    }

    public String idempotencyKey() {
        return idempotencyKey;
    }

    public SagaState state() {
        return state;
    }

    public UUID holdId() {
        return holdId;
    }

    public UUID pspChargeId() {
        return pspChargeId;
    }

    public UUID pspRefundId() {
        return pspRefundId;
    }

    public UUID ledgerEntryId() {
        return ledgerEntryId;
    }

    public String failureReason() {
        return failureReason;
    }

    public int retryCount() {
        return retryCount;
    }

    public int maxRetries() {
        return maxRetries;
    }

    public Instant stepDeadlineAt() {
        return stepDeadlineAt;
    }

    public Instant createdAt() {
        return createdAt;
    }

    public Instant updatedAt() {
        return updatedAt;
    }

    public Long version() {
        return version;
    }

    public List<SagaStep> steps() {
        return List.copyOf(steps);
    }
}
