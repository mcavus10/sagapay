package com.mcavus.payment_service.application.port.in;

import com.mcavus.payment_service.domain.SagaInstance;

import java.util.UUID;

public interface RefundPaymentUseCase {

    SagaInstance refund(UUID paymentId, String reason);
}
