-- ============================================================================
-- VeriVault: Smart Banking Transaction & Real-Time Fraud-Shield System
-- Database Script (SQLite 3 Compatible)
-- ============================================================================

PRAGMA foreign_keys = ON;

DROP VIEW IF EXISTS v_account_analytics;
DROP VIEW IF EXISTS v_recent_flagged_transactions;
DROP TABLE IF EXISTS fraud_alerts;
DROP TABLE IF EXISTS audit_ledger;
DROP TABLE IF EXISTS transactions;
DROP TABLE IF EXISTS accounts;

CREATE TABLE accounts (
    account_number   TEXT PRIMARY KEY,
    holder_name      TEXT NOT NULL,
    email            TEXT NOT NULL UNIQUE,
    phone            TEXT NOT NULL,
    account_type     TEXT NOT NULL DEFAULT 'SAVINGS' CHECK (account_type IN ('SAVINGS', 'CURRENT', 'STUDENT')),
    pin_salt         TEXT NOT NULL,
    pin_hash         TEXT NOT NULL,
    balance          REAL NOT NULL DEFAULT 0.0 CHECK (balance >= 0.0),
    daily_limit      REAL NOT NULL DEFAULT 100000.0 CHECK (daily_limit > 0.0),
    status           TEXT NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'FROZEN', 'CLOSED')),
    created_at       TEXT NOT NULL DEFAULT (datetime('now')),
    updated_at       TEXT NOT NULL DEFAULT (datetime('now'))
);

CREATE TABLE transactions (
    tx_id            TEXT PRIMARY KEY,
    from_account     TEXT NULL,
    to_account       TEXT NULL,
    tx_type          TEXT NOT NULL CHECK (tx_type IN ('DEPOSIT', 'WITHDRAWAL', 'TRANSFER')),
    category         TEXT NOT NULL DEFAULT 'General',
    amount           REAL NOT NULL CHECK (amount > 0.0),
    description      TEXT NULL,
    risk_score       INTEGER NOT NULL DEFAULT 0 CHECK (risk_score BETWEEN 0 AND 100),
    status           TEXT NOT NULL DEFAULT 'COMPLETED' CHECK (status IN ('COMPLETED', 'FLAGGED_OTP', 'BLOCKED', 'FAILED')),
    otp_code         TEXT NULL,
    created_at       TEXT NOT NULL DEFAULT (datetime('now')),
    FOREIGN KEY (from_account) REFERENCES accounts(account_number) ON DELETE RESTRICT,
    FOREIGN KEY (to_account)   REFERENCES accounts(account_number) ON DELETE RESTRICT
);

CREATE INDEX idx_tx_from_time ON transactions (from_account, created_at DESC);
CREATE INDEX idx_tx_to_time   ON transactions (to_account, created_at DESC);
CREATE INDEX idx_tx_status    ON transactions (status);

CREATE TABLE audit_ledger (
    block_index      INTEGER PRIMARY KEY AUTOINCREMENT,
    tx_id            TEXT NOT NULL UNIQUE,
    payload_summary  TEXT NOT NULL,
    prev_hash        TEXT NOT NULL,
    curr_hash        TEXT NOT NULL,
    recorded_at      TEXT NOT NULL DEFAULT (datetime('now')),
    FOREIGN KEY (tx_id) REFERENCES transactions(tx_id) ON DELETE RESTRICT
);

CREATE TABLE fraud_alerts (
    alert_id         INTEGER PRIMARY KEY AUTOINCREMENT,
    tx_id            TEXT NOT NULL,
    account_number   TEXT NOT NULL,
    risk_score       INTEGER NOT NULL,
    triggered_rules  TEXT NOT NULL,
    action_taken     TEXT NOT NULL CHECK (action_taken IN ('MONITORED', 'OTP_CHALLENGE', 'BLOCKED', 'OTP_VERIFIED')),
    created_at       TEXT NOT NULL DEFAULT (datetime('now')),
    FOREIGN KEY (tx_id) REFERENCES transactions(tx_id) ON DELETE CASCADE,
    FOREIGN KEY (account_number) REFERENCES accounts(account_number) ON DELETE CASCADE
);

CREATE VIEW v_account_analytics AS
SELECT
    a.account_number,
    a.holder_name,
    a.account_type,
    a.balance,
    a.daily_limit,
    COALESCE(SUM(CASE WHEN t.to_account = a.account_number AND t.status = 'COMPLETED' THEN t.amount ELSE 0 END), 0.0) AS total_inflow,
    COALESCE(SUM(CASE WHEN t.from_account = a.account_number AND t.status = 'COMPLETED' THEN t.amount ELSE 0 END), 0.0) AS total_outflow,
    COUNT(DISTINCT CASE WHEN (t.from_account = a.account_number OR t.to_account = a.account_number) AND t.status = 'COMPLETED' THEN t.tx_id END) AS completed_tx_count
FROM accounts a
LEFT JOIN transactions t
    ON t.from_account = a.account_number OR t.to_account = a.account_number
GROUP BY a.account_number, a.holder_name, a.account_type, a.balance, a.daily_limit;

CREATE VIEW v_recent_flagged_transactions AS
SELECT
    f.alert_id,
    f.tx_id,
    f.account_number,
    a.holder_name,
    t.amount,
    f.risk_score,
    f.triggered_rules,
    f.action_taken,
    f.created_at
FROM fraud_alerts f
JOIN accounts a ON f.account_number = a.account_number
JOIN transactions t ON f.tx_id = t.tx_id
ORDER BY f.created_at DESC;
