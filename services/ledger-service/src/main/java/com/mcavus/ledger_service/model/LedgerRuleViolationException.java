package com.mcavus.ledger_service.model;

public class LedgerRuleViolationException extends RuntimeException {

    public LedgerRuleViolationException(String message) {
        super(message);
    }
}
