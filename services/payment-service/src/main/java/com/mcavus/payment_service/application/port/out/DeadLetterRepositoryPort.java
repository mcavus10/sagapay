package com.mcavus.payment_service.application.port.out;

import com.mcavus.payment_service.domain.DeadLetterMessage;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface DeadLetterRepositoryPort {

    DeadLetterMessage save(DeadLetterMessage message);

    Optional<DeadLetterMessage> findById(UUID id);

    List<DeadLetterMessage> findByStatus(DeadLetterMessage.Status status);
}
