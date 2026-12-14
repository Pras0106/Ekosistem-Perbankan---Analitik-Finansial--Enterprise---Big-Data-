package com.corebank.ledger.entry;

import com.corebank.ledger.account.Account;

import java.math.BigDecimal;

public record LedgerPosting(
        Account account,
        EntryType entryType,
        BigDecimal amount
) {
}
