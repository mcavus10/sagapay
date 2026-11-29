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
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class StuckSagaRecoveryServiceTest {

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
    private final SagaSettings settings = new SagaSettings(Duration.ofSeconds(30), 1);

    private StuckSagaRecoveryService recoveryService;
    private PaymentOrder order;
    private SagaInstance saga;

    @BeforeEach
    void setUp() {
        SagaOrchestratorService orchestrator = new SagaOrchestratorService(
                sagaRepository, paymentOrderRepository, inboxPort, outboxPort,
                outboxFactory, pspPort, directTx, settings);
        recoveryService = new StuckSagaRecoveryService(
                sagaRepository, paymentOrderRepository, outboxPort, outboxFactory,
                pspPort, orchestrator, directTx, settings);

        order = PaymentOrder.initiate(UUID.randomUUID(), Money.of("100", "TRY"), "tok_visa", "idem-stuck");
        order.markProcessing();
        saga = SagaInstance.start(order, settings.stepTimeout(), settings.maxRetries());

        lenient().when(sagaRepository.findById(saga.id())).thenReturn(Optional.of(saga));
        lenient().when(paymentOrderRepository.findById(order.id())).thenReturn(Optional.of(order));
        lenient().when(sagaRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        lenient().when(paymentOrderRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    void retriesExpiredAwaitHoldWhenRetriesRemain() {
        when(sagaRepository.findExpiredActiveSagas(any())).thenReturn(List.of(saga));

        int recovered = recoveryService.recoverExpiredSagas();

        assertEquals(1, recovered);
        assertEquals(1, saga.retryCount());
        assertEquals(SagaState.AWAITING_HOLD, saga.state());
        ArgumentCaptor<OutboxMessage> captor = ArgumentCaptor.forClass(OutboxMessage.class);
        verify(outboxPort).enqueue(captor.capture());
        assertEquals("PlaceHoldCommand", captor.getValue().eventType());
    }

    @Test
    void escalatesExpiredCaptureToManualInterventionAfterMaxRetries() {
        saga.onHoldPlaced(UUID.randomUUID(), settings.stepTimeout());
        saga.onPspCharged(UUID.randomUUID(), settings.stepTimeout());
        saga.recordRetryAttempt(settings.stepTimeout(), "Attempt 1");
        when(sagaRepository.findExpiredActiveSagas(any())).thenReturn(List.of(saga));

        recoveryService.recoverExpiredSagas();

        assertEquals(SagaState.MANUAL_INTERVENTION, saga.state());
        assertEquals(PaymentStatus.MANUAL_INTERVENTION, order.status());
    }
}
