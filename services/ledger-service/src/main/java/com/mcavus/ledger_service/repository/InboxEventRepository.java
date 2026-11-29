package com.mcavus.ledger_service.repository;

import com.mcavus.ledger_service.model.InboxEvent;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface InboxEventRepository extends JpaRepository<InboxEvent, UUID> {
}
