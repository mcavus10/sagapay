package com.mcavus.ledger_service.messaging;

import com.mcavus.ledger_service.model.InboxEvent;
import com.mcavus.ledger_service.model.JournalEntry;
import com.mcavus.ledger_service.model.LedgerRuleViolationException;
import com.mcavus.ledger_service.model.Money;
import com.mcavus.ledger_service.model.OutboxEvent;
import com.mcavus.ledger_service.repository.InboxEventRepository;
import com.mcavus.ledger_service.repository.OutboxEventRepository;
import com.mcavus.ledger_service.service.LedgerService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class LedgerCommandHandlerTest {

    @Mock
    private LedgerService ledgerService;

    @Mock
    private InboxEventRepository inboxEventRepository;

    @Mock
    private OutboxEventRepository outboxEventRepository;

    private final ObjectMapper objectMapper = JsonMapper.builder().build();
    private LedgerCommandHandler handler;

    @BeforeEach
    void setUp() {
        handler = new LedgerCommandHandler(ledgerService, inboxEventRepository, outboxEventRepository, objectMapper);
    }

    @Test
    void skipsDuplicateCommandUsingInbox() {
        UUID commandId = UUID.randomUUID();
        LedgerCommandHandler.RecordTopUpCommand cmd = new LedgerCommandHandler.RecordTopUpCommand(
                commandId, UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                new BigDecimal("100.00"), "TRY", Instant.now());
        when(inboxEventRepository.existsById(commandId)).thenReturn(true);

        handler.handle("RecordTopUpCommand", objectMapper.writeValueAsString(cmd));

        verify(ledgerService, never()).recordWalletTopUp(any(), any(), any());
        verify(outboxEventRepository, never()).save(any());
    }

    @Test
    void recordsTopUpAndEmitsRecordedEvent() {
        UUID commandId = UUID.randomUUID();
        UUID paymentId = UUID.randomUUID();
        UUID walletId = UUID.randomUUID();
        JournalEntry entry = JournalEntry.walletTopUp(paymentId, walletId, Money.of("100", "TRY"));
        LedgerCommandHandler.RecordTopUpCommand cmd = new LedgerCommandHandler.RecordTopUpCommand(
                commandId, UUID.randomUUID(), paymentId, walletId,
                new BigDecimal("100.00"), "TRY", Instant.now());

        when(inboxEventRepository.existsById(commandId)).thenReturn(false);
        when(ledgerService.recordWalletTopUp(paymentId, walletId, Money.of("100", "TRY"))).thenReturn(entry);

        handler.handle("RecordTopUpCommand", objectMapper.writeValueAsString(cmd));

        verify(inboxEventRepository).save(any(InboxEvent.class));
        ArgumentCaptor<OutboxEvent> captor = ArgumentCaptor.forClass(OutboxEvent.class);
        verify(outboxEventRepository).save(captor.capture());
        assertEquals("LedgerTopUpRecordedEvent", captor.getValue().eventType());
        assertEquals(LedgerCommandHandler.LEDGER_EVENTS_TOPIC, captor.getValue().topic());
    }

    @Test
    void emitsRejectedEventOnRuleViolation() {
        UUID commandId = UUID.randomUUID();
        UUID paymentId = UUID.randomUUID();
        UUID walletId = UUID.randomUUID();
        LedgerCommandHandler.RecordTopUpCommand cmd = new LedgerCommandHandler.RecordTopUpCommand(
                commandId, UUID.randomUUID(), paymentId, walletId,
                new BigDecimal("100.00"), "TRY", Instant.now());

        when(inboxEventRepository.existsById(commandId)).thenReturn(false);
        when(ledgerService.recordWalletTopUp(paymentId, walletId, Money.of("100", "TRY")))
                .thenThrow(new LedgerRuleViolationException("Conflict"));

        handler.handle("RecordTopUpCommand", objectMapper.writeValueAsString(cmd));

        ArgumentCaptor<OutboxEvent> captor = ArgumentCaptor.forClass(OutboxEvent.class);
        verify(outboxEventRepository).save(captor.capture());
        assertEquals("LedgerTopUpRejectedEvent", captor.getValue().eventType());
    }
}
