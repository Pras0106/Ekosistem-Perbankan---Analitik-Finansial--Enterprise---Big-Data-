-- ============================================================================
-- V1: Core Banking & Double-Entry Ledger Initial Schema (Oracle 23ai)
-- ============================================================================

CREATE TABLE accounts (
    id               VARCHAR2(36)               NOT NULL,
    account_number   VARCHAR2(20)               NOT NULL,
    owner_name       VARCHAR2(100)              NOT NULL,
    account_category VARCHAR2(20)               NOT NULL,
    account_type     VARCHAR2(20)               NOT NULL,
    currency         CHAR(3)                    NOT NULL,
    balance          NUMBER(19, 4) DEFAULT 0    NOT NULL,
    status           VARCHAR2(20)               NOT NULL,
    version          NUMBER(10)    DEFAULT 0    NOT NULL,
    created_at       TIMESTAMP WITH TIME ZONE   NOT NULL,
    CONSTRAINT pk_accounts PRIMARY KEY (id),
    CONSTRAINT uq_accounts_account_number UNIQUE (account_number),
    CONSTRAINT chk_accounts_category CHECK (account_category IN ('CUSTOMER', 'INTERNAL_GL')),
    CONSTRAINT chk_accounts_type CHECK (account_type IN ('ASSET', 'LIABILITY', 'REVENUE', 'EXPENSE')),
    CONSTRAINT chk_accounts_status CHECK (status IN ('ACTIVE', 'FROZEN', 'CLOSED'))
);

CREATE TABLE transactions (
    id                      VARCHAR2(36)             NOT NULL,
    idempotency_key         VARCHAR2(64)             NOT NULL,
    reference_number        VARCHAR2(50)             NOT NULL,
    transaction_type        VARCHAR2(20)             NOT NULL,
    reversed_transaction_id VARCHAR2(36)             NULL,
    description             VARCHAR2(255)            NULL,
    status                  VARCHAR2(20)             NOT NULL,
    created_at              TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT pk_transactions PRIMARY KEY (id),
    CONSTRAINT uq_transactions_idempotency UNIQUE (idempotency_key),
    CONSTRAINT uq_transactions_reference UNIQUE (reference_number),
    CONSTRAINT fk_transactions_reversed FOREIGN KEY (reversed_transaction_id) REFERENCES transactions (id),
    CONSTRAINT chk_transactions_type CHECK (transaction_type IN ('TRANSFER', 'DEPOSIT', 'WITHDRAWAL', 'REVERSAL')),
    CONSTRAINT chk_transactions_status CHECK (status IN ('COMPLETED', 'FAILED'))
);

CREATE TABLE ledger_entries (
    id             VARCHAR2(36)             NOT NULL,
    transaction_id VARCHAR2(36)             NOT NULL,
    account_id     VARCHAR2(36)             NOT NULL,
    entry_type     VARCHAR2(10)             NOT NULL,
    amount         NUMBER(19, 4)            NOT NULL,
    balance_after  NUMBER(19, 4)            NOT NULL,
    created_at     TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT pk_ledger_entries PRIMARY KEY (id),
    CONSTRAINT fk_ledger_entries_tx FOREIGN KEY (transaction_id) REFERENCES transactions (id),
    CONSTRAINT fk_ledger_entries_account FOREIGN KEY (account_id) REFERENCES accounts (id),
    CONSTRAINT chk_ledger_entries_type CHECK (entry_type IN ('DEBIT', 'CREDIT')),
    CONSTRAINT chk_ledger_entries_amount CHECK (amount > 0)
);

-- Composite index to optimize account statement / mutation queries ordered by newest first
CREATE INDEX idx_ledger_entries_account_created
    ON ledger_entries (account_id, created_at DESC);

CREATE INDEX idx_ledger_entries_tx_id
    ON ledger_entries (transaction_id);

CREATE TABLE audit_logs (
    id          NUMBER GENERATED ALWAYS AS IDENTITY NOT NULL,
    entity_name VARCHAR2(50)                        NOT NULL,
    entity_id   VARCHAR2(36)                        NOT NULL,
    action      VARCHAR2(50)                        NOT NULL,
    details     CLOB                                NULL,
    created_at  TIMESTAMP WITH TIME ZONE            NOT NULL,
    CONSTRAINT pk_audit_logs PRIMARY KEY (id)
);

CREATE INDEX idx_audit_logs_entity
    ON audit_logs (entity_name, entity_id);
