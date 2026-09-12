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

    public enum Status { HELD, CAPTURED, RELEASED }

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "wallet_id", nullable = false, updatable = false)
    private UUID walletId;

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
        this.walletId = walletId;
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
        requireHeld(Status.CAPTURED);
        status = Status.CAPTURED;
    }

    void markReleased() {
        requireHeld(Status.RELEASED);
        status = Status.RELEASED;
    }

    private void requireHeld(Status target) {
        if (status != Status.HELD) {
            throw new WalletRuleViolationException("Hold " + id + " cannot move from " + status + " to " + target);
        }
    }
}
