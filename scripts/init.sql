-- ─────────────────────────────────────────────────────────────
-- BFSI Payment System – Database Bootstrap
-- ─────────────────────────────────────────────────────────────

-- Accounts table
CREATE TABLE IF NOT EXISTS accounts (
    id              VARCHAR(36)    PRIMARY KEY DEFAULT gen_random_uuid()::text,
    account_number  VARCHAR(20)    UNIQUE NOT NULL,
    owner_name      VARCHAR(100)   NOT NULL,
    email           VARCHAR(150)   UNIQUE NOT NULL,
    balance         NUMERIC(19,4)  NOT NULL DEFAULT 0.0000,
    currency        VARCHAR(3)     NOT NULL DEFAULT 'ZAR',
    status          VARCHAR(20)    NOT NULL DEFAULT 'ACTIVE',
    created_at      TIMESTAMPTZ    NOT NULL DEFAULT NOW(),
    updated_at      TIMESTAMPTZ    NOT NULL DEFAULT NOW(),
    version         BIGINT         NOT NULL DEFAULT 0,  -- optimistic locking
    CONSTRAINT chk_balance_non_negative CHECK (balance >= 0)
);

-- Transactions table
CREATE TABLE IF NOT EXISTS transactions (
    id                  VARCHAR(36)     PRIMARY KEY DEFAULT gen_random_uuid()::text,
    idempotency_key     VARCHAR(100)    UNIQUE NOT NULL,
    from_account_id     VARCHAR(36)     NOT NULL REFERENCES accounts(id),
    to_account_id       VARCHAR(36)     NOT NULL REFERENCES accounts(id),
    amount              NUMERIC(19,4)   NOT NULL,
    currency            VARCHAR(3)      NOT NULL DEFAULT 'ZAR',
    status              VARCHAR(20)     NOT NULL DEFAULT 'PENDING',
    failure_reason      TEXT,
    reference           VARCHAR(255),
    created_at          TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    updated_at          TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    processed_at        TIMESTAMPTZ,
    CONSTRAINT chk_amount_positive CHECK (amount > 0),
    CONSTRAINT chk_different_accounts CHECK (from_account_id != to_account_id)
);

-- Audit log table (append-only, immutable)
CREATE TABLE IF NOT EXISTS audit_log (
    id              BIGSERIAL       PRIMARY KEY,
    event_type      VARCHAR(50)     NOT NULL,
    entity_type     VARCHAR(50)     NOT NULL,
    entity_id       VARCHAR(36)     NOT NULL,
    actor           VARCHAR(100),
    payload         JSONB,
    created_at      TIMESTAMPTZ     NOT NULL DEFAULT NOW()
);

-- Idempotency keys store (for fast duplicate detection)
CREATE TABLE IF NOT EXISTS idempotency_keys (
    key             VARCHAR(100)    PRIMARY KEY,
    transaction_id  VARCHAR(36),
    status          VARCHAR(20)     NOT NULL,
    response_body   TEXT,
    created_at      TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    expires_at      TIMESTAMPTZ     NOT NULL DEFAULT (NOW() + INTERVAL '24 hours')
);

-- Indices for performance
CREATE INDEX IF NOT EXISTS idx_transactions_from_account ON transactions(from_account_id);
CREATE INDEX IF NOT EXISTS idx_transactions_to_account   ON transactions(to_account_id);
CREATE INDEX IF NOT EXISTS idx_transactions_status        ON transactions(status);
CREATE INDEX IF NOT EXISTS idx_transactions_created_at    ON transactions(created_at DESC);
CREATE INDEX IF NOT EXISTS idx_audit_entity               ON audit_log(entity_type, entity_id);
CREATE INDEX IF NOT EXISTS idx_idempotency_expires        ON idempotency_keys(expires_at);

-- Trigger: auto-update updated_at
CREATE OR REPLACE FUNCTION update_updated_at()
RETURNS TRIGGER AS $$
BEGIN NEW.updated_at = NOW(); RETURN NEW; END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_accounts_updated_at
    BEFORE UPDATE ON accounts
    FOR EACH ROW EXECUTE FUNCTION update_updated_at();

CREATE TRIGGER trg_transactions_updated_at
    BEFORE UPDATE ON transactions
    FOR EACH ROW EXECUTE FUNCTION update_updated_at();

-- ─── Seed data ───────────────────────────────────────────────
INSERT INTO accounts (id, account_number, owner_name, email, balance, currency, status) VALUES
    ('acc-alice-001', 'ZA-10001-001', 'Alice Nguyen',  'alice@bfsi-demo.io',  125000.0000, 'ZAR', 'ACTIVE'),
    ('acc-bob-002',   'ZA-10001-002', 'Bob Patel',     'bob@bfsi-demo.io',     82000.0000, 'ZAR', 'ACTIVE'),
    ('acc-carol-003', 'ZA-10001-003', 'Carol Smith',   'carol@bfsi-demo.io',   50000.0000, 'ZAR', 'ACTIVE'),
    ('acc-dave-004',  'ZA-10001-004', 'Dave Okonkwo',  'dave@bfsi-demo.io',   200000.0000, 'ZAR', 'ACTIVE')
ON CONFLICT (account_number) DO NOTHING;

-- Seed audit log
INSERT INTO audit_log (event_type, entity_type, entity_id, actor, payload) VALUES
    ('ACCOUNT_CREATED', 'ACCOUNT', 'acc-alice-001', 'SYSTEM', '{"source":"seed"}'),
    ('ACCOUNT_CREATED', 'ACCOUNT', 'acc-bob-002',   'SYSTEM', '{"source":"seed"}'),
    ('ACCOUNT_CREATED', 'ACCOUNT', 'acc-carol-003', 'SYSTEM', '{"source":"seed"}'),
    ('ACCOUNT_CREATED', 'ACCOUNT', 'acc-dave-004',  'SYSTEM', '{"source":"seed"}');
