package com.mcavus.wallet_service.controller;

import com.mcavus.wallet_service.model.Hold;
import com.mcavus.wallet_service.model.Money;
import com.mcavus.wallet_service.model.Wallet;
import com.mcavus.wallet_service.service.WalletService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.net.URI;
import java.util.Currency;
import java.util.Objects;
import java.util.UUID;

@RestController
@RequestMapping("/wallets")
public class WalletController {

    private final WalletService walletService;

    public WalletController(WalletService walletService) {
        this.walletService = walletService;
    }

    @PostMapping
    public ResponseEntity<WalletResponse> openWallet(@RequestBody OpenWalletRequest request) {
        Wallet wallet = walletService.openWallet(Currency.getInstance(request.currency()));
        return ResponseEntity.created(URI.create("/wallets/" + wallet.id())).body(WalletResponse.from(wallet));
    }

    @GetMapping("/{walletId}")
    public WalletResponse wallet(@PathVariable UUID walletId) {
        return WalletResponse.from(walletService.wallet(walletId));
    }

    @PostMapping("/{walletId}/holds")
    public ResponseEntity<HoldResponse> placeHold(@PathVariable UUID walletId, @RequestBody PlaceHoldRequest request) {
        Hold hold = walletService.placeHold(walletId, request.toMoney());
        return ResponseEntity.created(URI.create("/wallets/" + walletId + "/holds/" + hold.id()))
                .body(HoldResponse.from(hold));
    }

    @PostMapping("/{walletId}/holds/{holdId}/capture")
    public HoldResponse capture(@PathVariable UUID walletId, @PathVariable UUID holdId) {
        return HoldResponse.from(walletService.capture(walletId, holdId));
    }

    @PostMapping("/{walletId}/holds/{holdId}/release")
    public HoldResponse release(@PathVariable UUID walletId, @PathVariable UUID holdId) {
        return HoldResponse.from(walletService.release(walletId, holdId));
    }

    public record OpenWalletRequest(String currency) {
        public OpenWalletRequest {
            Objects.requireNonNull(currency, "currency is required");
        }
    }

    public record PlaceHoldRequest(BigDecimal amount, String currency) {
        public PlaceHoldRequest {
            Objects.requireNonNull(amount, "amount is required");
            Objects.requireNonNull(currency, "currency is required");
        }

        Money toMoney() {
            return new Money(amount, Currency.getInstance(currency));
        }
    }

    public record WalletResponse(UUID id, String currency, BigDecimal balance, BigDecimal pendingCredit) {
        static WalletResponse from(Wallet wallet) {
            return new WalletResponse(wallet.id(), wallet.currency().getCurrencyCode(),
                    wallet.balance().amount(), wallet.pendingCredit().amount());
        }
    }

    public record HoldResponse(UUID id, UUID walletId, BigDecimal amount, String currency, Hold.Status status) {
        static HoldResponse from(Hold hold) {
            return new HoldResponse(hold.id(), hold.walletId(), hold.amount().amount(),
                    hold.amount().currency().getCurrencyCode(), hold.status());
        }
    }
}
