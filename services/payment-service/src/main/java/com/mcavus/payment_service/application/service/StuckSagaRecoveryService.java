package com.mcavus.payment_service.application.service;

import com.mcavus.payment_service.application.port.in.RecoverStuckSagasUseCase;
import com.mcavus.payment_service.application.port.out.OutboxPort;
import com.mcavus.payment_service.application.port.out.PaymentOrderRepositoryPort;
import com.mcavus.payment_service.application.port.out.PspPort;
import com.mcavus.payment_service.application.port.out.SagaInstanceRepositoryPort;
import com.mcavus.payment_service.application.port.out.SagaOutboxFactoryPort;
import com.mcavus.payment_service.application.port.out.TransactionPort;
import com.mcavus.payment_service.domain.PaymentOrder;
import com.mcavus.payment_service.domain.PaymentRuleViolationException;
import com.mcavus.payment_service.domain.SagaInstance;
import com.mcavus.payment_service.domain.SagaState;

import java.time.Instant;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.UUID;

public class StuckSagaRecoveryService implements RecoverStuckSagasUseCase {

    private final SagaInstanceRepositoryPort sagaRepository;
    private final PaymentOrderRepositoryPort paymentOrderRepository;
    private final OutboxPort outboxPort;
    private final SagaOutboxFactoryPort outboxFactory;
    private final PspPort pspPort;
    private final SagaOrchestratorService orchestrator;
    private final TransactionPort transactionPort;
    private final SagaSettings settings;

    public StuckSagaRecoveryService(
            SagaInstanceRepositoryPort sagaRepository,
            PaymentOrderRepositoryPort paymentOrderRepository,
            OutboxPort outboxPort,
            SagaOutboxFactoryPort outboxFactory,
            PspPort pspPort,
            SagaOrchestratorService orchestrator,
            TransactionPort transactionPort,
            SagaSettings settings) {
        this.sagaRepository = sagaRepository;
        this.paymentOrderRepository = paymentOrderRepository;
        this.outboxPort = outboxPort;
        this.outboxFactory = outboxFactory;
        this.pspPort = pspPort;
        this.orchestrator = orchestrator;
        this.transactionPort = transactionPort;
        this.settings = settings;
    }

    @Override
    public int recoverExpiredSagas() {
        List<SagaInstance> expired = sagaRepository.findExpiredActiveSagas(Instant.now());
        int recovered = 0;
        for (SagaInstance saga : expired) {
            recoverSingle(saga.id());
            recovered++;
        }
        return recovered;
    }

    @Override
    public List<SagaInstance> findStuckSagas() {
        return sagaRepository.findByState(SagaState.MANUAL_INTERVENTION);
    }

    @Override
    public SagaInstance retrySaga(UUID sagaId) {
        SagaInstance current = sagaRepository.findById(sagaId)
                .orElseThrow(() -> new NoSuchElementException("Saga not found: " + sagaId));
        if (current.state() == SagaState.COMPLETED || current.state() == SagaState.FAILED) {
            throw new PaymentRuleViolationException("Terminal saga cannot be retried: " + sagaId);
        }
        if (current.state() == SagaState.CHARGING_PSP) {
            orchestrator.executePspCharge(sagaId);
        } else if (current.state() == SagaState.COMPENSATING_PSP_REFUND) {
            orchestrator.executePspRefund(sagaId);
        } else {
            transactionPort.run(() -> {
                SagaInstance saga = sagaRepository.findById(sagaId).orElseThrow();
                dispatchCommandForState(saga);
                sagaRepository.save(saga);
            });
        }
        return sagaRepository.findById(sagaId).orElseThrow();
    }

    private void recoverSingle(UUID sagaId) {
        SagaInstance snapshot = sagaRepository.findById(sagaId).orElse(null);
        if (snapshot == null || snapshot.state().isTerminal()) {
            return;
        }

        if (snapshot.state() == SagaState.CHARGING_PSP) {
            recoverChargingPsp(snapshot);
            return;
        }
        if (snapshot.state() == SagaState.COMPENSATING_PSP_REFUND) {
            recoverRefundingPsp(snapshot);
            return;
        }

        transactionPort.run(() -> {
            SagaInstance saga = sagaRepository.findById(sagaId).orElse(null);
            if (saga == null || saga.state().isTerminal()) {
                return;
            }
            if (!saga.canRetryCurrentStep()) {
                if (saga.state() == SagaState.AWAITING_HOLD) {
                    PaymentOrder order = paymentOrderRepository.findById(saga.paymentId()).orElseThrow();
                    String reason = "Hold step timed out after max retries";
                    saga.timeoutBeforePsp(settings.stepTimeout(), reason);
                    order.markCompensating(reason);
                    sagaRepository.save(saga);
                    paymentOrderRepository.save(order);
                    outboxPort.enqueue(outboxFactory.releaseHoldCommand(saga, reason));
                    return;
                }
                escalate(saga, "Step " + saga.state() + " timed out after max retries");
                return;
            }
            saga.recordRetryAttempt(settings.stepTimeout(), "Step deadline expired");
            dispatchCommandForState(saga);
            sagaRepository.save(saga);
        });
    }

    private void recoverChargingPsp(SagaInstance snapshot) {
        Optional<PspPort.ChargeOutcome> probed = pspPort.findChargeByIdempotencyKey(snapshot.idempotencyKey());
        if (probed.isPresent()) {
            PspPort.ChargeOutcome outcome = probed.get();
            transactionPort.run(() -> {
                SagaInstance saga = sagaRepository.findById(snapshot.id()).orElse(null);
                if (saga == null || saga.state() != SagaState.CHARGING_PSP) {
                    return;
                }
                PaymentOrder order = paymentOrderRepository.findById(saga.paymentId()).orElseThrow();
                switch (outcome) {
                    case PspPort.ChargeOutcome.Succeeded succeeded -> {
                        saga.onPspCharged(succeeded.chargeId(), settings.stepTimeout());
                        sagaRepository.save(saga);
                        outboxPort.enqueue(outboxFactory.captureHoldCommand(saga));
                    }
                    case PspPort.ChargeOutcome.Failed failed -> {
                        saga.onPspChargeFailed(failed.reason(), settings.stepTimeout());
                        order.markCompensating(failed.reason());
                        sagaRepository.save(saga);
                        paymentOrderRepository.save(order);
                        outboxPort.enqueue(outboxFactory.releaseHoldCommand(saga, failed.reason()));
                    }
                }
            });
            return;
        }

        boolean shouldRetry = Boolean.TRUE.equals(transactionPort.execute(() -> {
            SagaInstance saga = sagaRepository.findById(snapshot.id()).orElse(null);
            if (saga == null || saga.state() != SagaState.CHARGING_PSP) {
                return false;
            }
            if (!saga.canRetryCurrentStep()) {
                PaymentOrder order = paymentOrderRepository.findById(saga.paymentId()).orElseThrow();
                String reason = "PSP charge unreachable after max retries";
                saga.onPspChargeFailed(reason, settings.stepTimeout());
                order.markCompensating(reason);
                sagaRepository.save(saga);
                paymentOrderRepository.save(order);
                outboxPort.enqueue(outboxFactory.releaseHoldCommand(saga, reason));
                return false;
            }
            saga.recordRetryAttempt(settings.stepTimeout(), "Retrying indeterminate PSP charge");
            sagaRepository.save(saga);
            return true;
        }));
        if (shouldRetry) {
            orchestrator.executePspCharge(snapshot.id());
        }
    }

    private void recoverRefundingPsp(SagaInstance snapshot) {
        boolean shouldRetry = Boolean.TRUE.equals(transactionPort.execute(() -> {
            SagaInstance saga = sagaRepository.findById(snapshot.id()).orElse(null);
            if (saga == null || saga.state() != SagaState.COMPENSATING_PSP_REFUND) {
                return false;
            }
            if (!saga.canRetryCurrentStep()) {
                escalate(saga, "PSP refund timed out after max retries");
                return false;
            }
            saga.recordRetryAttempt(settings.stepTimeout(), "Retrying PSP refund");
            sagaRepository.save(saga);
            return true;
        }));
        if (shouldRetry) {
            orchestrator.executePspRefund(snapshot.id());
        }
    }

    private void dispatchCommandForState(SagaInstance saga) {
        switch (saga.state()) {
            case AWAITING_HOLD -> outboxPort.enqueue(outboxFactory.placeHoldCommand(saga));
            case AWAITING_CAPTURE -> outboxPort.enqueue(outboxFactory.captureHoldCommand(saga));
            case AWAITING_LEDGER -> outboxPort.enqueue(outboxFactory.recordLedgerTopUpCommand(saga));
            case COMPENSATING_HOLD_RELEASE ->
                    outboxPort.enqueue(outboxFactory.releaseHoldCommand(saga, saga.failureReason()));
            case COMPENSATING_WALLET_REVERSAL ->
                    outboxPort.enqueue(outboxFactory.reverseWalletCaptureCommand(saga, saga.failureReason()));
            case COMPENSATING_LEDGER_REVERSAL ->
                    outboxPort.enqueue(outboxFactory.reverseLedgerTopUpCommand(saga, saga.failureReason()));
            default -> {
            }
        }
    }

    private void escalate(SagaInstance saga, String reason) {
        PaymentOrder order = paymentOrderRepository.findById(saga.paymentId()).orElseThrow();
        saga.escalateManualIntervention(reason);
        order.markManualIntervention(reason);
        sagaRepository.save(saga);
        paymentOrderRepository.save(order);
    }
}
