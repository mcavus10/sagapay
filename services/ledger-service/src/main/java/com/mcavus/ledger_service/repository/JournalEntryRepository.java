package com.mcavus.ledger_service.repository;

import com.mcavus.ledger_service.model.EntrySide;
import com.mcavus.ledger_service.model.JournalEntry;
import com.mcavus.ledger_service.model.LedgerAccount;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.util.Currency;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface JournalEntryRepository extends JpaRepository<JournalEntry, UUID> {

    @EntityGraph(attributePaths = "lines")
    Optional<JournalEntry> findWithLinesById(UUID id);

    @EntityGraph(attributePaths = "lines")
    Optional<JournalEntry> findByPaymentIdAndType(UUID paymentId, JournalEntry.Type type);

    @EntityGraph(attributePaths = "lines")
    Optional<JournalEntry> findByReversedEntryId(UUID reversedEntryId);

    @EntityGraph(attributePaths = "lines")
    List<JournalEntry> findAllByPaymentIdOrderByRecordedAtAsc(UUID paymentId);

    @Query("""
            SELECT l.side, COALESCE(SUM(l.amount), 0)
            FROM JournalEntry e
            JOIN e.lines l
            WHERE l.accountCategory = :category
              AND l.walletId IS NULL
              AND l.currency = :currency
            GROUP BY l.side
            """)
    List<Object[]> sumGlobalAccountByCurrency(
            @Param("category") LedgerAccount.Category category,
            @Param("currency") Currency currency);

    @Query("""
            SELECT l.side, COALESCE(SUM(l.amount), 0)
            FROM JournalEntry e
            JOIN e.lines l
            WHERE l.accountCategory = :category
              AND l.walletId = :walletId
              AND l.currency = :currency
            GROUP BY l.side
            """)
    List<Object[]> sumWalletAccountByCurrency(
            @Param("category") LedgerAccount.Category category,
            @Param("walletId") UUID walletId,
            @Param("currency") Currency currency);
}
