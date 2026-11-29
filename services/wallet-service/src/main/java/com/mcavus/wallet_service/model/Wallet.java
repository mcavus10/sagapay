package com.mcavus.wallet_service.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Currency;
import java.util.UUID;

@Entity
@Table(name = "wallet")
public class Wallet {

    @Id
    private UUID id;

    @Column(nullable = false, updatable = false, length = 3)
    private Currency currency;

    @Column(nullable = false, precision = 19, scale = 4)
    private BigDecimal balance;

    @Column(name = "pending_credit", nullable = false, precision = 19, scale = 4)
    private BigDecimal pendingCredit;

    @Version
    private Long version;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected Wallet() {
    }

    public static Wallet open(Currency currency) {
        Wallet wallet = new Wallet();
        wallet.id = UUID.randomUUID();
        wallet.currency = currency;
        wallet.balance = Money.zero(currency).amount();
        wallet.pendingCredit = Money.zero(currency).amount();
        wallet.createdAt = Instant.now();
        return wallet;
    }

    public UUID id() {
        return id;
    }

    public Currency currency() {
        return currency;
    }

    public Money balance() {
        return new Money(balance, currency);
    }

    public Money pendingCredit() {
        return new Money(pendingCredit, currency);
    }

    public Hold placeHold(Money amount) {
        return placeHold(amount, null);
    }

    public Hold placeHold(Money amount, UUID paymentId) {
        requireWalletCurrency(amount);
        if (!amount.isPositive()) {
            throw new WalletRuleViolationException("Hold amount must be positive: " + amount);
        }
        pendingCredit = pendingCredit().plus(amount).amount();
        return new Hold(id, amount, paymentId);
    }

    public void capture(Hold hold) {
        requireOwnHold(hold);
        hold.markCaptured();
        pendingCredit = pendingCredit().minus(hold.amount()).amount();
        balance = balance().plus(hold.amount()).amount();
    }

    public void release(Hold hold) {
        requireOwnHold(hold);
        hold.markReleased();
        pendingCredit = pendingCredit().minus(hold.amount()).amount();
    }

    public void reverseCapture(Hold hold) {
        requireOwnHold(hold);
        if (balance().minus(hold.amount()).isNegative()) {
            throw new WalletRuleViolationException(
                    "Insufficient balance on wallet " + id + " to reverse hold " + hold.id());
        }
        hold.markReversed();
        balance = balance().minus(hold.amount()).amount();
    }

    private void requireWalletCurrency(Money amount) {
        if (!currency.equals(amount.currency())) {
            throw new WalletRuleViolationException(
                    "Wallet " + id + " holds " + currency + ", cannot accept " + amount.currency());
        }
    }

    private void requireOwnHold(Hold hold) {
        if (!id.equals(hold.walletId())) {
            throw new WalletRuleViolationException("Hold " + hold.id() + " does not belong to wallet " + id);
        }
    }
}
