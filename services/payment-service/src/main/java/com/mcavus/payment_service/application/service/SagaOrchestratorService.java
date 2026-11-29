package com.mcavus.payment_service.application.service;

import com.mcavus.payment_service.application.port.in.HandleLedgerReplyUseCase;
import com.mcavus.payment_service.application.port.in.HandleWalletReplyUseCase;
import com.mcavus.payment_service.application.port.out.InboxPort;
import com.mcavus.payment_service.application.port.out.OutboxPort;
import com.mcavus.payment_service.application.port.out.PaymentOrderRepositoryPort;
import com.mcavus.payment_service.application.port.out.PspPort;
import com.mcavus.payment_service.application.port.out.SagaInstanceRepositoryPort;
import com.mcavus.payment_service.application.port.out.SagaOutboxFactoryPort;
import com.mcavus.payment_service.application.port.out.TransactionPort;
import com.mcavus.payment_service.domain.PaymentOrder;
import com.mcavus.payment_service.domain.SagaInstance;
import com.mcavus.payment_service.domain.SagaState;

import java.util.Optional;
import java.util.UUID;

public class SagaOrchestratorService implements HandleWalletReplyUseCase, HandleLedgerReplyUseCase {

    private final SagaInstanceRepositoryPort sagaRepository;
    private final PaymentOrderRepositoryPort paymentOrderRepository;
    private final InboxPort inboxPort;
    private final OutboxPort outboxPort;
    private final SagaOutboxFactoryPort outboxFactory;
    private final PspPort pspPort;
    private final TransactionPort transactionPort;
    private final SagaSettings settings;

    public SagaOrchestratorService(
            SagaInstanceRepositoryPort sagaRepository,
            PaymentOrderRepositoryPort paymentOrderRepository,
            InboxPort inboxPort,
            OutboxPort outboxPort,
            SagaOutboxFactoryPort outboxFactory,
            PspPort pspPort,
            TransactionPort transactionPort,
            SagaSettings settings) {
        this.sagaRepository = sagaRepository;
        this.paymentOrderRepository = paymentOrderRepository;
        this.inboxPort = inboxPort;
        this.outboxPort = outboxPort;
        this.outboxFactory = outboxFactory;
        this.pspPort = pspPort;
        this.transactionPort = transactionPort;
        this.settings = settings;
    }

    @Override
    public void onHoldPlaced(UUID eventId, UUID sagaId, UUID holdId) {
        boolean shouldCharge = Boolean.TRUE.equals(transactionPort.execute(() -> {
            if (!inboxPort.markIfNew(eventId, "WalletHoldPlacedEvent")) {
                return false;
            }
            SagaInstance saga = sagaRepository.findById(sagaId).orElse(null);
            if (saga == null || saga.state() != SagaState.AWAITING_HOLD) {
                return false;
            }
            saga.onHoldPlaced(holdId, settings.stepTimeout());
            sagaRepository.save(saga);
            return true;
        }));
        if (shouldCharge) {
            executePspCharge(sagaId);
        }
    }

    public void executePspCharge(UUID sagaId) {
        SagaInstance snapshot = sagaRepository.findById(sagaId).orElse(null);
        if (snapshot == null || snapshot.state() != SagaState.CHARGING_PSP) {
            return;
        }

        PspPort.ChargeOutcome outcome = pspPort.charge(
                snapshot.paymentId(),
                snapshot.amount(),
                snapshot.cardToken(),
                snapshot.idempotencyKey());

        if (outcome instanceof PspPort.ChargeOutcome.Failed failed && failed.indeterminate()) {
            Optional<PspPort.ChargeOutcome> probed = pspPort.findChargeByIdempotencyKey(snapshot.idempotencyKey());
            if (probed.isPresent()) {
                outcome = probed.get();
            }
        }

        PspPort.ChargeOutcome finalOutcome = outcome;
        transactionPort.run(() -> {
            SagaInstance saga = sagaRepository.findById(sagaId).orElse(null);
            if (saga == null || saga.state() != SagaState.CHARGING_PSP) {
                return;
            }
            PaymentOrder order = paymentOrderRepository.findById(saga.paymentId()).orElseThrow();
            switch (finalOutcome) {
                case PspPort.ChargeOutcome.Succeeded succeeded -> {
                    saga.onPspCharged(succeeded.chargeId(), settings.stepTimeout());
                    sagaRepository.save(saga);
                    outboxPort.enqueue(outboxFactory.captureHoldCommand(saga));
                }
                case PspPort.ChargeOutcome.Failed failed -> {
                    if (!failed.indeterminate()) {
                        saga.onPspChargeFailed(failed.reason(), settings.stepTimeout());
                        order.markCompensating(failed.reason());
                        sagaRepository.save(saga);
                        paymentOrderRepository.save(order);
                        outboxPort.enqueue(outboxFactory.releaseHoldCommand(saga, failed.reason()));
                    }
                }
            }
        });
    }

    @Override
    public void onHoldRejected(UUID eventId, UUID sagaId, String reason) {
        transactionPort.run(() -> {
            if (!inboxPort.markIfNew(eventId, "WalletHoldRejectedEvent")) {
                return;
            }
            SagaInstance saga = sagaRepository.findById(sagaId).orElse(null);
            if (saga == null || saga.state() != SagaState.AWAITING_HOLD) {
                return;
            }
            PaymentOrder order = paymentOrderRepository.findById(saga.paymentId()).orElseThrow();
            saga.onHoldRejected(reason);
            order.markFailed(reason);
            sagaRepository.save(saga);
            paymentOrderRepository.save(order);
            outboxPort.enqueue(outboxFactory.paymentFailedEvent(saga));
        });
    }

    @Override
    public void onHoldCaptured(UUID eventId, UUID sagaId) {
        transactionPort.run(() -> {
            if (!inboxPort.markIfNew(eventId, "WalletHoldCapturedEvent")) {
                return;
            }
            SagaInstance saga = sagaRepository.findById(sagaId).orElse(null);
            if (saga == null || saga.state() != SagaState.AWAITING_CAPTURE) {
                return;
            }
            saga.onHoldCaptured(settings.stepTimeout());
            sagaRepository.save(saga);
            outboxPort.enqueue(outboxFactory.recordLedgerTopUpCommand(saga));
        });
    }

    @Override
    public void onCaptureRejected(UUID eventId, UUID sagaId, String reason) {
        boolean shouldRefund = Boolean.TRUE.equals(transactionPort.execute(() -> {
            if (!inboxPort.markIfNew(eventId, "WalletCaptureRejectedEvent")) {
                return false;
            }
            SagaInstance saga = sagaRepository.findById(sagaId).orElse(null);
            if (saga == null || saga.state() != SagaState.AWAITING_CAPTURE) {
                return false;
            }
            PaymentOrder order = paymentOrderRepository.findById(saga.paymentId()).orElseThrow();
            saga.onCaptureRejected(reason, settings.stepTimeout());
            order.markCompensating(reason);
            sagaRepository.save(saga);
            paymentOrderRepository.save(order);
            return true;
        }));
        if (shouldRefund) {
            executePspRefund(sagaId);
        }
    }

    @Override
    public void onTopUpRecorded(UUID eventId, UUID sagaId, UUID entryId) {
        transactionPort.run(() -> {
            if (!inboxPort.markIfNew(eventId, "LedgerTopUpRecordedEvent")) {
                return;
            }
            SagaInstance saga = sagaRepository.findById(sagaId).orElse(null);
            if (saga == null || saga.state() != SagaState.AWAITING_LEDGER) {
                return;
            }
            PaymentOrder order = paymentOrderRepository.findById(saga.paymentId()).orElseThrow();
            saga.onLedgerRecorded(entryId);
            order.markCompleted();
            sagaRepository.save(saga);
            paymentOrderRepository.save(order);
            outboxPort.enqueue(outboxFactory.paymentCompletedEvent(saga));
        });
    }

    @Override
    public void onTopUpRejected(UUID eventId, UUID sagaId, String reason) {
        boolean shouldRefund = Boolean.TRUE.equals(transactionPort.execute(() -> {
            if (!inboxPort.markIfNew(eventId, "LedgerTopUpRejectedEvent")) {
                return false;
            }
            SagaInstance saga = sagaRepository.findById(sagaId).orElse(null);
            if (saga == null || saga.state() != SagaState.AWAITING_LEDGER) {
                return false;
            }
            PaymentOrder order = paymentOrderRepository.findById(saga.paymentId()).orElseThrow();
            saga.onLedgerRejected(reason, settings.stepTimeout());
            order.markCompensating(reason);
            sagaRepository.save(saga);
            paymentOrderRepository.save(order);
            return true;
        }));
        if (shouldRefund) {
            executePspRefund(sagaId);
        }
    }

    public void executePspRefund(UUID sagaId) {
        SagaInstance snapshot = sagaRepository.findById(sagaId).orElse(null);
        if (snapshot == null || snapshot.state() != SagaState.COMPENSATING_PSP_REFUND) {
            return;
        }
        if (snapshot.pspChargeId() == null) {
            return;
        }

        PspPort.RefundOutcome outcome = pspPort.refund(
                snapshot.pspChargeId(),
                snapshot.paymentId(),
                snapshot.amount(),
                snapshot.idempotencyKey());

        transactionPort.run(() -> {
            SagaInstance saga = sagaRepository.findById(sagaId).orElse(null);
            if (saga == null || saga.state() != SagaState.COMPENSATING_PSP_REFUND) {
                return;
            }
            PaymentOrder order = paymentOrderRepository.findById(saga.paymentId()).orElseThrow();
            switch (outcome) {
                case PspPort.RefundOutcome.Succeeded succeeded -> {
                    saga.onPspRefunded(succeeded.refundId(), settings.stepTimeout());
                    sagaRepository.save(saga);
                    enqueueNextCompensationCommand(saga);
                }
                case PspPort.RefundOutcome.Failed failed -> {
                    saga.onPspRefundFailed(failed.reason());
                    order.markManualIntervention(failed.reason());
                    sagaRepository.save(saga);
                    paymentOrderRepository.save(order);
                }
            }
        });
    }

    @Override
    public void onTopUpReversed(UUID eventId, UUID sagaId) {
        transactionPort.run(() -> {
            if (!inboxPort.markIfNew(eventId, "LedgerTopUpReversedEvent")) {
                return;
            }
            SagaInstance saga = sagaRepository.findById(sagaId).orElse(null);
            if (saga == null || saga.state() != SagaState.COMPENSATING_LEDGER_REVERSAL) {
                return;
            }
            saga.onLedgerReversed(settings.stepTimeout());
            sagaRepository.save(saga);
            outboxPort.enqueue(outboxFactory.reverseWalletCaptureCommand(saga, saga.failureReason()));
        });
    }

    @Override
    public void onReversalRejected(UUID eventId, UUID sagaId, String reason) {
        transactionPort.run(() -> {
            if (!inboxPort.markIfNew(eventId, "LedgerReversalRejectedEvent")) {
                return;
            }
            SagaInstance saga = sagaRepository.findById(sagaId).orElse(null);
            if (saga == null || saga.state() != SagaState.COMPENSATING_LEDGER_REVERSAL) {
                return;
            }
            PaymentOrder order = paymentOrderRepository.findById(saga.paymentId()).orElseThrow();
            saga.onLedgerReversalFailed(reason);
            order.markManualIntervention(reason);
            sagaRepository.save(saga);
            paymentOrderRepository.save(order);
        });
    }

    @Override
    public void onHoldReleased(UUID eventId, UUID sagaId) {
        transactionPort.run(() -> {
            if (!inboxPort.markIfNew(eventId, "WalletHoldReleasedEvent")) {
                return;
            }
            SagaInstance saga = sagaRepository.findById(sagaId).orElse(null);
            if (saga == null || saga.state() != SagaState.COMPENSATING_HOLD_RELEASE) {
                return;
            }
            PaymentOrder order = paymentOrderRepository.findById(saga.paymentId()).orElseThrow();
            saga.onHoldReleased();
            order.markFailed(saga.failureReason());
            sagaRepository.save(saga);
            paymentOrderRepository.save(order);
            outboxPort.enqueue(outboxFactory.paymentFailedEvent(saga));
        });
    }

    @Override
    public void onHoldReleaseFailed(UUID eventId, UUID sagaId, String reason) {
        transactionPort.run(() -> {
            if (!inboxPort.markIfNew(eventId, "WalletReleaseRejectedEvent")) {
                return;
            }
            SagaInstance saga = sagaRepository.findById(sagaId).orElse(null);
            if (saga == null || saga.state() != SagaState.COMPENSATING_HOLD_RELEASE) {
                return;
            }
            PaymentOrder order = paymentOrderRepository.findById(saga.paymentId()).orElseThrow();
            saga.onHoldReleaseFailed(reason);
            order.markManualIntervention(reason);
            sagaRepository.save(saga);
            paymentOrderRepository.save(order);
        });
    }

    @Override
    public void onWalletCaptureReversed(UUID eventId, UUID sagaId) {
        transactionPort.run(() -> {
            if (!inboxPort.markIfNew(eventId, "WalletCaptureReversedEvent")) {
                return;
            }
            SagaInstance saga = sagaRepository.findById(sagaId).orElse(null);
            if (saga == null || saga.state() != SagaState.COMPENSATING_WALLET_REVERSAL) {
                return;
            }
            PaymentOrder order = paymentOrderRepository.findById(saga.paymentId()).orElseThrow();
            saga.onWalletCaptureReversed();
            order.markFailed(saga.failureReason());
            sagaRepository.save(saga);
            paymentOrderRepository.save(order);
            outboxPort.enqueue(outboxFactory.paymentFailedEvent(saga));
        });
    }

    @Override
    public void onWalletCaptureReversalFailed(UUID eventId, UUID sagaId, String reason) {
        transactionPort.run(() -> {
            if (!inboxPort.markIfNew(eventId, "WalletCaptureReversalRejectedEvent")) {
                return;
            }
            SagaInstance saga = sagaRepository.findById(sagaId).orElse(null);
            if (saga == null || saga.state() != SagaState.COMPENSATING_WALLET_REVERSAL) {
                return;
            }
            PaymentOrder order = paymentOrderRepository.findById(saga.paymentId()).orElseThrow();
            saga.onWalletCaptureReversalFailed(reason);
            order.markManualIntervention(reason);
            sagaRepository.save(saga);
            paymentOrderRepository.save(order);
        });
    }

    private void enqueueNextCompensationCommand(SagaInstance saga) {
        switch (saga.state()) {
            case COMPENSATING_LEDGER_REVERSAL ->
                    outboxPort.enqueue(outboxFactory.reverseLedgerTopUpCommand(saga, saga.failureReason()));
            case COMPENSATING_WALLET_REVERSAL ->
                    outboxPort.enqueue(outboxFactory.reverseWalletCaptureCommand(saga, saga.failureReason()));
            case COMPENSATING_HOLD_RELEASE ->
                    outboxPort.enqueue(outboxFactory.releaseHoldCommand(saga, saga.failureReason()));
            default -> {
            }
        }
    }
}
