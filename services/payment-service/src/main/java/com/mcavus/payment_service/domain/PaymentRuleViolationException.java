package com.mcavus.payment_service.domain;

public class PaymentRuleViolationException extends RuntimeException {

    public PaymentRuleViolationException(String message) {
        super(message);
    }
}
