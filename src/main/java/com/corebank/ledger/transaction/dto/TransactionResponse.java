package com.corebank.ledger.transaction.dto;

import com.corebank.ledger.entry.LedgerEntry;
import com.corebank.ledger.entry.dto.LedgerEntryResponse;
import com.corebank.ledger.transaction.Transaction;
import com.corebank.ledger.transaction.TransactionStatus;
import com.corebank.ledger.transaction.TransactionType;

import java.time.OffsetDateTime;
import java.util.List;

public record TransactionResponse(
        String id,
        String idempotencyKey,
        String referenceNumber,
        TransactionType transactionType,
        String reversedTransactionId,
        String description,
        TransactionStatus status,
        OffsetDateTime createdAt,
        List<LedgerEntryResponse> entries
) {
    public static TransactionResponse from(Transaction tx, List<LedgerEntry> entries) {
        return new TransactionResponse(
                tx.getId(),
                tx.getIdempotencyKey(),
                tx.getReferenceNumber(),
                tx.getTransactionType(),
                tx.getReversedTransactionId(),
                tx.getDescription(),
                tx.getStatus(),
                tx.getCreatedAt(),
                entries.stream().map(LedgerEntryResponse::from).toList()
        );
    }
}
