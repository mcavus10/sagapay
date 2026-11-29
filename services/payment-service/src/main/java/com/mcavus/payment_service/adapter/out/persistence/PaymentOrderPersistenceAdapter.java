package com.mcavus.payment_service.adapter.out.persistence;

import com.mcavus.payment_service.adapter.out.persistence.entity.PaymentOrderEntity;
import com.mcavus.payment_service.adapter.out.persistence.repository.PaymentOrderJpaRepository;
import com.mcavus.payment_service.application.port.out.PaymentOrderRepositoryPort;
import com.mcavus.payment_service.domain.Money;
import com.mcavus.payment_service.domain.PaymentOrder;
import org.springframework.stereotype.Component;

import java.util.Optional;
import java.util.UUID;

@Component
public class PaymentOrderPersistenceAdapter implements PaymentOrderRepositoryPort {

    private final PaymentOrderJpaRepository repository;

    public PaymentOrderPersistenceAdapter(PaymentOrderJpaRepository repository) {
        this.repository = repository;
    }

    @Override
    public PaymentOrder save(PaymentOrder order) {
        PaymentOrderEntity entity = order.version() == null
                ? newEntity(order)
                : repository.findById(order.id()).orElseGet(() -> newEntity(order));
        entity.setStatus(order.status());
        entity.setFailureReason(order.failureReason());
        entity.setUpdatedAt(order.updatedAt());
        return toDomain(repository.saveAndFlush(entity));
    }

    @Override
    public Optional<PaymentOrder> findById(UUID id) {
        return repository.findById(id).map(this::toDomain);
    }

    @Override
    public Optional<PaymentOrder> findByIdempotencyKey(String idempotencyKey) {
        return repository.findByIdempotencyKey(idempotencyKey).map(this::toDomain);
    }

    private PaymentOrderEntity newEntity(PaymentOrder order) {
        PaymentOrderEntity entity = new PaymentOrderEntity();
        entity.setId(order.id());
        entity.setWalletId(order.walletId());
        entity.setAmount(order.amount().amount());
        entity.setCurrency(order.amount().currency());
        entity.setCardToken(order.cardToken());
        entity.setIdempotencyKey(order.idempotencyKey());
        entity.setCreatedAt(order.createdAt());
        return entity;
    }

    private PaymentOrder toDomain(PaymentOrderEntity entity) {
        return PaymentOrder.reconstitute(
                entity.getId(),
                entity.getWalletId(),
                new Money(entity.getAmount(), entity.getCurrency()),
                entity.getCardToken(),
                entity.getIdempotencyKey(),
                entity.getStatus(),
                entity.getFailureReason(),
                entity.getCreatedAt(),
                entity.getUpdatedAt(),
                entity.getVersion());
    }
}
