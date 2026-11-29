package com.mcavus.payment_service.adapter.out.psp;

import com.mcavus.payment_service.application.port.out.PspPort;
import com.mcavus.payment_service.domain.Money;
import io.github.resilience4j.retry.Retry;
import io.github.resilience4j.retry.RetryConfig;
import io.github.resilience4j.timelimiter.TimeLimiter;
import io.github.resilience4j.timelimiter.TimeLimiterConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;

@Component
public class PspHttpAdapter implements PspPort {

    private static final Logger log = LoggerFactory.getLogger(PspHttpAdapter.class);

    private final RestClient restClient;
    private final Retry retry;
    private final TimeLimiter timeLimiter;
    private final ExecutorService executor;

    public PspHttpAdapter(RestClient.Builder restClientBuilder, PspProperties properties) {
        this.restClient = restClientBuilder.baseUrl(properties.baseUrl()).build();
        this.retry = Retry.of("psp", RetryConfig.custom()
                .maxAttempts(properties.maxAttempts())
                .waitDuration(properties.retryWait())
                .retryExceptions(PspTransientException.class)
                .build());
        this.timeLimiter = TimeLimiter.of("psp", TimeLimiterConfig.custom()
                .timeoutDuration(properties.timeout())
                .cancelRunningFuture(true)
                .build());
        this.executor = Executors.newVirtualThreadPerTaskExecutor();
    }

    @Override
    public ChargeOutcome charge(UUID paymentId, Money amount, String cardToken, String idempotencyKey) {
        try {
            PspChargeResponse response = executeResilient(() -> restClient.post()
                    .uri("/psp/charges")
                    .contentType(MediaType.APPLICATION_JSON)
                    .header("Idempotency-Key", idempotencyKey)
                    .body(new PspChargeRequest(
                            paymentId,
                            amount.amount(),
                            amount.currency().getCurrencyCode(),
                            cardToken))
                    .retrieve()
                    .body(PspChargeResponse.class));
            if (response == null) {
                return new ChargeOutcome.Failed("Empty response from PSP", true);
            }
            if ("SUCCEEDED".equals(response.status())) {
                return new ChargeOutcome.Succeeded(response.chargeId());
            }
            return new ChargeOutcome.Failed(
                    response.failureReason() != null ? response.failureReason() : "PSP_DECLINED",
                    false);
        } catch (PspDeclinedException e) {
            return new ChargeOutcome.Failed(e.getMessage(), false);
        } catch (PspTransientException e) {
            log.warn("PSP charge failed after retries for payment {}: {}", paymentId, e.getMessage());
            return new ChargeOutcome.Failed(e.getMessage(), true);
        }
    }

    @Override
    public RefundOutcome refund(UUID chargeId, UUID paymentId, Money amount, String idempotencyKey) {
        String refundKey = "refund-" + idempotencyKey;
        try {
            PspRefundResponse response = executeResilient(() -> restClient.post()
                    .uri("/psp/refunds")
                    .contentType(MediaType.APPLICATION_JSON)
                    .header("Idempotency-Key", refundKey)
                    .body(new PspRefundRequest(
                            chargeId,
                            paymentId,
                            amount.amount(),
                            amount.currency().getCurrencyCode()))
                    .retrieve()
                    .body(PspRefundResponse.class));
            if (response == null) {
                return new RefundOutcome.Failed("Empty refund response from PSP");
            }
            if ("REFUNDED".equals(response.status())) {
                return new RefundOutcome.Succeeded(response.refundId());
            }
            return new RefundOutcome.Failed(
                    response.failureReason() != null ? response.failureReason() : "PSP_REFUND_FAILED");
        } catch (PspDeclinedException | PspTransientException e) {
            log.warn("PSP refund failed for payment {}: {}", paymentId, e.getMessage());
            return new RefundOutcome.Failed(e.getMessage());
        }
    }

    @Override
    public Optional<ChargeOutcome> findChargeByIdempotencyKey(String idempotencyKey) {
        try {
            PspChargeResponse response = executeResilient(() -> restClient.get()
                    .uri(uriBuilder -> uriBuilder.path("/psp/charges")
                            .queryParam("idempotencyKey", idempotencyKey)
                            .build())
                    .retrieve()
                    .onStatus(status -> status.value() == 404, (req, res) -> {
                        throw new PspNotFoundException();
                    })
                    .body(PspChargeResponse.class));
            if (response == null) {
                return Optional.empty();
            }
            if ("SUCCEEDED".equals(response.status())) {
                return Optional.of(new ChargeOutcome.Succeeded(response.chargeId()));
            }
            return Optional.of(new ChargeOutcome.Failed(
                    response.failureReason() != null ? response.failureReason() : "PSP_DECLINED",
                    false));
        } catch (PspNotFoundException e) {
            return Optional.empty();
        } catch (PspDeclinedException | PspTransientException e) {
            log.warn("PSP lookup failed for key {}: {}", idempotencyKey, e.getMessage());
            return Optional.empty();
        }
    }

    private <T> T executeResilient(Supplier<T> call) {
        Supplier<T> timedCall = () -> invokeWithTimeout(call);
        Supplier<T> retriedCall = Retry.decorateSupplier(retry, timedCall);
        return retriedCall.get();
    }

    private <T> T invokeWithTimeout(Supplier<T> call) {
        try {
            return timeLimiter.executeFutureSupplier(
                    () -> CompletableFuture.supplyAsync(call, executor));
        } catch (TimeoutException e) {
            throw new PspTransientException("PSP request timed out", e);
        } catch (CompletionException | ExecutionException e) {
            Throwable cause = e.getCause();
            if (cause instanceof PspNotFoundException notFound) {
                throw notFound;
            }
            throw translateClientFailure(cause != null ? cause : e);
        } catch (PspNotFoundException e) {
            throw e;
        } catch (RuntimeException e) {
            throw translateClientFailure(e);
        } catch (Exception e) {
            throw new PspTransientException("PSP invocation failed: " + e.getMessage(), e);
        }
    }

    private RuntimeException translateClientFailure(Throwable error) {
        if (error instanceof RestClientResponseException responseEx) {
            HttpStatusCode status = responseEx.getStatusCode();
            if (status.is5xxServerError()) {
                return new PspTransientException("PSP returned " + status.value(), responseEx);
            }
            return new PspDeclinedException("PSP rejected request with status " + status.value());
        }
        if (error instanceof ResourceAccessException) {
            return new PspTransientException("PSP network error: " + error.getMessage(), error);
        }
        if (error instanceof PspDeclinedException declined) {
            return declined;
        }
        if (error instanceof PspTransientException transientEx) {
            return transientEx;
        }
        return new PspTransientException("PSP error: " + error.getMessage(), error);
    }

    private record PspChargeRequest(UUID paymentId, BigDecimal amount, String currency, String cardToken) {
    }

    private record PspChargeResponse(UUID chargeId, String status, String failureReason) {
    }

    private record PspRefundRequest(UUID chargeId, UUID paymentId, BigDecimal amount, String currency) {
    }

    private record PspRefundResponse(UUID refundId, String status, String failureReason) {
    }

    private static class PspTransientException extends RuntimeException {
        PspTransientException(String message, Throwable cause) {
            super(message, cause);
        }
    }

    private static class PspDeclinedException extends RuntimeException {
        PspDeclinedException(String message) {
            super(message);
        }
    }

    private static class PspNotFoundException extends RuntimeException {
    }
}
