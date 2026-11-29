package com.mcavus.payment_service.adapter.out.psp;

import com.mcavus.payment_service.application.port.out.PspPort;
import com.mcavus.payment_service.domain.Money;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PspHttpAdapterTest {

    private HttpServer server;
    private PspHttpAdapter adapter;

    @BeforeEach
    void setUp() throws IOException {
        server = HttpServer.create(new InetSocketAddress(0), 0);
        server.start();
        String baseUrl = "http://localhost:" + server.getAddress().getPort();
        PspProperties properties = new PspProperties(baseUrl, Duration.ofMillis(400), 3, Duration.ofMillis(20));
        adapter = new PspHttpAdapter(RestClient.builder(), properties);
    }

    @AfterEach
    void tearDown() {
        server.stop(0);
    }

    @Test
    void retriesTransient503WithSameIdempotencyKeyAndSucceeds() {
        UUID chargeId = UUID.randomUUID();
        AtomicInteger attempts = new AtomicInteger();
        AtomicReference<String> seenKey = new AtomicReference<>();

        server.createContext("/psp/charges", exchange -> {
            seenKey.set(exchange.getRequestHeaders().getFirst("Idempotency-Key"));
            int attempt = attempts.incrementAndGet();
            if (attempt <= 2) {
                exchange.sendResponseHeaders(503, -1);
                exchange.close();
                return;
            }
            byte[] body = ("{\"chargeId\":\"" + chargeId + "\",\"status\":\"SUCCEEDED\",\"failureReason\":null}")
                    .getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(body);
            }
        });

        PspPort.ChargeOutcome outcome = adapter.charge(
                UUID.randomUUID(), Money.of("100", "TRY"), "tok_flaky", "idem-key-123");

        PspPort.ChargeOutcome.Succeeded succeeded = assertInstanceOf(PspPort.ChargeOutcome.Succeeded.class, outcome);
        assertEquals(chargeId, succeeded.chargeId());
        assertEquals(3, attempts.get());
        assertEquals("idem-key-123", seenKey.get());
    }

    @Test
    void timesOutSlowPspAndMarksFailureIndeterminate() {
        server.createContext("/psp/charges", exchange -> {
            try {
                Thread.sleep(700);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            exchange.sendResponseHeaders(200, -1);
            exchange.close();
        });

        PspPort.ChargeOutcome outcome = adapter.charge(
                UUID.randomUUID(), Money.of("100", "TRY"), "tok_slow", "idem-timeout");

        PspPort.ChargeOutcome.Failed failed = assertInstanceOf(PspPort.ChargeOutcome.Failed.class, outcome);
        assertTrue(failed.indeterminate());
    }
}
