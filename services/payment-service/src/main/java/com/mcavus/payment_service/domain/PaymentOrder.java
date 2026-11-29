package com.mcavus.payment_service.domain;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

public class PaymentOrder {

    private final UUID id;
    private final UUID walletId;
    private final Money amount;
    private final String cardToken;
    private final String idempotencyKey;
    private PaymentStatus status;
    private String failureReason;
    private final Instant createdAt;
    private Instant updatedAt;
    private final Long version;

    private PaymentOrder(
            UUID id,
            UUID walletId,
            Money amount,
            String cardToken,
            String idempotencyKey,
            PaymentStatus status,
            String failureReason,
            Instant createdAt,
            Instant updatedAt,
            Long version) {
        this.id = id;
        this.walletId = walletId;
        this.amount = amount;
        this.cardToken = cardToken;
        this.idempotencyKey = idempotencyKey;
        this.status = status;
        this.failureReason = failureReason;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
        this.version = version;
    }

    public static PaymentOrder initiate(UUID walletId, Money amount, String cardToken, String idempotencyKey) {
        Objects.requireNonNull(walletId, "walletId must not be null");
        Objects.requireNonNull(amount, "amount must not be null");
        if (!amount.isPositive()) {
            throw new PaymentRuleViolationException("Payment amount must be positive: " + amount);
        }
        if (cardToken == null || cardToken.isBlank()) {
            throw new PaymentRuleViolationException("cardToken must not be blank");
        }
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new PaymentRuleViolationException("idempotencyKey must not be blank");
        }
        Instant now = Instant.now();
        return new PaymentOrder(
                UUID.randomUUID(),
                walletId,
                amount,
                cardToken,
                idempotencyKey,
                PaymentStatus.INITIATED,
                null,
                now,
                now,
                null);
    }

    public static PaymentOrder reconstitute(
            UUID id,
            UUID walletId,
            Money amount,
            String cardToken,
            String idempotencyKey,
            PaymentStatus status,
            String failureReason,
            Instant createdAt,
            Instant updatedAt,
            Long version) {
        return new PaymentOrder(
                id, walletId, amount, cardToken, idempotencyKey, status, failureReason, createdAt, updatedAt, version);
    }

    public void markProcessing() {
        if (status != PaymentStatus.INITIATED) {
            throw new PaymentRuleViolationException("Cannot move payment from " + status + " to PROCESSING");
        }
        status = PaymentStatus.PROCESSING;
        updatedAt = Instant.now();
    }

    public void markCompleted() {
        if (status != PaymentStatus.PROCESSING && status != PaymentStatus.INITIATED) {
            throw new PaymentRuleViolationException("Cannot move payment from " + status + " to COMPLETED");
        }
        status = PaymentStatus.COMPLETED;
        failureReason = null;
        updatedAt = Instant.now();
    }

    public void markCompensating(String reason) {
        if (status == PaymentStatus.FAILED || status == PaymentStatus.MANUAL_INTERVENTION) {
            throw new PaymentRuleViolationException("Cannot move payment from " + status + " to COMPENSATING");
        }
        status = PaymentStatus.COMPENSATING;
        failureReason = reason;
        updatedAt = Instant.now();
    }

    public void markFailed(String reason) {
        if (status == PaymentStatus.COMPLETED) {
            throw new PaymentRuleViolationException("Completed payment cannot move directly to FAILED without compensation");
        }
        status = PaymentStatus.FAILED;
        if (reason != null && !reason.isBlank()) {
            failureReason = reason;
        }
        updatedAt = Instant.now();
    }

    public void markManualIntervention(String reason) {
        status = PaymentStatus.MANUAL_INTERVENTION;
        failureReason = reason;
        updatedAt = Instant.now();
    }

    public UUID id() {
        return id;
    }

    public UUID walletId() {
        return walletId;
    }

    public Money amount() {
        return amount;
    }

    public String cardToken() {
        return cardToken;
    }

    public String idempotencyKey() {
        return idempotencyKey;
    }

    public PaymentStatus status() {
        return status;
    }

    public String failureReason() {
        return failureReason;
    }

    public Instant createdAt() {
        return createdAt;
    }

    public Instant updatedAt() {
        return updatedAt;
    }

    public Long version() {
        return version;
    }
}
