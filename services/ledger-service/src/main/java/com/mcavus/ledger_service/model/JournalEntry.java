package com.mcavus.ledger_service.model;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import org.hibernate.annotations.Immutable;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Currency;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

@Entity
@Immutable
@Table(name = "journal_entry")
public class JournalEntry {

    public enum Type { WALLET_TOP_UP, REVERSAL }

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false, length = 32)
    private Type type;

    @Column(name = "payment_id", nullable = false, updatable = false)
    private UUID paymentId;

    @Column(name = "reversed_entry_id", updatable = false)
    private UUID reversedEntryId;

    @Column(name = "recorded_at", nullable = false, updatable = false)
    private Instant recordedAt;

    @OneToMany(cascade = CascadeType.PERSIST)
    @JoinColumn(name = "entry_id", nullable = false, updatable = false)
    private List<JournalLine> lines = new ArrayList<>();

    protected JournalEntry() {
    }

    JournalEntry(Type type, UUID paymentId, UUID reversedEntryId, List<JournalLine> lines) {
        Objects.requireNonNull(paymentId, "paymentId must not be null");
        requireBalanced(lines);
        this.type = type;
        this.paymentId = paymentId;
        this.reversedEntryId = reversedEntryId;
        this.recordedAt = Instant.now();
        this.lines = new ArrayList<>(lines);
    }

    public static JournalEntry walletTopUp(UUID paymentId, UUID walletId, Money amount) {
        return new JournalEntry(Type.WALLET_TOP_UP, paymentId, null, List.of(
                JournalLine.debit(LedgerAccount.pspReceivable(), amount),
                JournalLine.credit(LedgerAccount.customerWallet(walletId), amount)));
    }

    // Yanlış kaydı UPDATE veya DELETE ile düzeltmek geçmişi siler: dünkü rapor bugün farklı bir sonuç verir,
    // "o gün ne biliyorduk" sorusunun cevabı kaybolur. Düzeltme, tarafları ters çevrilmiş yeni bir kayıttır.
    // Saga'daki compensation ile aynı fikir: geri alma yok, ters yönde yeni bir iş var.
    public JournalEntry createReversal() {
        if (type == Type.REVERSAL) {
            throw new LedgerRuleViolationException("Reversal entry " + id + " cannot be reversed again");
        }
        return new JournalEntry(Type.REVERSAL, paymentId, id, lines.stream().map(JournalLine::opposite).toList());
    }

    public UUID id() {
        return id;
    }

    public Type type() {
        return type;
    }

    public UUID paymentId() {
        return paymentId;
    }

    public UUID reversedEntryId() {
        return reversedEntryId;
    }

    public Instant recordedAt() {
        return recordedAt;
    }

    public List<JournalLine> lines() {
        return List.copyOf(lines);
    }

    private static void requireBalanced(List<JournalLine> lines) {
        if (lines.size() < 2) {
            throw new LedgerRuleViolationException("Journal entry needs at least two lines, got " + lines.size());
        }
        Currency currency = lines.getFirst().amount().currency();
        Money debits = Money.zero(currency);
        Money credits = Money.zero(currency);
        for (JournalLine line : lines) {
            if (!line.amount().currency().equals(currency)) {
                throw new LedgerRuleViolationException(
                        "Journal entry mixes currencies: " + currency + " and " + line.amount().currency());
            }
            if (line.side() == EntrySide.DEBIT) {
                debits = debits.plus(line.amount());
            } else {
                credits = credits.plus(line.amount());
            }
        }
        if (!debits.equals(credits)) {
            throw new LedgerRuleViolationException("Journal entry is unbalanced: debits " + debits + ", credits " + credits);
        }
    }
}
