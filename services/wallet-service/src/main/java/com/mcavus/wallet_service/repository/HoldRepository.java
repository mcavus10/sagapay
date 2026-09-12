package com.mcavus.wallet_service.repository;

import com.mcavus.wallet_service.model.Hold;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface HoldRepository extends JpaRepository<Hold, UUID> {
}
