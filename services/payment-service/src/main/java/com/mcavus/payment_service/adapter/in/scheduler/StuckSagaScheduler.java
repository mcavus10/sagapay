package com.mcavus.payment_service.adapter.in.scheduler;

import com.mcavus.payment_service.application.port.in.RecoverStuckSagasUseCase;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class StuckSagaScheduler {

    private final RecoverStuckSagasUseCase recoverStuckSagasUseCase;

    public StuckSagaScheduler(RecoverStuckSagasUseCase recoverStuckSagasUseCase) {
        this.recoverStuckSagasUseCase = recoverStuckSagasUseCase;
    }

    @Scheduled(fixedDelayString = "${sagapay.saga.recovery-interval-ms:5000}")
    public void detectAndRecover() {
        recoverStuckSagasUseCase.recoverExpiredSagas();
    }
}
