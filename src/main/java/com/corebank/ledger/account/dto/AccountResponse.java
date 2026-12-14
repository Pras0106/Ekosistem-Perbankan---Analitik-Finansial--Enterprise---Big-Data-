package com.corebank.ledger.account.dto;

import com.corebank.ledger.account.Account;
import com.corebank.ledger.account.AccountCategory;
import com.corebank.ledger.account.AccountStatus;
import com.corebank.ledger.account.AccountType;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

public record AccountResponse(
        String id,
        String accountNumber,
        String ownerName,
        AccountCategory accountCategory,
        AccountType accountType,
        String currency,
        BigDecimal balance,
        AccountStatus status,
        OffsetDateTime createdAt
) {
    public static AccountResponse from(Account account) {
        return new AccountResponse(
                account.getId(),
                account.getAccountNumber(),
                account.getOwnerName(),
                account.getAccountCategory(),
                account.getAccountType(),
                account.getCurrency(),
                account.getBalance(),
                account.getStatus(),
                account.getCreatedAt()
        );
    }
}
