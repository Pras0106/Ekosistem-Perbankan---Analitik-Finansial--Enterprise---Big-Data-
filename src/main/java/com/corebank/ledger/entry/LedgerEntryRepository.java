package com.corebank.ledger.entry;

import com.corebank.ledger.transaction.dto.LedgerMetricResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.OffsetDateTime;
import java.util.List;

public interface LedgerEntryRepository extends JpaRepository<LedgerEntry, String> {

    List<LedgerEntry> findByTransactionIdOrderByCreatedAtAsc(String transactionId);

    @Query("""
            SELECT e FROM LedgerEntry e
            WHERE e.accountId = :accountId
              AND (:from IS NULL OR e.createdAt >= :from)
              AND (:to IS NULL OR e.createdAt <= :to)
            ORDER BY e.createdAt DESC
            """)
    Page<LedgerEntry> findAccountStatement(
            @Param("accountId") String accountId,
            @Param("from") OffsetDateTime from,
            @Param("to") OffsetDateTime to,
            Pageable pageable
    );

    @Query("""
            SELECT new com.corebank.ledger.transaction.dto.LedgerMetricResponse(
                e.id,
                t.id,
                t.referenceNumber,
                t.transactionType,
                t.status,
                a.id,
                a.accountNumber,
                a.accountCategory,
                a.currency,
                e.entryType,
                e.amount,
                e.balanceAfter,
                t.createdAt
            )
            FROM LedgerEntry e
            JOIN Transaction t ON e.transactionId = t.id
            JOIN Account a ON e.accountId = a.id
            WHERE t.status = com.corebank.ledger.transaction.TransactionStatus.COMPLETED
            ORDER BY t.createdAt ASC, e.createdAt ASC
            """)
    List<LedgerMetricResponse> findCompletedLedgerMetrics();
}
