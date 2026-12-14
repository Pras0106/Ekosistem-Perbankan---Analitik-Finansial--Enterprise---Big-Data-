package com.corebank.ledger.entry.dto;

import com.corebank.ledger.entry.EntryType;
import com.corebank.ledger.entry.LedgerEntry;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

public record LedgerEntryResponse(
        String id,
        String transactionId,
        String accountId,
        EntryType entryType,
        BigDecimal amount,
        BigDecimal balanceAfter,
        OffsetDateTime createdAt
) {
    public static LedgerEntryResponse from(LedgerEntry entry) {
        return new LedgerEntryResponse(
                entry.getId(),
                entry.getTransactionId(),
                entry.getAccountId(),
                entry.getEntryType(),
                entry.getAmount(),
                entry.getBalanceAfter(),
                entry.getCreatedAt()
        );
    }
}
