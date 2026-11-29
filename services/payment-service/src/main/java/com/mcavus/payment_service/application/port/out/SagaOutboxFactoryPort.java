package com.mcavus.payment_service.application.port.out;

import com.mcavus.payment_service.domain.OutboxMessage;
import com.mcavus.payment_service.domain.SagaInstance;

public interface SagaOutboxFactoryPort {

    OutboxMessage placeHoldCommand(SagaInstance saga);

    OutboxMessage captureHoldCommand(SagaInstance saga);

    OutboxMessage releaseHoldCommand(SagaInstance saga, String reason);

    OutboxMessage reverseWalletCaptureCommand(SagaInstance saga, String reason);

    OutboxMessage recordLedgerTopUpCommand(SagaInstance saga);

    OutboxMessage reverseLedgerTopUpCommand(SagaInstance saga, String reason);

    OutboxMessage paymentCompletedEvent(SagaInstance saga);

    OutboxMessage paymentFailedEvent(SagaInstance saga);
}
