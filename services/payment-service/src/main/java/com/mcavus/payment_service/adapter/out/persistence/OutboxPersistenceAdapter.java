package com.mcavus.payment_service.adapter.out.persistence;

import com.mcavus.payment_service.adapter.out.persistence.entity.OutboxEventEntity;
import com.mcavus.payment_service.adapter.out.persistence.repository.OutboxEventJpaRepository;
import com.mcavus.payment_service.application.port.out.OutboxPort;
import com.mcavus.payment_service.domain.OutboxMessage;
import org.springframework.stereotype.Component;

@Component
public class OutboxPersistenceAdapter implements OutboxPort {

    private final OutboxEventJpaRepository repository;

    public OutboxPersistenceAdapter(OutboxEventJpaRepository repository) {
        this.repository = repository;
    }

    @Override
    public void enqueue(OutboxMessage message) {
        OutboxEventEntity entity = new OutboxEventEntity();
        entity.setId(message.id());
        entity.setAggregateType(message.aggregateType());
        entity.setAggregateId(message.aggregateId());
        entity.setEventType(message.eventType());
        entity.setTopic(message.topic());
        entity.setMessageKey(message.messageKey());
        entity.setPayload(message.payload());
        entity.setCreatedAt(message.createdAt());
        entity.setAttempts(0);
        repository.save(entity);
    }
}
