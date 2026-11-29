package com.mcavus.psp_simulator;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class PspStoreTest {

    private PspStore pspStore;

    @BeforeEach
    void setUp() {
        pspStore = new PspStore();
    }

    @Test
    void chargeIsIdempotentForSameKeyAndPayload() {
        UUID paymentId = UUID.randomUUID();
        PspStore.ChargeRequest request = new PspStore.ChargeRequest(
                paymentId, new BigDecimal("100.00"), "TRY", "tok_visa");

        PspStore.ChargeResult first = pspStore.charge("key-1", request);
        PspStore.ChargeResult second = pspStore.charge("key-1", request);

        assertEquals(first.chargeId(), second.chargeId());
        assertEquals(PspStore.ChargeStatus.SUCCEEDED, second.status());
    }

    @Test
    void flakyTokenFailsTwiceThenSucceeds() {
        UUID paymentId = UUID.randomUUID();
        PspStore.ChargeRequest request = new PspStore.ChargeRequest(
                paymentId, new BigDecimal("50.00"), "TRY", "tok_flaky");

        assertThrows(ResponseStatusException.class, () -> pspStore.charge("key-flaky", request));
        assertThrows(ResponseStatusException.class, () -> pspStore.charge("key-flaky", request));
        PspStore.ChargeResult third = pspStore.charge("key-flaky", request);

        assertEquals(PspStore.ChargeStatus.SUCCEEDED, third.status());
    }

    @Test
    void declineTokenReturnsDeclinedResult() {
        PspStore.ChargeResult result = pspStore.charge(
                "key-decline",
                new PspStore.ChargeRequest(UUID.randomUUID(), new BigDecimal("75.00"), "TRY", "tok_decline"));

        assertEquals(PspStore.ChargeStatus.DECLINED, result.status());
        assertEquals("CARD_DECLINED", result.failureReason());
    }
}
