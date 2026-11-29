package com.mcavus.psp_simulator;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/psp")
public class PspController {

    private final PspStore pspStore;

    public PspController(PspStore pspStore) {
        this.pspStore = pspStore;
    }

    @PostMapping("/charges")
    public PspStore.ChargeResult charge(
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @RequestBody PspStore.ChargeRequest request) {
        return pspStore.charge(idempotencyKey, request);
    }

    @PostMapping("/refunds")
    public PspStore.RefundResult refund(
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @RequestBody PspStore.RefundRequest request) {
        return pspStore.refund(idempotencyKey, request);
    }

    @GetMapping("/charges/{chargeId}")
    public ResponseEntity<PspStore.ChargeResult> findCharge(@PathVariable UUID chargeId) {
        return pspStore.findCharge(chargeId)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @GetMapping("/charges")
    public ResponseEntity<PspStore.ChargeResult> findByIdempotencyKey(@RequestParam String idempotencyKey) {
        return pspStore.findChargeByIdempotencyKey(idempotencyKey)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @PostMapping("/admin/chaos")
    public ResponseEntity<Void> configureChaos(@RequestBody ChaosRequest request) {
        pspStore.configureChaos(request.delayMillis(), request.failNextRequests());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/admin/reset")
    public ResponseEntity<Void> reset() {
        pspStore.reset();
        return ResponseEntity.noContent().build();
    }

    public record ChaosRequest(long delayMillis, int failNextRequests) {
    }
}
