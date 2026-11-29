package com.mcavus.payment_service.adapter.out.persistence;

import com.mcavus.payment_service.adapter.out.persistence.entity.DeadLetterMessageEntity;
import com.mcavus.payment_service.adapter.out.persistence.repository.DeadLetterMessageJpaRepository;
import com.mcavus.payment_service.application.port.out.DeadLetterRepositoryPort;
import com.mcavus.payment_service.domain.DeadLetterMessage;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Component
public class DeadLetterPersistenceAdapter implements DeadLetterRepositoryPort {

    private final DeadLetterMessageJpaRepository repository;

    public DeadLetterPersistenceAdapter(DeadLetterMessageJpaRepository repository) {
        this.repository = repository;
    }

    @Override
    public DeadLetterMessage save(DeadLetterMessage message) {
        DeadLetterMessageEntity entity = repository.findById(message.id())
                .orElseGet(() -> newEntity(message));
        entity.setStatus(message.status());
        entity.setReplayedAt(message.replayedAt());
        return toDomain(repository.save(entity));
    }

    @Override
    public Optional<DeadLetterMessage> findById(UUID id) {
        return repository.findById(id).map(this::toDomain);
    }

    @Override
    public List<DeadLetterMessage> findByStatus(DeadLetterMessage.Status status) {
        return repository.findByStatusOrderByReceivedAtAsc(status).stream()
                .map(this::toDomain)
                .toList();
    }

    private DeadLetterMessageEntity newEntity(DeadLetterMessage message) {
        DeadLetterMessageEntity entity = new DeadLetterMessageEntity();
        entity.setId(message.id());
        entity.setSourceTopic(message.sourceTopic());
        entity.setDlqTopic(message.dlqTopic());
        entity.setMessageKey(message.messageKey());
        entity.setEventType(message.eventType());
        entity.setPayload(message.payload());
        entity.setExceptionClass(message.exceptionClass());
        entity.setErrorMessage(message.errorMessage());
        entity.setReceivedAt(message.receivedAt());
        return entity;
    }

    private DeadLetterMessage toDomain(DeadLetterMessageEntity entity) {
        return new DeadLetterMessage(
                entity.getId(),
                entity.getSourceTopic(),
                entity.getDlqTopic(),
                entity.getMessageKey(),
                entity.getEventType(),
                entity.getPayload(),
                entity.getExceptionClass(),
                entity.getErrorMessage(),
                entity.getStatus(),
                entity.getReceivedAt(),
                entity.getReplayedAt());
    }
}
