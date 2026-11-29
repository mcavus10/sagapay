package com.mcavus.payment_service.application.service;

import com.mcavus.payment_service.application.port.in.GetPaymentUseCase;
import com.mcavus.payment_service.application.port.in.InitiatePaymentUseCase;
import com.mcavus.payment_service.application.port.in.RefundPaymentUseCase;
import com.mcavus.payment_service.application.port.out.OutboxPort;
import com.mcavus.payment_service.application.port.out.PaymentOrderRepositoryPort;
import com.mcavus.payment_service.application.port.out.SagaInstanceRepositoryPort;
import com.mcavus.payment_service.application.port.out.SagaOutboxFactoryPort;
import com.mcavus.payment_service.application.port.out.TransactionPort;
import com.mcavus.payment_service.domain.PaymentOrder;
import com.mcavus.payment_service.domain.PaymentRuleViolationException;
import com.mcavus.payment_service.domain.SagaInstance;
import com.mcavus.payment_service.domain.SagaState;

import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.UUID;

public class PaymentApplicationService implements InitiatePaymentUseCase, GetPaymentUseCase, RefundPaymentUseCase {

    private final PaymentOrderRepositoryPort paymentOrderRepository;
    private final SagaInstanceRepositoryPort sagaInstanceRepository;
    private final OutboxPort outboxPort;
    private final SagaOutboxFactoryPort outboxFactory;
    private final TransactionPort transactionPort;
    private final SagaOrchestratorService sagaOrchestrator;
    private final SagaSettings settings;

    public PaymentApplicationService(
            PaymentOrderRepositoryPort paymentOrderRepository,
            SagaInstanceRepositoryPort sagaInstanceRepository,
            OutboxPort outboxPort,
            SagaOutboxFactoryPort outboxFactory,
            TransactionPort transactionPort,
            SagaOrchestratorService sagaOrchestrator,
            SagaSettings settings) {
        this.paymentOrderRepository = paymentOrderRepository;
        this.sagaInstanceRepository = sagaInstanceRepository;
        this.outboxPort = outboxPort;
        this.outboxFactory = outboxFactory;
        this.transactionPort = transactionPort;
        this.sagaOrchestrator = sagaOrchestrator;
        this.settings = settings;
    }

    @Override
    public PaymentOrder initiate(InitiatePaymentCommand command) {
        return transactionPort.execute(() -> {
            Optional<PaymentOrder> existing = paymentOrderRepository.findByIdempotencyKey(command.idempotencyKey());
            if (existing.isPresent()) {
                PaymentOrder order = existing.get();
                if (!order.walletId().equals(command.walletId()) || !order.amount().equals(command.amount())) {
                    throw new PaymentRuleViolationException(
                            "Idempotency key already used with different payment parameters: " + command.idempotencyKey());
                }
                return order;
            }

            PaymentOrder order = PaymentOrder.initiate(
                    command.walletId(),
                    command.amount(),
                    command.cardToken(),
                    command.idempotencyKey());
            order.markProcessing();
            PaymentOrder savedOrder = paymentOrderRepository.save(order);

            SagaInstance saga = SagaInstance.start(savedOrder, settings.stepTimeout(), settings.maxRetries());
            SagaInstance savedSaga = sagaInstanceRepository.save(saga);
            outboxPort.enqueue(outboxFactory.placeHoldCommand(savedSaga));
            return savedOrder;
        });
    }

    @Override
    public PaymentDetails findPayment(UUID paymentId) {
        PaymentOrder order = paymentOrderRepository.findById(paymentId)
                .orElseThrow(() -> new NoSuchElementException("Payment not found: " + paymentId));
        SagaInstance saga = sagaInstanceRepository.findByPaymentId(paymentId)
                .orElseThrow(() -> new NoSuchElementException("Saga not found for payment: " + paymentId));
        return new PaymentDetails(order, saga);
    }

    @Override
    public SagaInstance refund(UUID paymentId, String reason) {
        String refundReason = (reason == null || reason.isBlank()) ? "Refund requested" : reason;
        UUID sagaId = transactionPort.execute(() -> {
            PaymentOrder order = paymentOrderRepository.findById(paymentId)
                    .orElseThrow(() -> new NoSuchElementException("Payment not found: " + paymentId));
            SagaInstance saga = sagaInstanceRepository.findByPaymentId(paymentId)
                    .orElseThrow(() -> new NoSuchElementException("Saga not found for payment: " + paymentId));

            if (saga.state() != SagaState.COMPLETED) {
                throw new PaymentRuleViolationException(
                        "Only completed payments can be refunded, current saga state: " + saga.state());
            }
            order.markCompensating(refundReason);
            saga.requestRefund(refundReason, settings.stepTimeout());
            paymentOrderRepository.save(order);
            sagaInstanceRepository.save(saga);
            return saga.id();
        });

        sagaOrchestrator.executePspRefund(sagaId);
        return sagaInstanceRepository.findById(sagaId)
                .orElseThrow(() -> new NoSuchElementException("Saga not found: " + sagaId));
    }
}
