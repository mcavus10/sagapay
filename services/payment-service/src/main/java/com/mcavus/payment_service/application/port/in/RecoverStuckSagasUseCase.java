package com.mcavus.payment_service.application.port.in;

import com.mcavus.payment_service.domain.SagaInstance;

import java.util.List;
import java.util.UUID;

public interface RecoverStuckSagasUseCase {

    int recoverExpiredSagas();

    List<SagaInstance> findStuckSagas();

    SagaInstance retrySaga(UUID sagaId);
}
