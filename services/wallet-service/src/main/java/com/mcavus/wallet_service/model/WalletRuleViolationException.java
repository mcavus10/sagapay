package com.mcavus.wallet_service.model;

public class WalletRuleViolationException extends RuntimeException {

    public WalletRuleViolationException(String message) {
        super(message);
    }
}
