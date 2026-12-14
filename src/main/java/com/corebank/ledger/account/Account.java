package com.corebank.ledger.account;

import com.corebank.ledger.common.exception.AccountInactiveException;
import com.corebank.ledger.common.exception.InsufficientFundsException;
import com.corebank.ledger.common.util.MoneyUtils;
import com.corebank.ledger.entry.EntryType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

@Entity
@Table(name = "accounts")
public class Account {

    @Id
    @Column(name = "id", length = 36, nullable = false, updatable = false)
    private String id;

    @Column(name = "account_number", length = 20, nullable = false, unique = true, updatable = false)
    private String accountNumber;

    @Column(name = "owner_name", length = 100, nullable = false)
    private String ownerName;

    @Enumerated(EnumType.STRING)
    @Column(name = "account_category", length = 20, nullable = false, updatable = false)
    private AccountCategory accountCategory;

    @Enumerated(EnumType.STRING)
    @Column(name = "account_type", length = 20, nullable = false, updatable = false)
    private AccountType accountType;

    @Column(name = "currency", columnDefinition = "CHAR(3)", length = 3, nullable = false, updatable = false)
    private String currency;

    @Column(name = "balance", precision = 19, scale = 4, nullable = false)
    private BigDecimal balance;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", length = 20, nullable = false)
    private AccountStatus status;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    protected Account() {
        // Required by JPA
    }

    public static Account createCustomerAccount(String accountNumber, String ownerName, String currency) {
        Account account = new Account();
        account.id = UUID.randomUUID().toString();
        account.accountNumber = accountNumber;
        account.ownerName = ownerName;
        account.accountCategory = AccountCategory.CUSTOMER;
        account.accountType = AccountType.LIABILITY;
        account.currency = currency.toUpperCase();
        account.balance = MoneyUtils.zero();
        account.status = AccountStatus.ACTIVE;
        account.version = 0L;
        account.createdAt = OffsetDateTime.now(ZoneOffset.UTC);
        return account;
    }

    public void ensureActive() {
        if (this.status != AccountStatus.ACTIVE) {
            throw new AccountInactiveException(
                    "Account " + this.accountNumber + " is not active (current status: " + this.status + ")"
            );
        }
    }

    /**
     * Applies a double-entry posting to this account's balance based on its normal balance side.
     *
     * @return the updated balance after posting
     */
    public BigDecimal applyEntry(EntryType entryType, BigDecimal rawAmount) {
        ensureActive();
        BigDecimal amount = MoneyUtils.normalize(rawAmount);
        if (!MoneyUtils.isPositive(amount)) {
            throw new IllegalArgumentException("Entry amount must be strictly positive");
        }

        boolean increasesBalance = (this.accountType.isDebitNormal() && entryType == EntryType.DEBIT)
                || (!this.accountType.isDebitNormal() && entryType == EntryType.CREDIT);

        BigDecimal newBalance = increasesBalance
                ? MoneyUtils.normalize(this.balance.add(amount))
                : MoneyUtils.normalize(this.balance.subtract(amount));

        if (this.accountCategory == AccountCategory.CUSTOMER && newBalance.compareTo(BigDecimal.ZERO) < 0) {
            throw new InsufficientFundsException(
                    "Insufficient funds in account " + this.accountNumber
                            + ". Available: " + this.balance + ", required: " + amount
            );
        }

        this.balance = newBalance;
        return this.balance;
    }

    public void updateStatus(AccountStatus newStatus) {
        if (this.status == AccountStatus.CLOSED) {
            throw new AccountInactiveException("Closed account " + this.accountNumber + " cannot change status");
        }
        this.status = newStatus;
    }

    public String getId() {
        return id;
    }

    public String getAccountNumber() {
        return accountNumber;
    }

    public String getOwnerName() {
        return ownerName;
    }

    public AccountCategory getAccountCategory() {
        return accountCategory;
    }

    public AccountType getAccountType() {
        return accountType;
    }

    public String getCurrency() {
        return currency;
    }

    public BigDecimal getBalance() {
        return balance;
    }

    public AccountStatus getStatus() {
        return status;
    }

    public Long getVersion() {
        return version;
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }
}
