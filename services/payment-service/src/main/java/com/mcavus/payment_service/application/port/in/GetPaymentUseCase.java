package com.mcavus.payment_service.application.port.in;

import com.mcavus.payment_service.domain.PaymentOrder;
import com.mcavus.payment_service.domain.SagaInstance;

import java.util.UUID;

public interface GetPaymentUseCase {

    PaymentDetails findPayment(UUID paymentId);

    record PaymentDetails(PaymentOrder order, SagaInstance saga) {
    }
}
