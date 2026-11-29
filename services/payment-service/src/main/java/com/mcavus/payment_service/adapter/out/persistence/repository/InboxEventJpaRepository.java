package com.mcavus.payment_service.adapter.out.persistence.repository;

import com.mcavus.payment_service.adapter.out.persistence.entity.InboxEventEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface InboxEventJpaRepository extends JpaRepository<InboxEventEntity, UUID> {
}
