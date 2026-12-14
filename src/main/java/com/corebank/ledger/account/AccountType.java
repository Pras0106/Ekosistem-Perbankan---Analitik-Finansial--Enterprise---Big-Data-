package com.corebank.ledger.account;

public enum AccountType {
    ASSET(true),
    EXPENSE(true),
    LIABILITY(false),
    REVENUE(false);

    private final boolean debitNormal;

    AccountType(boolean debitNormal) {
        this.debitNormal = debitNormal;
    }

    /**
     * ASSET and EXPENSE increase on DEBIT and decrease on CREDIT.
     * LIABILITY and REVENUE increase on CREDIT and decrease on DEBIT.
     */
    public boolean isDebitNormal() {
        return debitNormal;
    }
}
