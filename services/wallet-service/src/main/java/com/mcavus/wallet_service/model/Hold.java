package com.mcavus.wallet_service.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Currency;
import java.util.UUID;

@Entity
@Table(name = "wallet_hold")
public class Hold {

    public enum Status { HELD, CAPTURED, RELEASED, REVERSED }

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "wallet_id", nullable = false, updatable = false)
    private UUID walletId;

    @Column(name = "payment_id", updatable = false)
    private UUID paymentId;

    @Column(nullable = false, updatable = false, precision = 19, scale = 4)
    private BigDecimal amount;

    @Column(nullable = false, updatable = false, length = 3)
    private Currency currency;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private Status status;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected Hold() {
    }

    Hold(UUID walletId, Money amount) {
        this(walletId, amount, null);
    }

    Hold(UUID walletId, Money amount, UUID paymentId) {
        this.walletId = walletId;
        this.paymentId = paymentId;
        this.amount = amount.amount();
        this.currency = amount.currency();
        this.status = Status.HELD;
        this.createdAt = Instant.now();
    }

    public UUID id() {
        return id;
    }

    public UUID walletId() {
        return walletId;
    }

    public UUID paymentId() {
        return paymentId;
    }

    public Money amount() {
        return new Money(amount, currency);
    }

    public Status status() {
        return status;
    }

    public Instant createdAt() {
        return createdAt;
    }

    void markCaptured() {
        requireStatus(Status.HELD, Status.CAPTURED);
        status = Status.CAPTURED;
    }

    void markReleased() {
        requireStatus(Status.HELD, Status.RELEASED);
        status = Status.RELEASED;
    }

    void markReversed() {
        requireStatus(Status.CAPTURED, Status.REVERSED);
        status = Status.REVERSED;
    }

    private void requireStatus(Status expected, Status target) {
        if (status != expected) {
            throw new WalletRuleViolationException("Hold " + id + " cannot move from " + status + " to " + target);
        }
    }
}
