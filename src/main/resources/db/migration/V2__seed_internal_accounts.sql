-- ============================================================================
-- V2: Seed Internal Bank General Ledger (Vault) Accounts
-- ============================================================================

INSERT INTO accounts (
    id,
    account_number,
    owner_name,
    account_category,
    account_type,
    currency,
    balance,
    status,
    version,
    created_at
) VALUES (
    '00000000-0000-0000-0000-000000000001',
    'SYSTEM_VAULT_IDR',
    'Internal Bank Vault (IDR)',
    'INTERNAL_GL',
    'ASSET',
    'IDR',
    0.0000,
    'ACTIVE',
    0,
    SYSTIMESTAMP AT TIME ZONE 'UTC'
);

INSERT INTO accounts (
    id,
    account_number,
    owner_name,
    account_category,
    account_type,
    currency,
    balance,
    status,
    version,
    created_at
) VALUES (
    '00000000-0000-0000-0000-000000000002',
    'SYSTEM_VAULT_USD',
    'Internal Bank Vault (USD)',
    'INTERNAL_GL',
    'ASSET',
    'USD',
    0.0000,
    'ACTIVE',
    0,
    SYSTIMESTAMP AT TIME ZONE 'UTC'
);
