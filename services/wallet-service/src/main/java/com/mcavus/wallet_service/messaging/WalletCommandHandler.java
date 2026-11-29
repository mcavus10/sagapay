package com.mcavus.wallet_service.messaging;

import com.mcavus.wallet_service.model.Hold;
import com.mcavus.wallet_service.model.InboxEvent;
import com.mcavus.wallet_service.model.Money;
import com.mcavus.wallet_service.model.OutboxEvent;
import com.mcavus.wallet_service.model.WalletRuleViolationException;
import com.mcavus.wallet_service.repository.InboxEventRepository;
import com.mcavus.wallet_service.repository.OutboxEventRepository;
import com.mcavus.wallet_service.service.WalletService;
import jakarta.persistence.EntityNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Currency;
import java.util.UUID;

@Service
public class WalletCommandHandler {

    public static final String WALLET_EVENTS_TOPIC = "wallet.events";

    private final WalletService walletService;
    private final InboxEventRepository inboxEventRepository;
    private final OutboxEventRepository outboxEventRepository;
    private final ObjectMapper objectMapper;

    public WalletCommandHandler(
            WalletService walletService,
            InboxEventRepository inboxEventRepository,
            OutboxEventRepository outboxEventRepository,
            ObjectMapper objectMapper) {
        this.walletService = walletService;
        this.inboxEventRepository = inboxEventRepository;
        this.outboxEventRepository = outboxEventRepository;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public void handle(String eventType, String payload) {
        switch (eventType) {
            case "PlaceHoldCommand" -> handlePlaceHold(objectMapper.readValue(payload, PlaceHoldCommand.class));
            case "CaptureHoldCommand" -> handleCaptureHold(objectMapper.readValue(payload, CaptureHoldCommand.class));
            case "ReleaseHoldCommand" -> handleReleaseHold(objectMapper.readValue(payload, ReleaseHoldCommand.class));
            case "ReverseWalletCaptureCommand" ->
                    handleReverseCapture(objectMapper.readValue(payload, ReverseWalletCaptureCommand.class));
            default -> throw new IllegalArgumentException("Unsupported wallet command type: " + eventType);
        }
    }

    private void handlePlaceHold(PlaceHoldCommand cmd) {
        if (inboxEventRepository.existsById(cmd.commandId())) {
            return;
        }
        inboxEventRepository.save(new InboxEvent(cmd.commandId(), "PlaceHoldCommand"));
        try {
            Money money = new Money(cmd.amount(), Currency.getInstance(cmd.currency()));
            Hold hold = walletService.placeHold(cmd.walletId(), money, cmd.paymentId());
            enqueue(cmd.paymentId(), "WalletHoldPlacedEvent", new WalletHoldPlacedEvent(
                    UUID.randomUUID(),
                    cmd.sagaId(),
                    cmd.paymentId(),
                    hold.walletId(),
                    hold.id(),
                    hold.amount().amount(),
                    hold.amount().currency().getCurrencyCode(),
                    Instant.now()));
        } catch (WalletRuleViolationException | EntityNotFoundException | IllegalArgumentException e) {
            enqueue(cmd.paymentId(), "WalletHoldRejectedEvent", new WalletHoldRejectedEvent(
                    UUID.randomUUID(),
                    cmd.sagaId(),
                    cmd.paymentId(),
                    cmd.walletId(),
                    e.getMessage(),
                    Instant.now()));
        }
    }

    private void handleCaptureHold(CaptureHoldCommand cmd) {
        if (inboxEventRepository.existsById(cmd.commandId())) {
            return;
        }
        inboxEventRepository.save(new InboxEvent(cmd.commandId(), "CaptureHoldCommand"));
        try {
            Hold hold = walletService.capture(cmd.walletId(), cmd.holdId());
            enqueue(cmd.paymentId(), "WalletHoldCapturedEvent", new WalletHoldCapturedEvent(
                    UUID.randomUUID(),
                    cmd.sagaId(),
                    cmd.paymentId(),
                    hold.walletId(),
                    hold.id(),
                    Instant.now()));
        } catch (WalletRuleViolationException | EntityNotFoundException e) {
            enqueue(cmd.paymentId(), "WalletCaptureRejectedEvent", new WalletCaptureRejectedEvent(
                    UUID.randomUUID(),
                    cmd.sagaId(),
                    cmd.paymentId(),
                    cmd.walletId(),
                    cmd.holdId(),
                    e.getMessage(),
                    Instant.now()));
        }
    }

    private void handleReleaseHold(ReleaseHoldCommand cmd) {
        if (inboxEventRepository.existsById(cmd.commandId())) {
            return;
        }
        inboxEventRepository.save(new InboxEvent(cmd.commandId(), "ReleaseHoldCommand"));
        try {
            Hold hold = walletService.release(cmd.walletId(), cmd.holdId());
            enqueue(cmd.paymentId(), "WalletHoldReleasedEvent", new WalletHoldReleasedEvent(
                    UUID.randomUUID(),
                    cmd.sagaId(),
                    cmd.paymentId(),
                    hold.walletId(),
                    hold.id(),
                    Instant.now()));
        } catch (WalletRuleViolationException | EntityNotFoundException e) {
            enqueue(cmd.paymentId(), "WalletReleaseRejectedEvent", new WalletReleaseRejectedEvent(
                    UUID.randomUUID(),
                    cmd.sagaId(),
                    cmd.paymentId(),
                    cmd.walletId(),
                    cmd.holdId(),
                    e.getMessage(),
                    Instant.now()));
        }
    }

    private void handleReverseCapture(ReverseWalletCaptureCommand cmd) {
        if (inboxEventRepository.existsById(cmd.commandId())) {
            return;
        }
        inboxEventRepository.save(new InboxEvent(cmd.commandId(), "ReverseWalletCaptureCommand"));
        try {
            Hold hold = walletService.reverseCapture(cmd.walletId(), cmd.holdId());
            enqueue(cmd.paymentId(), "WalletCaptureReversedEvent", new WalletCaptureReversedEvent(
                    UUID.randomUUID(),
                    cmd.sagaId(),
                    cmd.paymentId(),
                    hold.walletId(),
                    hold.id(),
                    Instant.now()));
        } catch (WalletRuleViolationException | EntityNotFoundException e) {
            enqueue(cmd.paymentId(), "WalletCaptureReversalRejectedEvent", new WalletCaptureReversalRejectedEvent(
                    UUID.randomUUID(),
                    cmd.sagaId(),
                    cmd.paymentId(),
                    cmd.walletId(),
                    cmd.holdId(),
                    e.getMessage(),
                    Instant.now()));
        }
    }

    private void enqueue(UUID paymentId, String eventType, Object eventPayload) {
        String json = objectMapper.writeValueAsString(eventPayload);
        outboxEventRepository.save(OutboxEvent.create(
                "Payment",
                paymentId,
                eventType,
                WALLET_EVENTS_TOPIC,
                paymentId.toString(),
                json));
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

    public record WalletHoldPlacedEvent(
            UUID eventId, UUID sagaId, UUID paymentId, UUID walletId, UUID holdId,
            BigDecimal amount, String currency, Instant occurredAt) {
    }

    public record WalletHoldRejectedEvent(
            UUID eventId, UUID sagaId, UUID paymentId, UUID walletId, String reason, Instant occurredAt) {
    }

    public record WalletHoldCapturedEvent(
            UUID eventId, UUID sagaId, UUID paymentId, UUID walletId, UUID holdId, Instant occurredAt) {
    }

    public record WalletCaptureRejectedEvent(
            UUID eventId, UUID sagaId, UUID paymentId, UUID walletId, UUID holdId, String reason, Instant occurredAt) {
    }

    public record WalletHoldReleasedEvent(
            UUID eventId, UUID sagaId, UUID paymentId, UUID walletId, UUID holdId, Instant occurredAt) {
    }

    public record WalletReleaseRejectedEvent(
            UUID eventId, UUID sagaId, UUID paymentId, UUID walletId, UUID holdId, String reason, Instant occurredAt) {
    }

    public record WalletCaptureReversedEvent(
            UUID eventId, UUID sagaId, UUID paymentId, UUID walletId, UUID holdId, Instant occurredAt) {
    }

    public record WalletCaptureReversalRejectedEvent(
            UUID eventId, UUID sagaId, UUID paymentId, UUID walletId, UUID holdId, String reason, Instant occurredAt) {
    }
}
