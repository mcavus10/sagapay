package com.mcavus.payment_service.application.port.out;

import com.mcavus.payment_service.domain.SagaInstance;
import com.mcavus.payment_service.domain.SagaState;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SagaInstanceRepositoryPort {

    SagaInstance save(SagaInstance saga);

    Optional<SagaInstance> findById(UUID id);

    Optional<SagaInstance> findByPaymentId(UUID paymentId);

    List<SagaInstance> findExpiredActiveSagas(Instant now);

    List<SagaInstance> findByState(SagaState state);
}
