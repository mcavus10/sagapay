package com.mcavus.ledger_service.service;

import com.mcavus.ledger_service.model.EntrySide;
import com.mcavus.ledger_service.model.JournalEntry;
import com.mcavus.ledger_service.model.JournalLine;
import com.mcavus.ledger_service.model.LedgerAccount;
import com.mcavus.ledger_service.model.LedgerRuleViolationException;
import com.mcavus.ledger_service.model.Money;
import com.mcavus.ledger_service.repository.JournalEntryRepository;
import jakarta.persistence.EntityNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.Currency;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

@Service
public class LedgerService {

    private final JournalEntryRepository journalEntryRepository;

    public LedgerService(JournalEntryRepository journalEntryRepository) {
        this.journalEntryRepository = journalEntryRepository;
    }

    @Transactional
    public JournalEntry recordWalletTopUp(UUID paymentId, UUID walletId, Money amount) {
        Objects.requireNonNull(paymentId, "paymentId must not be null");
        Objects.requireNonNull(walletId, "walletId must not be null");
        Objects.requireNonNull(amount, "amount must not be null");

        Optional<JournalEntry> existing = journalEntryRepository.findByPaymentIdAndType(
                paymentId, JournalEntry.Type.WALLET_TOP_UP);
        if (existing.isPresent()) {
            verifyMatchingTopUp(existing.get(), walletId, amount);
            return existing.get();
        }
        return journalEntryRepository.save(JournalEntry.walletTopUp(paymentId, walletId, amount));
    }

    @Transactional
    public JournalEntry reverseEntry(UUID entryId) {
        Objects.requireNonNull(entryId, "entryId must not be null");
        JournalEntry original = journalEntryRepository.findWithLinesById(entryId)
                .orElseThrow(() -> new EntityNotFoundException("Journal entry not found: " + entryId));

        Optional<JournalEntry> existingReversal = journalEntryRepository.findByReversedEntryId(entryId);
        if (existingReversal.isPresent()) {
            return existingReversal.get();
        }
        return journalEntryRepository.save(original.createReversal());
    }

    @Transactional
    public JournalEntry reverseByPaymentId(UUID paymentId) {
        Objects.requireNonNull(paymentId, "paymentId must not be null");
        JournalEntry original = journalEntryRepository
                .findByPaymentIdAndType(paymentId, JournalEntry.Type.WALLET_TOP_UP)
                .orElseThrow(() -> new EntityNotFoundException(
                        "Top-up journal entry not found for payment: " + paymentId));
        return reverseEntry(original.id());
    }

    @Transactional(readOnly = true)
    public Money accountBalance(LedgerAccount account, Currency currency) {
        Objects.requireNonNull(account, "account must not be null");
        Objects.requireNonNull(currency, "currency must not be null");

        List<Object[]> rows = account.walletId() == null
                ? journalEntryRepository.sumGlobalAccountByCurrency(account.category(), currency)
                : journalEntryRepository.sumWalletAccountByCurrency(account.category(), account.walletId(), currency);

        Money debits = Money.zero(currency);
        Money credits = Money.zero(currency);
        for (Object[] row : rows) {
            EntrySide side = (EntrySide) row[0];
            Money total = new Money((BigDecimal) row[1], currency);
            if (side == EntrySide.DEBIT) {
                debits = debits.plus(total);
            } else {
                credits = credits.plus(total);
            }
        }
        return account.balance(debits, credits);
    }

    @Transactional(readOnly = true)
    public List<JournalEntry> entriesForPayment(UUID paymentId) {
        Objects.requireNonNull(paymentId, "paymentId must not be null");
        return journalEntryRepository.findAllByPaymentIdOrderByRecordedAtAsc(paymentId);
    }

    private void verifyMatchingTopUp(JournalEntry existing, UUID walletId, Money amount) {
        LedgerAccount expectedWalletAccount = LedgerAccount.customerWallet(walletId);
        boolean matches = existing.lines().stream()
                .anyMatch(line -> line.side() == EntrySide.CREDIT
                        && line.account().equals(expectedWalletAccount)
                        && line.amount().equals(amount));
        if (!matches) {
            throw new LedgerRuleViolationException(
                    "Payment " + existing.paymentId() + " already recorded with different wallet or amount");
        }
    }
}
