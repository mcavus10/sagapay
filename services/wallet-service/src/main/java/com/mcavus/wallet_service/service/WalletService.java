package com.mcavus.wallet_service.service;

import com.mcavus.wallet_service.model.Hold;
import com.mcavus.wallet_service.model.Money;
import com.mcavus.wallet_service.model.Wallet;
import com.mcavus.wallet_service.repository.HoldRepository;
import com.mcavus.wallet_service.repository.WalletRepository;
import jakarta.persistence.EntityNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Currency;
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
        Wallet wallet = loadWallet(walletId);
        return holdRepository.save(wallet.placeHold(amount));
    }

    @Transactional
    public Hold capture(UUID walletId, UUID holdId) {
        Wallet wallet = loadWallet(walletId);
        Hold hold = loadHold(holdId);
        wallet.capture(hold);
        return hold;
    }

    @Transactional
    public Hold release(UUID walletId, UUID holdId) {
        Wallet wallet = loadWallet(walletId);
        Hold hold = loadHold(holdId);
        wallet.release(hold);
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
