package com.mcavus.ledger_service.service;

import com.mcavus.ledger_service.model.EntrySide;
import com.mcavus.ledger_service.model.JournalEntry;
import com.mcavus.ledger_service.model.LedgerAccount;
import com.mcavus.ledger_service.model.LedgerRuleViolationException;
import com.mcavus.ledger_service.model.Money;
import com.mcavus.ledger_service.repository.JournalEntryRepository;
import jakarta.persistence.EntityNotFoundException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.Currency;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class LedgerServiceTest {

    private static final Currency TRY = Currency.getInstance("TRY");
    private static final UUID PAYMENT_ID = UUID.randomUUID();
    private static final UUID WALLET_ID = UUID.randomUUID();

    @Mock
    private JournalEntryRepository journalEntryRepository;

    @InjectMocks
    private LedgerService ledgerService;

    @Test
    void recordWalletTopUpIsIdempotentWhenWalletAndAmountMatch() {
        Money amount = Money.of("100", "TRY");
        JournalEntry existing = JournalEntry.walletTopUp(PAYMENT_ID, WALLET_ID, amount);
        when(journalEntryRepository.findByPaymentIdAndType(PAYMENT_ID, JournalEntry.Type.WALLET_TOP_UP))
                .thenReturn(Optional.of(existing));

        JournalEntry result = ledgerService.recordWalletTopUp(PAYMENT_ID, WALLET_ID, amount);

        assertSame(existing, result);
        verify(journalEntryRepository, never()).save(any());
    }

    @Test
    void recordWalletTopUpRejectsConflictingReplay() {
        JournalEntry existing = JournalEntry.walletTopUp(PAYMENT_ID, WALLET_ID, Money.of("100", "TRY"));
        when(journalEntryRepository.findByPaymentIdAndType(PAYMENT_ID, JournalEntry.Type.WALLET_TOP_UP))
                .thenReturn(Optional.of(existing));

        assertThrows(LedgerRuleViolationException.class,
                () -> ledgerService.recordWalletTopUp(PAYMENT_ID, WALLET_ID, Money.of("200", "TRY")));
    }

    @Test
    void reverseEntryIsIdempotentWhenReversalAlreadyExists() {
        UUID entryId = UUID.randomUUID();
        JournalEntry original = JournalEntry.walletTopUp(PAYMENT_ID, WALLET_ID, Money.of("100", "TRY"));
        JournalEntry reversal = original.createReversal();
        when(journalEntryRepository.findWithLinesById(entryId)).thenReturn(Optional.of(original));
        when(journalEntryRepository.findByReversedEntryId(entryId)).thenReturn(Optional.of(reversal));

        JournalEntry result = ledgerService.reverseEntry(entryId);

        assertSame(reversal, result);
        verify(journalEntryRepository, never()).save(any());
    }

    @Test
    void reverseByPaymentIdThrowsWhenOriginalEntryMissing() {
        when(journalEntryRepository.findByPaymentIdAndType(PAYMENT_ID, JournalEntry.Type.WALLET_TOP_UP))
                .thenReturn(Optional.empty());

        assertThrows(EntityNotFoundException.class, () -> ledgerService.reverseByPaymentId(PAYMENT_ID));
    }

    @Test
    void accountBalanceComputesNetUsingAccountNormalSide() {
        when(journalEntryRepository.sumWalletAccountByCurrency(
                LedgerAccount.Category.CUSTOMER_WALLET, WALLET_ID, TRY))
                .thenReturn(List.of(
                        new Object[]{EntrySide.CREDIT, new BigDecimal("250.00")},
                        new Object[]{EntrySide.DEBIT, new BigDecimal("50.00")}));

        Money balance = ledgerService.accountBalance(LedgerAccount.customerWallet(WALLET_ID), TRY);

        assertEquals(Money.of("200", "TRY"), balance);
    }
}
