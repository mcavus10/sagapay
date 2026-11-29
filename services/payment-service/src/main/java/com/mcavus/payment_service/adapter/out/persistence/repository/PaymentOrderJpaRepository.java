package com.mcavus.payment_service.adapter.out.persistence.repository;

import com.mcavus.payment_service.adapter.out.persistence.entity.PaymentOrderEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface PaymentOrderJpaRepository extends JpaRepository<PaymentOrderEntity, UUID> {

    Optional<PaymentOrderEntity> findByIdempotencyKey(String idempotencyKey);
}
