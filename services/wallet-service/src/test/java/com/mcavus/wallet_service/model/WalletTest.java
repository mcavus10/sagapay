package com.mcavus.wallet_service.model;

import org.junit.jupiter.api.Test;

import java.util.Currency;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class WalletTest {

    private static final Currency TRY = Currency.getInstance("TRY");

    @Test
    void placeHoldIncreasesPendingCreditButNotBalance() {
        Wallet wallet = Wallet.open(TRY);

        Hold hold = wallet.placeHold(Money.of("100", "TRY"));

        assertEquals(Hold.Status.HELD, hold.status());
        assertEquals(Money.of("100", "TRY"), wallet.pendingCredit());
        assertEquals(Money.zero(TRY), wallet.balance());
    }

    @Test
    void captureMovesAmountFromPendingToBalance() {
        Wallet wallet = Wallet.open(TRY);
        Hold hold = wallet.placeHold(Money.of("100", "TRY"));

        wallet.capture(hold);

        assertEquals(Hold.Status.CAPTURED, hold.status());
        assertEquals(Money.zero(TRY), wallet.pendingCredit());
        assertEquals(Money.of("100", "TRY"), wallet.balance());
    }

    @Test
    void releaseRemovesPendingWithoutTouchingBalance() {
        Wallet wallet = Wallet.open(TRY);
        Hold hold = wallet.placeHold(Money.of("100", "TRY"));

        wallet.release(hold);

        assertEquals(Hold.Status.RELEASED, hold.status());
        assertEquals(Money.zero(TRY), wallet.pendingCredit());
        assertEquals(Money.zero(TRY), wallet.balance());
    }

    @Test
    void holdCannotBeCapturedTwice() {
        Wallet wallet = Wallet.open(TRY);
        Hold hold = wallet.placeHold(Money.of("100", "TRY"));
        wallet.capture(hold);

        assertThrows(WalletRuleViolationException.class, () -> wallet.capture(hold));
        assertEquals(Money.of("100", "TRY"), wallet.balance());
    }

    @Test
    void finishedHoldCannotChangeState() {
        Wallet wallet = Wallet.open(TRY);
        Hold captured = wallet.placeHold(Money.of("100", "TRY"));
        Hold released = wallet.placeHold(Money.of("50", "TRY"));
        wallet.capture(captured);
        wallet.release(released);

        assertThrows(WalletRuleViolationException.class, () -> wallet.release(captured));
        assertThrows(WalletRuleViolationException.class, () -> wallet.capture(released));
    }

    @Test
    void rejectsHoldInDifferentCurrency() {
        Wallet wallet = Wallet.open(TRY);

        assertThrows(WalletRuleViolationException.class, () -> wallet.placeHold(Money.of("100", "USD")));
    }

    @Test
    void rejectsNonPositiveHold() {
        Wallet wallet = Wallet.open(TRY);

        assertThrows(WalletRuleViolationException.class, () -> wallet.placeHold(Money.zero(TRY)));
        assertThrows(WalletRuleViolationException.class, () -> wallet.placeHold(Money.of("-10", "TRY")));
    }

    @Test
    void rejectsHoldOfAnotherWallet() {
        Wallet owner = Wallet.open(TRY);
        Wallet other = Wallet.open(TRY);
        Hold hold = owner.placeHold(Money.of("100", "TRY"));

        assertThrows(WalletRuleViolationException.class, () -> other.capture(hold));
    }

    @Test
    void reverseCaptureSubtractsBalanceAndMarksHoldReversed() {
        Wallet wallet = Wallet.open(TRY);
        Hold hold = wallet.placeHold(Money.of("100", "TRY"));
        wallet.capture(hold);

        wallet.reverseCapture(hold);

        assertEquals(Hold.Status.REVERSED, hold.status());
        assertEquals(Money.zero(TRY), wallet.balance());
        assertEquals(Money.zero(TRY), wallet.pendingCredit());
    }
}
