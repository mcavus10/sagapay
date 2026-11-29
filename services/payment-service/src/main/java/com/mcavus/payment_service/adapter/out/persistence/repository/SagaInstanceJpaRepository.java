package com.mcavus.payment_service.adapter.out.persistence.repository;

import com.mcavus.payment_service.adapter.out.persistence.entity.SagaInstanceEntity;
import com.mcavus.payment_service.domain.SagaState;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SagaInstanceJpaRepository extends JpaRepository<SagaInstanceEntity, UUID> {

    @EntityGraph(attributePaths = "steps")
    Optional<SagaInstanceEntity> findWithStepsById(UUID id);

    @EntityGraph(attributePaths = "steps")
    Optional<SagaInstanceEntity> findByPaymentId(UUID paymentId);

    @EntityGraph(attributePaths = "steps")
    @Query("""
            SELECT s FROM SagaInstanceEntity s
            WHERE s.stepDeadlineAt IS NOT NULL
              AND s.stepDeadlineAt <= :now
              AND s.state NOT IN ('COMPLETED', 'FAILED', 'MANUAL_INTERVENTION')
            ORDER BY s.stepDeadlineAt ASC
            """)
    List<SagaInstanceEntity> findExpiredActiveSagas(@Param("now") Instant now);

    @EntityGraph(attributePaths = "steps")
    List<SagaInstanceEntity> findByState(SagaState state);
}
