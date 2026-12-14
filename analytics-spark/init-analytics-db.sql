-- ============================================================================
-- PostgreSQL 16 Analytics & Fraud Detection Schema
-- ============================================================================

CREATE TABLE IF NOT EXISTS raw_transaction_metrics (
    entry_id           VARCHAR(36)    PRIMARY KEY,
    transaction_id     VARCHAR(36)    NOT NULL,
    reference_number   VARCHAR(50)    NOT NULL,
    transaction_type   VARCHAR(20)    NOT NULL,
    transaction_status VARCHAR(20)    NOT NULL,
    account_id         VARCHAR(36)    NOT NULL,
    account_number     VARCHAR(20)    NOT NULL,
    account_category   VARCHAR(20)    NOT NULL,
    currency           CHAR(3)        NOT NULL,
    entry_type         VARCHAR(10)    NOT NULL,
    amount             NUMERIC(19, 4) NOT NULL,
    balance_after      NUMERIC(19, 4) NOT NULL,
    tx_count_1h        BIGINT         NOT NULL,
    tx_volume_1h       NUMERIC(19, 4) NOT NULL,
    tx_timestamp       TIMESTAMPTZ    NOT NULL,
    tx_date            DATE           NOT NULL,
    extracted_at       TIMESTAMPTZ    NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_raw_metrics_tx_date_currency
    ON raw_transaction_metrics (tx_date, currency);

CREATE INDEX IF NOT EXISTS idx_raw_metrics_account_ts
    ON raw_transaction_metrics (account_number, tx_timestamp DESC);

CREATE TABLE IF NOT EXISTS daily_cashflow_summary (
    summary_date     DATE           NOT NULL,
    currency         CHAR(3)        NOT NULL,
    total_debit      NUMERIC(19, 4) NOT NULL DEFAULT 0,
    total_credit     NUMERIC(19, 4) NOT NULL DEFAULT 0,
    net_volume       NUMERIC(19, 4) NOT NULL DEFAULT 0,
    total_volume_idr NUMERIC(19, 4) NOT NULL DEFAULT 0,
    transaction_count BIGINT        NOT NULL DEFAULT 0,
    updated_at       TIMESTAMPTZ    NOT NULL DEFAULT NOW(),
    PRIMARY KEY (summary_date, currency)
);

CREATE TABLE IF NOT EXISTS fraud_alerts (
    id             VARCHAR(36)   PRIMARY KEY,
    transaction_id VARCHAR(36)   NOT NULL,
    account_number VARCHAR(20)   NOT NULL,
    risk_score     NUMERIC(5, 2) NOT NULL,
    anomaly_reason TEXT          NOT NULL,
    status         VARCHAR(20)   NOT NULL DEFAULT 'OPEN'
        CHECK (status IN ('OPEN', 'INVESTIGATING', 'RESOLVED', 'FALSE_POSITIVE')),
    detected_at    TIMESTAMPTZ   NOT NULL DEFAULT NOW(),
    updated_at     TIMESTAMPTZ   NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_fraud_alerts_tx_account UNIQUE (transaction_id, account_number)
);

CREATE INDEX IF NOT EXISTS idx_fraud_alerts_status_score
    ON fraud_alerts (status, risk_score DESC);
