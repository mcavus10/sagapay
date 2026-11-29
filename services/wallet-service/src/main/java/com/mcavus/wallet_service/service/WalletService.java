package com.mcavus.wallet_service.service;

import com.mcavus.wallet_service.model.Hold;
import com.mcavus.wallet_service.model.Money;
import com.mcavus.wallet_service.model.Wallet;
import com.mcavus.wallet_service.model.WalletRuleViolationException;
import com.mcavus.wallet_service.repository.HoldRepository;
import com.mcavus.wallet_service.repository.WalletRepository;
import jakarta.persistence.EntityNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Currency;
import java.util.Optional;
import java.util.UUID;

@Service
public class WalletService {

    private final WalletRepository walletRepository;
    private final HoldRepository holdRepository;

    public WalletService(WalletRepository walletRepository, HoldRepository holdRepository) {
        this.walletRepository = walletRepository;
        this.holdRepository = holdRepository;
    }

    @Transactional
    public Wallet openWallet(Currency currency) {
        return walletRepository.save(Wallet.open(currency));
    }

    @Transactional(readOnly = true)
    public Wallet wallet(UUID walletId) {
        return loadWallet(walletId);
    }

    @Transactional
    public Hold placeHold(UUID walletId, Money amount) {
        return placeHold(walletId, amount, null);
    }

    @Transactional
    public Hold placeHold(UUID walletId, Money amount, UUID paymentId) {
        if (paymentId != null) {
            Optional<Hold> existing = holdRepository.findByPaymentId(paymentId);
            if (existing.isPresent()) {
                Hold hold = existing.get();
                if (!hold.walletId().equals(walletId) || !hold.amount().equals(amount)) {
                    throw new WalletRuleViolationException(
                            "Payment " + paymentId + " already has a hold with different wallet or amount");
                }
                return hold;
            }
        }
        Wallet wallet = loadWallet(walletId);
        return holdRepository.save(wallet.placeHold(amount, paymentId));
    }

    @Transactional
    public Hold capture(UUID walletId, UUID holdId) {
        Wallet wallet = loadWallet(walletId);
        Hold hold = loadHold(holdId);
        if (hold.status() == Hold.Status.CAPTURED && hold.walletId().equals(walletId)) {
            return hold;
        }
        wallet.capture(hold);
        return hold;
    }

    @Transactional
    public Hold release(UUID walletId, UUID holdId) {
        Wallet wallet = loadWallet(walletId);
        Hold hold = loadHold(holdId);
        if (hold.status() == Hold.Status.RELEASED && hold.walletId().equals(walletId)) {
            return hold;
        }
        wallet.release(hold);
        return hold;
    }

    @Transactional
    public Hold reverseCapture(UUID walletId, UUID holdId) {
        Wallet wallet = loadWallet(walletId);
        Hold hold = loadHold(holdId);
        if (hold.status() == Hold.Status.REVERSED && hold.walletId().equals(walletId)) {
            return hold;
        }
        wallet.reverseCapture(hold);
        return hold;
    }

    private Wallet loadWallet(UUID walletId) {
        return walletRepository.findById(walletId)
                .orElseThrow(() -> new EntityNotFoundException("Wallet not found: " + walletId));
    }

    private Hold loadHold(UUID holdId) {
        return holdRepository.findById(holdId)
                .orElseThrow(() -> new EntityNotFoundException("Hold not found: " + holdId));
    }
}
