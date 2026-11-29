package com.mcavus.payment_service.adapter.in.web;

import com.mcavus.payment_service.application.port.in.DeadLetterAdminUseCase;
import com.mcavus.payment_service.application.port.in.RecoverStuckSagasUseCase;
import com.mcavus.payment_service.domain.DeadLetterMessage;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/admin")
public class AdminController {

    private final RecoverStuckSagasUseCase recoverStuckSagasUseCase;
    private final DeadLetterAdminUseCase deadLetterAdminUseCase;

    public AdminController(
            RecoverStuckSagasUseCase recoverStuckSagasUseCase,
            DeadLetterAdminUseCase deadLetterAdminUseCase) {
        this.recoverStuckSagasUseCase = recoverStuckSagasUseCase;
        this.deadLetterAdminUseCase = deadLetterAdminUseCase;
    }

    @GetMapping("/sagas/stuck")
    public List<PaymentController.SagaResponse> stuckSagas() {
        return recoverStuckSagasUseCase.findStuckSagas().stream()
                .map(PaymentController.SagaResponse::from)
                .toList();
    }

    @PostMapping("/sagas/{sagaId}/retry")
    public PaymentController.SagaResponse retrySaga(@PathVariable UUID sagaId) {
        return PaymentController.SagaResponse.from(recoverStuckSagasUseCase.retrySaga(sagaId));
    }

    @PostMapping("/sagas/recover")
    public RecoverySummary recoverExpired() {
        return new RecoverySummary(recoverStuckSagasUseCase.recoverExpiredSagas());
    }

    @GetMapping("/dlq")
    public List<DeadLetterMessage> pendingDlq() {
        return deadLetterAdminUseCase.listPending();
    }

    @PostMapping("/dlq/{messageId}/replay")
    public DeadLetterMessage replayDlq(@PathVariable UUID messageId) {
        return deadLetterAdminUseCase.replay(messageId);
    }

    public record RecoverySummary(int processedCount) {
    }
}
