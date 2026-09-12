package com.mcavus.wallet_service.model;

import org.junit.jupiter.api.Test;

import java.util.Currency;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MoneyTest {

    @Test
    void amountsWithDifferentScaleAreEqual() {
        Money fromApi = Money.of("10.0", "TRY");
        Money fromDatabase = Money.of("10.0000", "TRY");

        assertEquals(fromApi, fromDatabase);
        assertEquals(fromApi.hashCode(), fromDatabase.hashCode());
    }

    @Test
    void rejectsMoreFractionDigitsThanCurrencyAllows() {
        assertThrows(IllegalArgumentException.class, () -> Money.of("10.005", "TRY"));
        assertThrows(IllegalArgumentException.class, () -> Money.of("100.5", "JPY"));
    }

    @Test
    void plusAndMinusKeepCurrency() {
        Money balance = Money.of("100.00", "TRY");

        assertEquals(Money.of("125.50", "TRY"), balance.plus(Money.of("25.50", "TRY")));
        assertEquals(Money.of("74.50", "TRY"), balance.minus(Money.of("25.50", "TRY")));
    }

    @Test
    void rejectsArithmeticAcrossCurrencies() {
        Money lira = Money.of("100", "TRY");
        Money dollar = Money.of("100", "USD");

        assertThrows(IllegalArgumentException.class, () -> lira.plus(dollar));
        assertThrows(IllegalArgumentException.class, () -> lira.minus(dollar));
    }

    @Test
    void signChecks() {
        Money zero = Money.zero(Currency.getInstance("TRY"));

        assertFalse(zero.isPositive());
        assertFalse(zero.isNegative());
        assertTrue(zero.minus(Money.of("0.01", "TRY")).isNegative());
    }
}
