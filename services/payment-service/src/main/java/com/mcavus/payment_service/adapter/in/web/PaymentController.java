package com.mcavus.payment_service.adapter.in.web;

import com.mcavus.payment_service.application.port.in.GetPaymentUseCase;
import com.mcavus.payment_service.application.port.in.InitiatePaymentUseCase;
import com.mcavus.payment_service.application.port.in.RefundPaymentUseCase;
import com.mcavus.payment_service.domain.Money;
import com.mcavus.payment_service.domain.PaymentOrder;
import com.mcavus.payment_service.domain.PaymentStatus;
import com.mcavus.payment_service.domain.SagaInstance;
import com.mcavus.payment_service.domain.SagaState;
import com.mcavus.payment_service.domain.SagaStep;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.net.URI;
import java.time.Instant;
import java.util.Currency;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

@RestController
@RequestMapping("/payments")
public class PaymentController {

    private final InitiatePaymentUseCase initiatePaymentUseCase;
    private final GetPaymentUseCase getPaymentUseCase;
    private final RefundPaymentUseCase refundPaymentUseCase;

    public PaymentController(
            InitiatePaymentUseCase initiatePaymentUseCase,
            GetPaymentUseCase getPaymentUseCase,
            RefundPaymentUseCase refundPaymentUseCase) {
        this.initiatePaymentUseCase = initiatePaymentUseCase;
        this.getPaymentUseCase = getPaymentUseCase;
        this.refundPaymentUseCase = refundPaymentUseCase;
    }

    @PostMapping
    public ResponseEntity<PaymentOrderResponse> initiate(
            @RequestHeader(value = "Idempotency-Key", required = false) String headerKey,
            @RequestBody InitiatePaymentRequest request) {
        String idempotencyKey = (headerKey != null && !headerKey.isBlank()) ? headerKey : request.idempotencyKey();
        PaymentOrder order = initiatePaymentUseCase.initiate(new InitiatePaymentUseCase.InitiatePaymentCommand(
                request.walletId(),
                new Money(request.amount(), Currency.getInstance(request.currency())),
                request.cardToken(),
                idempotencyKey));
        return ResponseEntity.accepted()
                .location(URI.create("/payments/" + order.id()))
                .body(PaymentOrderResponse.from(order));
    }

    @GetMapping("/{paymentId}")
    public PaymentDetailsResponse findPayment(@PathVariable UUID paymentId) {
        GetPaymentUseCase.PaymentDetails details = getPaymentUseCase.findPayment(paymentId);
        return PaymentDetailsResponse.from(details.order(), details.saga());
    }

    @PostMapping("/{paymentId}/refund")
    public SagaResponse refund(
            @PathVariable UUID paymentId,
            @RequestBody(required = false) RefundRequest request) {
        String reason = request != null ? request.reason() : null;
        return SagaResponse.from(refundPaymentUseCase.refund(paymentId, reason));
    }

    public record InitiatePaymentRequest(
            UUID walletId,
            BigDecimal amount,
            String currency,
            String cardToken,
            String idempotencyKey) {
        public InitiatePaymentRequest {
            Objects.requireNonNull(walletId, "walletId is required");
            Objects.requireNonNull(amount, "amount is required");
            Objects.requireNonNull(currency, "currency is required");
            Objects.requireNonNull(cardToken, "cardToken is required");
        }
    }

    public record RefundRequest(String reason) {
    }

    public record PaymentOrderResponse(
            UUID id,
            UUID walletId,
            BigDecimal amount,
            String currency,
            PaymentStatus status,
            String failureReason,
            Instant createdAt,
            Instant updatedAt) {

        static PaymentOrderResponse from(PaymentOrder order) {
            return new PaymentOrderResponse(
                    order.id(),
                    order.walletId(),
                    order.amount().amount(),
                    order.amount().currency().getCurrencyCode(),
                    order.status(),
                    order.failureReason(),
                    order.createdAt(),
                    order.updatedAt());
        }
    }

    public record SagaResponse(
            UUID id,
            UUID paymentId,
            SagaState state,
            UUID holdId,
            UUID pspChargeId,
            UUID pspRefundId,
            UUID ledgerEntryId,
            String failureReason,
            int retryCount,
            Instant stepDeadlineAt,
            List<SagaStep> steps) {

        static SagaResponse from(SagaInstance saga) {
            return new SagaResponse(
                    saga.id(),
                    saga.paymentId(),
                    saga.state(),
                    saga.holdId(),
                    saga.pspChargeId(),
                    saga.pspRefundId(),
                    saga.ledgerEntryId(),
                    saga.failureReason(),
                    saga.retryCount(),
                    saga.stepDeadlineAt(),
                    saga.steps());
        }
    }

    public record PaymentDetailsResponse(PaymentOrderResponse payment, SagaResponse saga) {
        static PaymentDetailsResponse from(PaymentOrder order, SagaInstance saga) {
            return new PaymentDetailsResponse(PaymentOrderResponse.from(order), SagaResponse.from(saga));
        }
    }
}
