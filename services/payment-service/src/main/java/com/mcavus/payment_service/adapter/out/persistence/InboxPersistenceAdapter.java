package com.mcavus.payment_service.adapter.out.persistence;

import com.mcavus.payment_service.adapter.out.persistence.entity.InboxEventEntity;
import com.mcavus.payment_service.adapter.out.persistence.repository.InboxEventJpaRepository;
import com.mcavus.payment_service.application.port.out.InboxPort;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Component
public class InboxPersistenceAdapter implements InboxPort {

    private final InboxEventJpaRepository repository;

    public InboxPersistenceAdapter(InboxEventJpaRepository repository) {
        this.repository = repository;
    }

    @Override
    public boolean markIfNew(UUID eventId, String eventType) {
        if (repository.existsById(eventId)) {
            return false;
        }
        repository.save(new InboxEventEntity(eventId, eventType));
        return true;
    }
}
