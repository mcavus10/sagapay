package com.mcavus.ledger_service.model;

import java.util.Objects;
import java.util.UUID;

public record LedgerAccount(Category category, UUID walletId) {

    public enum Category {
        PSP_RECEIVABLE(EntrySide.DEBIT),
        CUSTOMER_WALLET(EntrySide.CREDIT);

        private final EntrySide increasesOn;

        Category(EntrySide increasesOn) {
            this.increasesOn = increasesOn;
        }

        public EntrySide increasesOn() {
            return increasesOn;
        }
    }

    public LedgerAccount {
        Objects.requireNonNull(category, "category must not be null");
        boolean needsWallet = category == Category.CUSTOMER_WALLET;
        if (needsWallet != (walletId != null)) {
            throw new IllegalArgumentException(
                    category + " account " + (needsWallet ? "requires" : "must not have") + " a walletId");
        }
    }

    public static LedgerAccount pspReceivable() {
        return new LedgerAccount(Category.PSP_RECEIVABLE, null);
    }

    public static LedgerAccount customerWallet(UUID walletId) {
        return new LedgerAccount(Category.CUSTOMER_WALLET, walletId);
    }

    public Money balance(Money debitTotal, Money creditTotal) {
        return category.increasesOn() == EntrySide.DEBIT
                ? debitTotal.minus(creditTotal)
                : creditTotal.minus(debitTotal);
    }
}
