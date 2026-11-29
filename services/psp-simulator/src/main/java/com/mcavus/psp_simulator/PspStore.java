package com.mcavus.psp_simulator;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

@Service
public class PspStore {

    public enum ChargeStatus { SUCCEEDED, DECLINED }
    public enum RefundStatus { REFUNDED, FAILED }

    public record ChargeRequest(UUID paymentId, BigDecimal amount, String currency, String cardToken) {
        public ChargeRequest {
            Objects.requireNonNull(paymentId, "paymentId is required");
            Objects.requireNonNull(amount, "amount is required");
            Objects.requireNonNull(currency, "currency is required");
            Objects.requireNonNull(cardToken, "cardToken is required");
        }
    }

    public record ChargeResult(
            UUID chargeId,
            UUID paymentId,
            BigDecimal amount,
            String currency,
            String cardToken,
            ChargeStatus status,
            String failureReason,
            String idempotencyKey,
            Instant processedAt) {
    }

    public record RefundRequest(UUID chargeId, UUID paymentId, BigDecimal amount, String currency) {
        public RefundRequest {
            Objects.requireNonNull(chargeId, "chargeId is required");
            Objects.requireNonNull(paymentId, "paymentId is required");
            Objects.requireNonNull(amount, "amount is required");
            Objects.requireNonNull(currency, "currency is required");
        }
    }

    public record RefundResult(
            UUID refundId,
            UUID chargeId,
            UUID paymentId,
            BigDecimal amount,
            String currency,
            RefundStatus status,
            String failureReason,
            String idempotencyKey,
            Instant processedAt) {
    }

    private final Map<String, ChargeResult> chargesByIdempotencyKey = new ConcurrentHashMap<>();
    private final Map<UUID, ChargeResult> chargesById = new ConcurrentHashMap<>();
    private final Map<String, RefundResult> refundsByIdempotencyKey = new ConcurrentHashMap<>();
    private final Map<String, AtomicInteger> attemptCounters = new ConcurrentHashMap<>();
    private final AtomicLong artificialDelayMillis = new AtomicLong(0);
    private final AtomicInteger failNextRequests = new AtomicInteger(0);

    public ChargeResult charge(String idempotencyKey, ChargeRequest request) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Idempotency-Key header is required");
        }

        ChargeResult existing = chargesByIdempotencyKey.get(idempotencyKey);
        if (existing != null) {
            if (!existing.paymentId().equals(request.paymentId())
                    || existing.amount().compareTo(request.amount()) != 0
                    || !existing.currency().equals(request.currency())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Idempotency-Key reused with different payload");
            }
            maybeDelay(request.cardToken());
            return existing;
        }

        maybeTransientFailure(idempotencyKey, request.cardToken());

        if ("tok_timeout_after_debit".equals(request.cardToken())) {
            ChargeResult result = persistCharge(idempotencyKey, request, ChargeStatus.SUCCEEDED, null);
            sleepMillis(resolveDelay(4000L));
            return result;
        }

        maybeDelay(request.cardToken());

        if ("tok_decline".equals(request.cardToken())) {
            return persistCharge(idempotencyKey, request, ChargeStatus.DECLINED, "CARD_DECLINED");
        }

        return persistCharge(idempotencyKey, request, ChargeStatus.SUCCEEDED, null);
    }

    public RefundResult refund(String idempotencyKey, RefundRequest request) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Idempotency-Key header is required");
        }

        RefundResult existing = refundsByIdempotencyKey.get(idempotencyKey);
        if (existing != null) {
            if (!existing.chargeId().equals(request.chargeId())
                    || existing.amount().compareTo(request.amount()) != 0) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Idempotency-Key reused with different refund payload");
            }
            return existing;
        }

        ChargeResult charge = chargesById.get(request.chargeId());
        if (charge == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Charge not found: " + request.chargeId());
        }
        if (charge.status() != ChargeStatus.SUCCEEDED) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT, "Cannot refund non-succeeded charge");
        }

        if ("tok_refund_flaky".equals(charge.cardToken())) {
            int attempt = attemptCounters.computeIfAbsent("refund:" + idempotencyKey, k -> new AtomicInteger()).incrementAndGet();
            if (attempt <= 1) {
                throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Simulated transient refund outage");
            }
        }

        if ("tok_refund_fail".equals(charge.cardToken())) {
            RefundResult failed = new RefundResult(
                    UUID.randomUUID(),
                    request.chargeId(),
                    request.paymentId(),
                    request.amount(),
                    request.currency(),
                    RefundStatus.FAILED,
                    "REFUND_REJECTED_BY_ISSUER",
                    idempotencyKey,
                    Instant.now());
            refundsByIdempotencyKey.putIfAbsent(idempotencyKey, failed);
            return refundsByIdempotencyKey.get(idempotencyKey);
        }

        RefundResult refunded = new RefundResult(
                UUID.randomUUID(),
                request.chargeId(),
                request.paymentId(),
                request.amount(),
                request.currency(),
                RefundStatus.REFUNDED,
                null,
                idempotencyKey,
                Instant.now());
        RefundResult raced = refundsByIdempotencyKey.putIfAbsent(idempotencyKey, refunded);
        return raced != null ? raced : refunded;
    }

    public Optional<ChargeResult> findCharge(UUID chargeId) {
        return Optional.ofNullable(chargesById.get(chargeId));
    }

    public Optional<ChargeResult> findChargeByIdempotencyKey(String idempotencyKey) {
        return Optional.ofNullable(chargesByIdempotencyKey.get(idempotencyKey));
    }

    public void configureChaos(long delayMillis, int failCount) {
        artificialDelayMillis.set(Math.max(0L, delayMillis));
        failNextRequests.set(Math.max(0, failCount));
    }

    public void reset() {
        chargesByIdempotencyKey.clear();
        chargesById.clear();
        refundsByIdempotencyKey.clear();
        attemptCounters.clear();
        artificialDelayMillis.set(0);
        failNextRequests.set(0);
    }

    private ChargeResult persistCharge(
            String idempotencyKey,
            ChargeRequest request,
            ChargeStatus status,
            String failureReason) {
        ChargeResult result = new ChargeResult(
                UUID.randomUUID(),
                request.paymentId(),
                request.amount(),
                request.currency(),
                request.cardToken(),
                status,
                failureReason,
                idempotencyKey,
                Instant.now());
        ChargeResult existing = chargesByIdempotencyKey.putIfAbsent(idempotencyKey, result);
        ChargeResult winner = existing != null ? existing : result;
        chargesById.putIfAbsent(winner.chargeId(), winner);
        return winner;
    }

    private void maybeTransientFailure(String idempotencyKey, String cardToken) {
        int remaining = failNextRequests.getAndUpdate(v -> v > 0 ? v - 1 : 0);
        if (remaining > 0) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Simulated PSP outage");
        }
        if ("tok_flaky".equals(cardToken)) {
            int attempt = attemptCounters.computeIfAbsent("charge:" + idempotencyKey, k -> new AtomicInteger()).incrementAndGet();
            if (attempt <= 2) {
                throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Simulated transient PSP error");
            }
        }
    }

    private void maybeDelay(String cardToken) {
        long delay = "tok_slow".equals(cardToken) ? resolveDelay(4000L) : artificialDelayMillis.get();
        if (delay > 0) {
            sleepMillis(delay);
        }
    }

    private long resolveDelay(long defaultTokenDelay) {
        long configured = artificialDelayMillis.get();
        return configured > 0 ? configured : defaultTokenDelay;
    }

    private void sleepMillis(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Interrupted during delay");
        }
    }
}
