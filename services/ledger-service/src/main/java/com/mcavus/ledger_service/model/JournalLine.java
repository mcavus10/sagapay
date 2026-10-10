package com.mcavus.ledger_service.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.Immutable;

import java.math.BigDecimal;
import java.util.Currency;
import java.util.UUID;

@Entity
@Immutable
@Table(name = "journal_line")
public class JournalLine {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Enumerated(EnumType.STRING)
    @Column(name = "account_category", nullable = false, updatable = false, length = 32)
    private LedgerAccount.Category accountCategory;

    @Column(name = "wallet_id", updatable = false)
    private UUID walletId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false, length = 6)
    private EntrySide side;

    @Column(nullable = false, updatable = false, precision = 19, scale = 4)
    private BigDecimal amount;

    @Column(nullable = false, updatable = false, length = 3)
    private Currency currency;

    protected JournalLine() {
    }

    private JournalLine(LedgerAccount account, EntrySide side, Money amount) {
        if (!amount.isPositive()) {
            throw new LedgerRuleViolationException("Journal line amount must be positive: " + amount);
        }
        this.accountCategory = account.category();
        this.walletId = account.walletId();
        this.side = side;
        this.amount = amount.amount();
        this.currency = amount.currency();
    }

    static JournalLine debit(LedgerAccount account, Money amount) {
        return new JournalLine(account, EntrySide.DEBIT, amount);
    }

    static JournalLine credit(LedgerAccount account, Money amount) {
        return new JournalLine(account, EntrySide.CREDIT, amount);
    }

    JournalLine opposite() {
        return new JournalLine(account(), side.opposite(), amount());
    }

    public LedgerAccount account() {
        return new LedgerAccount(accountCategory, walletId);
    }

    public EntrySide side() {
        return side;
    }

    public Money amount() {
        return new Money(amount, currency);
    }
}
