package com.mcavus.ledger_service.model;

import org.junit.jupiter.api.Test;

import java.util.Currency;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class JournalEntryTest {

    private static final Currency TRY = Currency.getInstance("TRY");
    private static final UUID PAYMENT_ID = UUID.randomUUID();
    private static final UUID WALLET_ID = UUID.randomUUID();

    @Test
    void walletTopUpIncreasesPspReceivableAndCustomerWallet() {
        JournalEntry topUp = JournalEntry.walletTopUp(PAYMENT_ID, WALLET_ID, Money.of("100", "TRY"));

        assertEquals(JournalEntry.Type.WALLET_TOP_UP, topUp.type());
        assertEquals(Money.of("100", "TRY"), balanceOf(LedgerAccount.pspReceivable(), List.of(topUp)));
        assertEquals(Money.of("100", "TRY"), balanceOf(LedgerAccount.customerWallet(WALLET_ID), List.of(topUp)));
    }

    @Test
    void reversalBringsBothAccountsBackToZeroWithoutChangingOriginal() {
        JournalEntry topUp = JournalEntry.walletTopUp(PAYMENT_ID, WALLET_ID, Money.of("100", "TRY"));

        JournalEntry reversal = topUp.createReversal();

        assertEquals(JournalEntry.Type.REVERSAL, reversal.type());
        assertEquals(PAYMENT_ID, reversal.paymentId());
        assertEquals(EntrySide.DEBIT, topUp.lines().get(0).side());
        assertEquals(EntrySide.CREDIT, reversal.lines().get(0).side());
        List<JournalEntry> journal = List.of(topUp, reversal);
        assertEquals(Money.zero(TRY), balanceOf(LedgerAccount.pspReceivable(), journal));
        assertEquals(Money.zero(TRY), balanceOf(LedgerAccount.customerWallet(WALLET_ID), journal));
    }

    @Test
    void reversalCannotBeReversedAgain() {
        JournalEntry reversal = JournalEntry.walletTopUp(PAYMENT_ID, WALLET_ID, Money.of("100", "TRY")).createReversal();

        assertThrows(LedgerRuleViolationException.class, reversal::createReversal);
    }

    @Test
    void rejectsUnbalancedEntry() {
        List<JournalLine> lines = List.of(
                JournalLine.debit(LedgerAccount.pspReceivable(), Money.of("100", "TRY")),
                JournalLine.credit(LedgerAccount.customerWallet(WALLET_ID), Money.of("90", "TRY")));

        assertThrows(LedgerRuleViolationException.class,
                () -> new JournalEntry(JournalEntry.Type.WALLET_TOP_UP, PAYMENT_ID, null, lines));
    }

    @Test
    void rejectsEntryMixingCurrencies() {
        List<JournalLine> lines = List.of(
                JournalLine.debit(LedgerAccount.pspReceivable(), Money.of("100", "TRY")),
                JournalLine.credit(LedgerAccount.customerWallet(WALLET_ID), Money.of("100", "USD")));

        assertThrows(LedgerRuleViolationException.class,
                () -> new JournalEntry(JournalEntry.Type.WALLET_TOP_UP, PAYMENT_ID, null, lines));
    }

    @Test
    void rejectsSingleLineEntry() {
        List<JournalLine> lines = List.of(JournalLine.debit(LedgerAccount.pspReceivable(), Money.of("100", "TRY")));

        assertThrows(LedgerRuleViolationException.class,
                () -> new JournalEntry(JournalEntry.Type.WALLET_TOP_UP, PAYMENT_ID, null, lines));
    }

    @Test
    void rejectsNonPositiveTopUp() {
        assertThrows(LedgerRuleViolationException.class,
                () -> JournalEntry.walletTopUp(PAYMENT_ID, WALLET_ID, Money.zero(TRY)));
        assertThrows(LedgerRuleViolationException.class,
                () -> JournalEntry.walletTopUp(PAYMENT_ID, WALLET_ID, Money.of("-10", "TRY")));
    }

    @Test
    void customerWalletAccountRequiresWalletId() {
        assertThrows(IllegalArgumentException.class, () -> LedgerAccount.customerWallet(null));
    }

    private static Money balanceOf(LedgerAccount account, List<JournalEntry> journal) {
        Money debits = Money.zero(TRY);
        Money credits = Money.zero(TRY);
        for (JournalEntry entry : journal) {
            for (JournalLine line : entry.lines()) {
                if (!line.account().equals(account)) {
                    continue;
                }
                if (line.side() == EntrySide.DEBIT) {
                    debits = debits.plus(line.amount());
                } else {
                    credits = credits.plus(line.amount());
                }
            }
        }
        return account.balance(debits, credits);
    }
}
