package com.mcavus.ledger_service.messaging;

import com.mcavus.ledger_service.model.InboxEvent;
import com.mcavus.ledger_service.model.JournalEntry;
import com.mcavus.ledger_service.model.LedgerRuleViolationException;
import com.mcavus.ledger_service.model.Money;
import com.mcavus.ledger_service.model.OutboxEvent;
import com.mcavus.ledger_service.repository.InboxEventRepository;
import com.mcavus.ledger_service.repository.OutboxEventRepository;
import com.mcavus.ledger_service.service.LedgerService;
import jakarta.persistence.EntityNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Currency;
import java.util.UUID;

@Service
public class LedgerCommandHandler {

    public static final String LEDGER_EVENTS_TOPIC = "ledger.events";

    private final LedgerService ledgerService;
    private final InboxEventRepository inboxEventRepository;
    private final OutboxEventRepository outboxEventRepository;
    private final ObjectMapper objectMapper;

    public LedgerCommandHandler(
            LedgerService ledgerService,
            InboxEventRepository inboxEventRepository,
            OutboxEventRepository outboxEventRepository,
            ObjectMapper objectMapper) {
        this.ledgerService = ledgerService;
        this.inboxEventRepository = inboxEventRepository;
        this.outboxEventRepository = outboxEventRepository;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public void handle(String eventType, String payload) {
        switch (eventType) {
            case "RecordTopUpCommand" ->
                    handleRecordTopUp(objectMapper.readValue(payload, RecordTopUpCommand.class));
            case "ReverseTopUpCommand" ->
                    handleReverseTopUp(objectMapper.readValue(payload, ReverseTopUpCommand.class));
            default -> throw new IllegalArgumentException("Unsupported ledger command type: " + eventType);
        }
    }

    private void handleRecordTopUp(RecordTopUpCommand cmd) {
        if (inboxEventRepository.existsById(cmd.commandId())) {
            return;
        }
        inboxEventRepository.save(new InboxEvent(cmd.commandId(), "RecordTopUpCommand"));
        try {
            Money amount = new Money(cmd.amount(), Currency.getInstance(cmd.currency()));
            JournalEntry entry = ledgerService.recordWalletTopUp(cmd.paymentId(), cmd.walletId(), amount);
            enqueue(cmd.paymentId(), "LedgerTopUpRecordedEvent", new LedgerTopUpRecordedEvent(
                    UUID.randomUUID(),
                    cmd.sagaId(),
                    cmd.paymentId(),
                    entry.id(),
                    Instant.now()));
        } catch (LedgerRuleViolationException | IllegalArgumentException e) {
            enqueue(cmd.paymentId(), "LedgerTopUpRejectedEvent", new LedgerTopUpRejectedEvent(
                    UUID.randomUUID(),
                    cmd.sagaId(),
                    cmd.paymentId(),
                    e.getMessage(),
                    Instant.now()));
        }
    }

    private void handleReverseTopUp(ReverseTopUpCommand cmd) {
        if (inboxEventRepository.existsById(cmd.commandId())) {
            return;
        }
        inboxEventRepository.save(new InboxEvent(cmd.commandId(), "ReverseTopUpCommand"));
        try {
            JournalEntry reversal = cmd.entryId() != null
                    ? ledgerService.reverseEntry(cmd.entryId())
                    : ledgerService.reverseByPaymentId(cmd.paymentId());
            enqueue(cmd.paymentId(), "LedgerTopUpReversedEvent", new LedgerTopUpReversedEvent(
                    UUID.randomUUID(),
                    cmd.sagaId(),
                    cmd.paymentId(),
                    reversal.reversedEntryId(),
                    reversal.id(),
                    Instant.now()));
        } catch (LedgerRuleViolationException | EntityNotFoundException e) {
            enqueue(cmd.paymentId(), "LedgerReversalRejectedEvent", new LedgerReversalRejectedEvent(
                    UUID.randomUUID(),
                    cmd.sagaId(),
                    cmd.paymentId(),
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
                LEDGER_EVENTS_TOPIC,
                paymentId.toString(),
                json));
    }

    public record RecordTopUpCommand(
            UUID commandId, UUID sagaId, UUID paymentId, UUID walletId,
            BigDecimal amount, String currency, Instant occurredAt) {
    }

    public record ReverseTopUpCommand(
            UUID commandId, UUID sagaId, UUID paymentId, UUID entryId, String reason, Instant occurredAt) {
    }

    public record LedgerTopUpRecordedEvent(
            UUID eventId, UUID sagaId, UUID paymentId, UUID entryId, Instant occurredAt) {
    }

    public record LedgerTopUpRejectedEvent(
            UUID eventId, UUID sagaId, UUID paymentId, String reason, Instant occurredAt) {
    }

    public record LedgerTopUpReversedEvent(
            UUID eventId, UUID sagaId, UUID paymentId, UUID originalEntryId, UUID reversalEntryId, Instant occurredAt) {
    }

    public record LedgerReversalRejectedEvent(
            UUID eventId, UUID sagaId, UUID paymentId, String reason, Instant occurredAt) {
    }
}
