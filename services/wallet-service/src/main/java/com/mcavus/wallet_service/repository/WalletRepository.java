package com.mcavus.wallet_service.repository;

import com.mcavus.wallet_service.model.Wallet;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface WalletRepository extends JpaRepository<Wallet, UUID> {
}
