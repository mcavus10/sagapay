package com.mcavus.wallet_service.messaging;

import com.mcavus.wallet_service.model.Hold;
import com.mcavus.wallet_service.model.InboxEvent;
import com.mcavus.wallet_service.model.Money;
import com.mcavus.wallet_service.model.OutboxEvent;
import com.mcavus.wallet_service.model.Wallet;
import com.mcavus.wallet_service.model.WalletRuleViolationException;
import com.mcavus.wallet_service.repository.InboxEventRepository;
import com.mcavus.wallet_service.repository.OutboxEventRepository;
import com.mcavus.wallet_service.service.WalletService;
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
import java.util.Currency;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class WalletCommandHandlerTest {

    @Mock
    private WalletService walletService;

    @Mock
    private InboxEventRepository inboxEventRepository;

    @Mock
    private OutboxEventRepository outboxEventRepository;

    private final ObjectMapper objectMapper = JsonMapper.builder().build();
    private WalletCommandHandler handler;

    @BeforeEach
    void setUp() {
        handler = new WalletCommandHandler(walletService, inboxEventRepository, outboxEventRepository, objectMapper);
    }

    @Test
    void skipsDuplicateCommandUsingInbox() {
        UUID commandId = UUID.randomUUID();
        WalletCommandHandler.PlaceHoldCommand cmd = new WalletCommandHandler.PlaceHoldCommand(
                commandId, UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                new BigDecimal("100.00"), "TRY", Instant.now());
        when(inboxEventRepository.existsById(commandId)).thenReturn(true);

        handler.handle("PlaceHoldCommand", objectMapper.writeValueAsString(cmd));

        verify(walletService, never()).placeHold(any(), any(), any());
        verify(outboxEventRepository, never()).save(any());
    }

    @Test
    void recordsInboxAndOutboxPlacedEventOnSuccess() {
        UUID commandId = UUID.randomUUID();
        UUID sagaId = UUID.randomUUID();
        UUID paymentId = UUID.randomUUID();
        Wallet wallet = Wallet.open(Currency.getInstance("TRY"));
        Hold hold = wallet.placeHold(Money.of("100", "TRY"), paymentId);

        WalletCommandHandler.PlaceHoldCommand cmd = new WalletCommandHandler.PlaceHoldCommand(
                commandId, sagaId, paymentId, wallet.id(),
                new BigDecimal("100.00"), "TRY", Instant.now());

        when(inboxEventRepository.existsById(commandId)).thenReturn(false);
        when(walletService.placeHold(wallet.id(), Money.of("100", "TRY"), paymentId)).thenReturn(hold);

        handler.handle("PlaceHoldCommand", objectMapper.writeValueAsString(cmd));

        verify(inboxEventRepository).save(any(InboxEvent.class));
        ArgumentCaptor<OutboxEvent> outboxCaptor = ArgumentCaptor.forClass(OutboxEvent.class);
        verify(outboxEventRepository).save(outboxCaptor.capture());
        assertEquals("WalletHoldPlacedEvent", outboxCaptor.getValue().eventType());
        assertEquals(WalletCommandHandler.WALLET_EVENTS_TOPIC, outboxCaptor.getValue().topic());
    }

    @Test
    void emitsRejectedEventWhenBusinessRuleFails() {
        UUID commandId = UUID.randomUUID();
        UUID walletId = UUID.randomUUID();
        UUID paymentId = UUID.randomUUID();
        WalletCommandHandler.PlaceHoldCommand cmd = new WalletCommandHandler.PlaceHoldCommand(
                commandId, UUID.randomUUID(), paymentId, walletId,
                new BigDecimal("100.00"), "USD", Instant.now());

        when(inboxEventRepository.existsById(commandId)).thenReturn(false);
        when(walletService.placeHold(walletId, Money.of("100", "USD"), paymentId))
                .thenThrow(new WalletRuleViolationException("Currency mismatch"));

        handler.handle("PlaceHoldCommand", objectMapper.writeValueAsString(cmd));

        ArgumentCaptor<OutboxEvent> outboxCaptor = ArgumentCaptor.forClass(OutboxEvent.class);
        verify(outboxEventRepository).save(outboxCaptor.capture());
        assertEquals("WalletHoldRejectedEvent", outboxCaptor.getValue().eventType());
    }
}
