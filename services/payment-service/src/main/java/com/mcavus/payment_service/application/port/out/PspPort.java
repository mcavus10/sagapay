package com.mcavus.payment_service.application.port.out;

import com.mcavus.payment_service.domain.Money;

import java.util.Optional;
import java.util.UUID;

public interface PspPort {

    ChargeOutcome charge(UUID paymentId, Money amount, String cardToken, String idempotencyKey);

    RefundOutcome refund(UUID chargeId, UUID paymentId, Money amount, String idempotencyKey);

    Optional<ChargeOutcome> findChargeByIdempotencyKey(String idempotencyKey);

    sealed interface ChargeOutcome permits ChargeOutcome.Succeeded, ChargeOutcome.Failed {
        record Succeeded(UUID chargeId) implements ChargeOutcome {
        }

        record Failed(String reason, boolean indeterminate) implements ChargeOutcome {
        }
    }

    sealed interface RefundOutcome permits RefundOutcome.Succeeded, RefundOutcome.Failed {
        record Succeeded(UUID refundId) implements RefundOutcome {
        }

        record Failed(String reason) implements RefundOutcome {
        }
    }
}
