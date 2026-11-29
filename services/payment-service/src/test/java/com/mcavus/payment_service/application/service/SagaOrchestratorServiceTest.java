package com.mcavus.payment_service.application.service;

import com.mcavus.payment_service.adapter.out.messaging.SagaOutboxFactoryAdapter;
import com.mcavus.payment_service.application.port.out.InboxPort;
import com.mcavus.payment_service.application.port.out.OutboxPort;
import com.mcavus.payment_service.application.port.out.PaymentOrderRepositoryPort;
import com.mcavus.payment_service.application.port.out.PspPort;
import com.mcavus.payment_service.application.port.out.SagaInstanceRepositoryPort;
import com.mcavus.payment_service.application.port.out.SagaOutboxFactoryPort;
import com.mcavus.payment_service.application.port.out.TransactionPort;
import com.mcavus.payment_service.domain.Money;
import com.mcavus.payment_service.domain.OutboxMessage;
import com.mcavus.payment_service.domain.PaymentOrder;
import com.mcavus.payment_service.domain.PaymentStatus;
import com.mcavus.payment_service.domain.SagaInstance;
import com.mcavus.payment_service.domain.SagaState;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SagaOrchestratorServiceTest {

    @Mock
    private SagaInstanceRepositoryPort sagaRepository;

    @Mock
    private PaymentOrderRepositoryPort paymentOrderRepository;

    @Mock
    private InboxPort inboxPort;

    @Mock
    private OutboxPort outboxPort;

    @Mock
    private PspPort pspPort;

    private final SagaOutboxFactoryPort outboxFactory = new SagaOutboxFactoryAdapter(JsonMapper.builder().build());
    private final TransactionPort directTx = new TransactionPort() {
        @Override
        public <T> T execute(Supplier<T> action) {
            return action.get();
        }
    };
    private final SagaSettings settings = new SagaSettings(Duration.ofSeconds(30), 3);

    private SagaOrchestratorService orchestrator;
    private PaymentOrder order;
    private SagaInstance saga;

    @BeforeEach
    void setUp() {
        orchestrator = new SagaOrchestratorService(
                sagaRepository, paymentOrderRepository, inboxPort, outboxPort,
                outboxFactory, pspPort, directTx, settings);
        order = PaymentOrder.initiate(UUID.randomUUID(), Money.of("100", "TRY"), "tok_visa", "idem-1");
        order.markProcessing();
        saga = SagaInstance.start(order, settings.stepTimeout(), settings.maxRetries());

        lenient().when(sagaRepository.findById(saga.id())).thenReturn(Optional.of(saga));
        lenient().when(paymentOrderRepository.findById(order.id())).thenReturn(Optional.of(order));
        lenient().when(sagaRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        lenient().when(paymentOrderRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    void skipsDuplicateInboxEvent() {
        UUID eventId = UUID.randomUUID();
        when(inboxPort.markIfNew(eventId, "WalletHoldPlacedEvent")).thenReturn(false);

        orchestrator.onHoldPlaced(eventId, saga.id(), UUID.randomUUID());

        verify(pspPort, never()).charge(any(), any(), any(), any());
        verify(outboxPort, never()).enqueue(any());
    }

    @Test
    void holdPlacedTriggersPspChargeAndCaptureCommand() {
        UUID eventId = UUID.randomUUID();
        UUID holdId = UUID.randomUUID();
        UUID chargeId = UUID.randomUUID();
        when(inboxPort.markIfNew(eventId, "WalletHoldPlacedEvent")).thenReturn(true);
        when(pspPort.charge(order.id(), order.amount(), order.cardToken(), order.idempotencyKey()))
                .thenReturn(new PspPort.ChargeOutcome.Succeeded(chargeId));

        orchestrator.onHoldPlaced(eventId, saga.id(), holdId);

        assertEquals(SagaState.AWAITING_CAPTURE, saga.state());
        assertEquals(chargeId, saga.pspChargeId());
        ArgumentCaptor<OutboxMessage> msgCaptor = ArgumentCaptor.forClass(OutboxMessage.class);
        verify(outboxPort).enqueue(msgCaptor.capture());
        assertEquals("CaptureHoldCommand", msgCaptor.getValue().eventType());
    }

    @Test
    void pspDeclineCompensatesWithReleaseHoldCommand() {
        UUID eventId = UUID.randomUUID();
        UUID holdId = UUID.randomUUID();
        when(inboxPort.markIfNew(eventId, "WalletHoldPlacedEvent")).thenReturn(true);
        when(pspPort.charge(order.id(), order.amount(), order.cardToken(), order.idempotencyKey()))
                .thenReturn(new PspPort.ChargeOutcome.Failed("CARD_DECLINED", false));

        orchestrator.onHoldPlaced(eventId, saga.id(), holdId);

        assertEquals(SagaState.COMPENSATING_HOLD_RELEASE, saga.state());
        assertEquals(PaymentStatus.COMPENSATING, order.status());
        ArgumentCaptor<OutboxMessage> msgCaptor = ArgumentCaptor.forClass(OutboxMessage.class);
        verify(outboxPort).enqueue(msgCaptor.capture());
        assertEquals("ReleaseHoldCommand", msgCaptor.getValue().eventType());
    }

    @Test
    void indeterminatePspTimeoutRecoversForwardWhenProbeFindsSucceededCharge() {
        UUID eventId = UUID.randomUUID();
        UUID holdId = UUID.randomUUID();
        UUID chargeId = UUID.randomUUID();
        when(inboxPort.markIfNew(eventId, "WalletHoldPlacedEvent")).thenReturn(true);
        when(pspPort.charge(order.id(), order.amount(), order.cardToken(), order.idempotencyKey()))
                .thenReturn(new PspPort.ChargeOutcome.Failed("PSP request timed out", true));
        when(pspPort.findChargeByIdempotencyKey(order.idempotencyKey()))
                .thenReturn(Optional.of(new PspPort.ChargeOutcome.Succeeded(chargeId)));

        orchestrator.onHoldPlaced(eventId, saga.id(), holdId);

        assertEquals(SagaState.AWAITING_CAPTURE, saga.state());
        assertEquals(chargeId, saga.pspChargeId());
    }

    @Test
    void ledgerRejectionAfterCaptureRefundsPspAndReversesWalletCapture() {
        UUID holdId = UUID.randomUUID();
        UUID chargeId = UUID.randomUUID();
        UUID refundId = UUID.randomUUID();
        saga.onHoldPlaced(holdId, settings.stepTimeout());
        saga.onPspCharged(chargeId, settings.stepTimeout());
        saga.onHoldCaptured(settings.stepTimeout());

        UUID rejectEventId = UUID.randomUUID();
        when(inboxPort.markIfNew(rejectEventId, "LedgerTopUpRejectedEvent")).thenReturn(true);
        when(pspPort.refund(chargeId, order.id(), order.amount(), order.idempotencyKey()))
                .thenReturn(new PspPort.RefundOutcome.Succeeded(refundId));

        orchestrator.onTopUpRejected(rejectEventId, saga.id(), "Ledger invariant failed");

        assertEquals(SagaState.COMPENSATING_WALLET_REVERSAL, saga.state());
        assertEquals(refundId, saga.pspRefundId());
        ArgumentCaptor<OutboxMessage> msgCaptor = ArgumentCaptor.forClass(OutboxMessage.class);
        verify(outboxPort).enqueue(msgCaptor.capture());
        assertEquals("ReverseWalletCaptureCommand", msgCaptor.getValue().eventType());
    }
}
