package com.mcavus.payment_service.application.port.out;

import com.mcavus.payment_service.domain.PaymentOrder;

import java.util.Optional;
import java.util.UUID;

public interface PaymentOrderRepositoryPort {

    PaymentOrder save(PaymentOrder order);

    Optional<PaymentOrder> findById(UUID id);

    Optional<PaymentOrder> findByIdempotencyKey(String idempotencyKey);
}
