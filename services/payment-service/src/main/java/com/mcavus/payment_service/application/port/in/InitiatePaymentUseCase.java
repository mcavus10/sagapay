package com.mcavus.payment_service.application.port.in;

import com.mcavus.payment_service.domain.Money;
import com.mcavus.payment_service.domain.PaymentOrder;

import java.util.UUID;

public interface InitiatePaymentUseCase {

    PaymentOrder initiate(InitiatePaymentCommand command);

    record InitiatePaymentCommand(UUID walletId, Money amount, String cardToken, String idempotencyKey) {
    }
}
