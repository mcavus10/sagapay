package com.mcavus.payment_service.adapter.out.messaging;

import com.mcavus.payment_service.application.port.out.SagaOutboxFactoryPort;
import com.mcavus.payment_service.domain.OutboxMessage;
import com.mcavus.payment_service.domain.SagaInstance;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Component
public class SagaOutboxFactoryAdapter implements SagaOutboxFactoryPort {

    public static final String WALLET_COMMANDS_TOPIC = "wallet.commands";
    public static final String LEDGER_COMMANDS_TOPIC = "ledger.commands";
    public static final String PAYMENT_EVENTS_TOPIC = "payment.events";

    private final ObjectMapper objectMapper;

    public SagaOutboxFactoryAdapter(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    public OutboxMessage placeHoldCommand(SagaInstance saga) {
        return create(
                saga.paymentId(),
                "PlaceHoldCommand",
                WALLET_COMMANDS_TOPIC,
                saga.walletId().toString(),
                new PlaceHoldCommand(
                        UUID.randomUUID(),
                        saga.id(),
                        saga.paymentId(),
                        saga.walletId(),
                        saga.amount().amount(),
                        saga.amount().currency().getCurrencyCode(),
                        Instant.now()));
    }

    @Override
    public OutboxMessage captureHoldCommand(SagaInstance saga) {
        return create(
                saga.paymentId(),
                "CaptureHoldCommand",
                WALLET_COMMANDS_TOPIC,
                saga.walletId().toString(),
                new CaptureHoldCommand(
                        UUID.randomUUID(),
                        saga.id(),
                        saga.paymentId(),
                        saga.walletId(),
                        saga.holdId(),
                        Instant.now()));
    }

    @Override
    public OutboxMessage releaseHoldCommand(SagaInstance saga, String reason) {
        return create(
                saga.paymentId(),
                "ReleaseHoldCommand",
                WALLET_COMMANDS_TOPIC,
                saga.walletId().toString(),
                new ReleaseHoldCommand(
                        UUID.randomUUID(),
                        saga.id(),
                        saga.paymentId(),
                        saga.walletId(),
                        saga.holdId(),
                        reason,
                        Instant.now()));
    }

    @Override
    public OutboxMessage reverseWalletCaptureCommand(SagaInstance saga, String reason) {
        return create(
                saga.paymentId(),
                "ReverseWalletCaptureCommand",
                WALLET_COMMANDS_TOPIC,
                saga.walletId().toString(),
                new ReverseWalletCaptureCommand(
                        UUID.randomUUID(),
                        saga.id(),
                        saga.paymentId(),
                        saga.walletId(),
                        saga.holdId(),
                        reason,
                        Instant.now()));
    }

    @Override
    public OutboxMessage recordLedgerTopUpCommand(SagaInstance saga) {
        return create(
                saga.paymentId(),
                "RecordTopUpCommand",
                LEDGER_COMMANDS_TOPIC,
                saga.paymentId().toString(),
                new RecordTopUpCommand(
                        UUID.randomUUID(),
                        saga.id(),
                        saga.paymentId(),
                        saga.walletId(),
                        saga.amount().amount(),
                        saga.amount().currency().getCurrencyCode(),
                        Instant.now()));
    }

    @Override
    public OutboxMessage reverseLedgerTopUpCommand(SagaInstance saga, String reason) {
        return create(
                saga.paymentId(),
                "ReverseTopUpCommand",
                LEDGER_COMMANDS_TOPIC,
                saga.paymentId().toString(),
                new ReverseTopUpCommand(
                        UUID.randomUUID(),
                        saga.id(),
                        saga.paymentId(),
                        saga.ledgerEntryId(),
                        reason,
                        Instant.now()));
    }

    @Override
    public OutboxMessage paymentCompletedEvent(SagaInstance saga) {
        return create(
                saga.paymentId(),
                "PaymentCompletedEvent",
                PAYMENT_EVENTS_TOPIC,
                saga.paymentId().toString(),
                new PaymentCompletedEvent(
                        UUID.randomUUID(),
                        saga.id(),
                        saga.paymentId(),
                        saga.walletId(),
                        saga.amount().amount(),
                        saga.amount().currency().getCurrencyCode(),
                        Instant.now()));
    }

    @Override
    public OutboxMessage paymentFailedEvent(SagaInstance saga) {
        return create(
                saga.paymentId(),
                "PaymentFailedEvent",
                PAYMENT_EVENTS_TOPIC,
                saga.paymentId().toString(),
                new PaymentFailedEvent(
                        UUID.randomUUID(),
                        saga.id(),
                        saga.paymentId(),
                        saga.walletId(),
                        saga.failureReason(),
                        Instant.now()));
    }

    private OutboxMessage create(
            UUID paymentId,
            String eventType,
            String topic,
            String messageKey,
            Object payload) {
        return OutboxMessage.create(
                "Payment",
                paymentId,
                eventType,
                topic,
                messageKey,
                objectMapper.writeValueAsString(payload));
    }

    public record PlaceHoldCommand(
            UUID commandId, UUID sagaId, UUID paymentId, UUID walletId,
            BigDecimal amount, String currency, Instant occurredAt) {
    }

    public record CaptureHoldCommand(
            UUID commandId, UUID sagaId, UUID paymentId, UUID walletId, UUID holdId, Instant occurredAt) {
    }

    public record ReleaseHoldCommand(
            UUID commandId, UUID sagaId, UUID paymentId, UUID walletId, UUID holdId, String reason, Instant occurredAt) {
    }

    public record ReverseWalletCaptureCommand(
            UUID commandId, UUID sagaId, UUID paymentId, UUID walletId, UUID holdId, String reason, Instant occurredAt) {
    }

    public record RecordTopUpCommand(
            UUID commandId, UUID sagaId, UUID paymentId, UUID walletId,
            BigDecimal amount, String currency, Instant occurredAt) {
    }

    public record ReverseTopUpCommand(
            UUID commandId, UUID sagaId, UUID paymentId, UUID entryId, String reason, Instant occurredAt) {
    }

    public record PaymentCompletedEvent(
            UUID eventId, UUID sagaId, UUID paymentId, UUID walletId,
            BigDecimal amount, String currency, Instant occurredAt) {
    }

    public record PaymentFailedEvent(
            UUID eventId, UUID sagaId, UUID paymentId, UUID walletId, String reason, Instant occurredAt) {
    }
}
