package com.corebank.ledger.transaction.dto;

import com.corebank.ledger.account.AccountCategory;
import com.corebank.ledger.entry.EntryType;
import com.corebank.ledger.transaction.TransactionStatus;
import com.corebank.ledger.transaction.TransactionType;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

public record LedgerMetricResponse(
        String entryId,
        String transactionId,
        String referenceNumber,
        TransactionType transactionType,
        TransactionStatus transactionStatus,
        String accountId,
        String accountNumber,
        AccountCategory accountCategory,
        String currency,
        EntryType entryType,
        BigDecimal amount,
        BigDecimal balanceAfter,
        OffsetDateTime txTimestamp
) {
}
