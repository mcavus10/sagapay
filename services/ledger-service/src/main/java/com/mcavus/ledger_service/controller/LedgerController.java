package com.mcavus.ledger_service.controller;

import com.mcavus.ledger_service.model.EntrySide;
import com.mcavus.ledger_service.model.JournalEntry;
import com.mcavus.ledger_service.model.JournalLine;
import com.mcavus.ledger_service.model.LedgerAccount;
import com.mcavus.ledger_service.model.Money;
import com.mcavus.ledger_service.service.LedgerService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.net.URI;
import java.time.Instant;
import java.util.Currency;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

@RestController
@RequestMapping("/ledger")
public class LedgerController {

    private final LedgerService ledgerService;

    public LedgerController(LedgerService ledgerService) {
        this.ledgerService = ledgerService;
    }

    @PostMapping("/top-ups")
    public ResponseEntity<JournalEntryResponse> recordWalletTopUp(@RequestBody RecordTopUpRequest request) {
        JournalEntry entry = ledgerService.recordWalletTopUp(
                request.paymentId(), request.walletId(), request.toMoney());
        return ResponseEntity.created(URI.create("/ledger/entries/" + entry.id()))
                .body(JournalEntryResponse.from(entry));
    }

    @PostMapping("/entries/{entryId}/reverse")
    public ResponseEntity<JournalEntryResponse> reverseEntry(@PathVariable UUID entryId) {
        JournalEntry reversal = ledgerService.reverseEntry(entryId);
        return ResponseEntity.created(URI.create("/ledger/entries/" + reversal.id()))
                .body(JournalEntryResponse.from(reversal));
    }

    @GetMapping("/payments/{paymentId}/entries")
    public List<JournalEntryResponse> entriesForPayment(@PathVariable UUID paymentId) {
        return ledgerService.entriesForPayment(paymentId).stream()
                .map(JournalEntryResponse::from)
                .toList();
    }

    @GetMapping("/accounts/psp-receivable/balance")
    public AccountBalanceResponse pspReceivableBalance(@RequestParam String currency) {
        Currency cur = Currency.getInstance(currency);
        Money balance = ledgerService.accountBalance(LedgerAccount.pspReceivable(), cur);
        return AccountBalanceResponse.from(LedgerAccount.pspReceivable(), balance);
    }

    @GetMapping("/accounts/customer-wallets/{walletId}/balance")
    public AccountBalanceResponse customerWalletBalance(
            @PathVariable UUID walletId,
            @RequestParam String currency) {
        Currency cur = Currency.getInstance(currency);
        LedgerAccount account = LedgerAccount.customerWallet(walletId);
        Money balance = ledgerService.accountBalance(account, cur);
        return AccountBalanceResponse.from(account, balance);
    }

    public record RecordTopUpRequest(UUID paymentId, UUID walletId, BigDecimal amount, String currency) {
        public RecordTopUpRequest {
            Objects.requireNonNull(paymentId, "paymentId is required");
            Objects.requireNonNull(walletId, "walletId is required");
            Objects.requireNonNull(amount, "amount is required");
            Objects.requireNonNull(currency, "currency is required");
        }

        Money toMoney() {
            return new Money(amount, Currency.getInstance(currency));
        }
    }

    public record JournalLineResponse(
            LedgerAccount.Category accountCategory,
            UUID walletId,
            EntrySide side,
            BigDecimal amount,
            String currency) {

        static JournalLineResponse from(JournalLine line) {
            return new JournalLineResponse(
                    line.account().category(),
                    line.account().walletId(),
                    line.side(),
                    line.amount().amount(),
                    line.amount().currency().getCurrencyCode());
        }
    }

    public record JournalEntryResponse(
            UUID id,
            JournalEntry.Type type,
            UUID paymentId,
            UUID reversedEntryId,
            Instant recordedAt,
            List<JournalLineResponse> lines) {

        static JournalEntryResponse from(JournalEntry entry) {
            return new JournalEntryResponse(
                    entry.id(),
                    entry.type(),
                    entry.paymentId(),
                    entry.reversedEntryId(),
                    entry.recordedAt(),
                    entry.lines().stream().map(JournalLineResponse::from).toList());
        }
    }

    public record AccountBalanceResponse(
            LedgerAccount.Category accountCategory,
            UUID walletId,
            BigDecimal balance,
            String currency) {

        static AccountBalanceResponse from(LedgerAccount account, Money balance) {
            return new AccountBalanceResponse(
                    account.category(),
                    account.walletId(),
                    balance.amount(),
                    balance.currency().getCurrencyCode());
        }
    }
}
