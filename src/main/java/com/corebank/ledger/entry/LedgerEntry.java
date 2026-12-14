package com.corebank.ledger.entry;

import com.corebank.ledger.common.util.MoneyUtils;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

/**
 * Append-only immutable double-entry ledger row.
 */
@Entity
@Table(name = "ledger_entries")
public class LedgerEntry {

    @Id
    @Column(name = "id", length = 36, nullable = false, updatable = false)
    private String id;

    @Column(name = "transaction_id", length = 36, nullable = false, updatable = false)
    private String transactionId;

    @Column(name = "account_id", length = 36, nullable = false, updatable = false)
    private String accountId;

    @Enumerated(EnumType.STRING)
    @Column(name = "entry_type", length = 10, nullable = false, updatable = false)
    private EntryType entryType;

    @Column(name = "amount", precision = 19, scale = 4, nullable = false, updatable = false)
    private BigDecimal amount;

    @Column(name = "balance_after", precision = 19, scale = 4, nullable = false, updatable = false)
    private BigDecimal balanceAfter;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    protected LedgerEntry() {
        // Required by JPA
    }

    public static LedgerEntry create(
            String transactionId,
            String accountId,
            EntryType entryType,
            BigDecimal amount,
            BigDecimal balanceAfter
    ) {
        BigDecimal normalizedAmount = MoneyUtils.normalize(amount);
        if (!MoneyUtils.isPositive(normalizedAmount)) {
            throw new IllegalArgumentException("Ledger entry amount must be positive");
        }

        LedgerEntry entry = new LedgerEntry();
        entry.id = UUID.randomUUID().toString();
        entry.transactionId = transactionId;
        entry.accountId = accountId;
        entry.entryType = entryType;
        entry.amount = normalizedAmount;
        entry.balanceAfter = MoneyUtils.normalize(balanceAfter);
        entry.createdAt = OffsetDateTime.now(ZoneOffset.UTC);
        return entry;
    }

    public String getId() {
        return id;
    }

    public String getTransactionId() {
        return transactionId;
    }

    public String getAccountId() {
        return accountId;
    }

    public EntryType getEntryType() {
        return entryType;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public BigDecimal getBalanceAfter() {
        return balanceAfter;
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }
}
