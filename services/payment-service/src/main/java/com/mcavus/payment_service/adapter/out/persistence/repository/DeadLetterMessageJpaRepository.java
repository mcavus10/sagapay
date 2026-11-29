package com.mcavus.payment_service.adapter.out.persistence.repository;

import com.mcavus.payment_service.adapter.out.persistence.entity.DeadLetterMessageEntity;
import com.mcavus.payment_service.domain.DeadLetterMessage;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface DeadLetterMessageJpaRepository extends JpaRepository<DeadLetterMessageEntity, UUID> {

    List<DeadLetterMessageEntity> findByStatusOrderByReceivedAtAsc(DeadLetterMessage.Status status);
}
