package com.mcavus.payment_service.adapter.out.persistence;

import com.mcavus.payment_service.adapter.out.persistence.entity.SagaInstanceEntity;
import com.mcavus.payment_service.adapter.out.persistence.entity.SagaStepEntity;
import com.mcavus.payment_service.adapter.out.persistence.repository.SagaInstanceJpaRepository;
import com.mcavus.payment_service.application.port.out.SagaInstanceRepositoryPort;
import com.mcavus.payment_service.domain.Money;
import com.mcavus.payment_service.domain.SagaInstance;
import com.mcavus.payment_service.domain.SagaState;
import com.mcavus.payment_service.domain.SagaStep;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Component
public class SagaInstancePersistenceAdapter implements SagaInstanceRepositoryPort {

    private final SagaInstanceJpaRepository repository;

    public SagaInstancePersistenceAdapter(SagaInstanceJpaRepository repository) {
        this.repository = repository;
    }

    @Override
    public SagaInstance save(SagaInstance saga) {
        SagaInstanceEntity entity = saga.version() == null
                ? newEntity(saga)
                : repository.findWithStepsById(saga.id()).orElseGet(() -> newEntity(saga));

        entity.setState(saga.state());
        entity.setHoldId(saga.holdId());
        entity.setPspChargeId(saga.pspChargeId());
        entity.setPspRefundId(saga.pspRefundId());
        entity.setLedgerEntryId(saga.ledgerEntryId());
        entity.setFailureReason(saga.failureReason());
        entity.setRetryCount(saga.retryCount());
        entity.setStepDeadlineAt(saga.stepDeadlineAt());
        entity.setUpdatedAt(saga.updatedAt());

        Set<UUID> existingStepIds = entity.getSteps().stream()
                .map(SagaStepEntity::getId)
                .collect(Collectors.toSet());
        for (SagaStep step : saga.steps()) {
            if (!existingStepIds.contains(step.id())) {
                entity.getSteps().add(toStepEntity(step));
            }
        }

        return toDomain(repository.saveAndFlush(entity));
    }

    @Override
    public Optional<SagaInstance> findById(UUID id) {
        return repository.findWithStepsById(id).map(this::toDomain);
    }

    @Override
    public Optional<SagaInstance> findByPaymentId(UUID paymentId) {
        return repository.findByPaymentId(paymentId).map(this::toDomain);
    }

    @Override
    public List<SagaInstance> findExpiredActiveSagas(Instant now) {
        return repository.findExpiredActiveSagas(now).stream()
                .map(this::toDomain)
                .toList();
    }

    @Override
    public List<SagaInstance> findByState(SagaState state) {
        return repository.findByState(state).stream()
                .map(this::toDomain)
                .toList();
    }

    private SagaInstanceEntity newEntity(SagaInstance saga) {
        SagaInstanceEntity entity = new SagaInstanceEntity();
        entity.setId(saga.id());
        entity.setPaymentId(saga.paymentId());
        entity.setWalletId(saga.walletId());
        entity.setAmount(saga.amount().amount());
        entity.setCurrency(saga.amount().currency());
        entity.setCardToken(saga.cardToken());
        entity.setIdempotencyKey(saga.idempotencyKey());
        entity.setMaxRetries(saga.maxRetries());
        entity.setCreatedAt(saga.createdAt());
        return entity;
    }

    private SagaStepEntity toStepEntity(SagaStep step) {
        SagaStepEntity entity = new SagaStepEntity();
        entity.setId(step.id());
        entity.setStepName(step.stepName());
        entity.setStatus(step.status());
        entity.setDetail(step.detail());
        entity.setOccurredAt(step.occurredAt());
        return entity;
    }

    private SagaInstance toDomain(SagaInstanceEntity entity) {
        List<SagaStep> steps = entity.getSteps().stream()
                .map(s -> new SagaStep(s.getId(), s.getStepName(), s.getStatus(), s.getDetail(), s.getOccurredAt()))
                .toList();
        return SagaInstance.reconstitute(
                entity.getId(),
                entity.getPaymentId(),
                entity.getWalletId(),
                new Money(entity.getAmount(), entity.getCurrency()),
                entity.getCardToken(),
                entity.getIdempotencyKey(),
                entity.getState(),
                entity.getHoldId(),
                entity.getPspChargeId(),
                entity.getPspRefundId(),
                entity.getLedgerEntryId(),
                entity.getFailureReason(),
                entity.getRetryCount(),
                entity.getMaxRetries(),
                entity.getStepDeadlineAt(),
                entity.getCreatedAt(),
                entity.getUpdatedAt(),
                entity.getVersion(),
                steps);
    }
}
