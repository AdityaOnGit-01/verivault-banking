-- ============================================================================
-- VeriVault: Smart Banking Transaction & Real-Time Fraud-Shield System
-- Database Script (MySQL 8.0+ Compatible)
-- Authors: Aman Sangal (1024170331), Aditya Sharma (1024170332), Sahil Sharma (1024170333)
-- ============================================================================

CREATE DATABASE IF NOT EXISTS verivault_bank
    CHARACTER SET utf8mb4
    COLLATE utf8mb4_unicode_ci;

USE verivault_bank;

-- Clean slate for repeatable lab setup
DROP VIEW IF EXISTS v_account_analytics;
DROP VIEW IF EXISTS v_recent_flagged_transactions;
DROP TABLE IF EXISTS fraud_alerts;
DROP TABLE IF EXISTS audit_ledger;
DROP TABLE IF EXISTS transactions;
DROP TABLE IF EXISTS accounts;

-- ----------------------------------------------------------------------------
-- 1. ACCOUNTS TABLE (3NF)
-- Stores customer profiles, hashed PIN credentials, balances, and daily limits.
-- ----------------------------------------------------------------------------
CREATE TABLE accounts (
    account_number   VARCHAR(16)    PRIMARY KEY,
    holder_name      VARCHAR(100)   NOT NULL,
    email            VARCHAR(120)   NOT NULL UNIQUE,
    phone            VARCHAR(20)    NOT NULL,
    account_type     ENUM('SAVINGS', 'CURRENT', 'STUDENT') NOT NULL DEFAULT 'SAVINGS',
    pin_salt         VARCHAR(32)    NOT NULL,
    pin_hash         VARCHAR(64)    NOT NULL,
    balance          DECIMAL(14, 2) NOT NULL DEFAULT 0.00 CHECK (balance >= 0.00),
    daily_limit      DECIMAL(12, 2) NOT NULL DEFAULT 100000.00 CHECK (daily_limit > 0.00),
    status           ENUM('ACTIVE', 'FROZEN', 'CLOSED') NOT NULL DEFAULT 'ACTIVE',
    created_at       TIMESTAMP      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at       TIMESTAMP      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP
);

-- ----------------------------------------------------------------------------
-- 2. TRANSACTIONS TABLE
-- Records every deposit, withdrawal, and atomic transfer with risk score.
-- ----------------------------------------------------------------------------
CREATE TABLE transactions (
    tx_id            VARCHAR(24)    PRIMARY KEY,
    from_account     VARCHAR(16)    NULL,
    to_account       VARCHAR(16)    NULL,
    tx_type          ENUM('DEPOSIT', 'WITHDRAWAL', 'TRANSFER') NOT NULL,
    category         VARCHAR(40)    NOT NULL DEFAULT 'General',
    amount           DECIMAL(14, 2) NOT NULL CHECK (amount > 0.00),
    description      VARCHAR(255)   NULL,
    risk_score       INT            NOT NULL DEFAULT 0 CHECK (risk_score BETWEEN 0 AND 100),
    status           ENUM('COMPLETED', 'FLAGGED_OTP', 'BLOCKED', 'FAILED') NOT NULL DEFAULT 'COMPLETED',
    otp_code         VARCHAR(6)     NULL,
    created_at       TIMESTAMP      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_tx_from FOREIGN KEY (from_account) REFERENCES accounts(account_number) ON DELETE RESTRICT,
    CONSTRAINT fk_tx_to   FOREIGN KEY (to_account)   REFERENCES accounts(account_number) ON DELETE RESTRICT
);

CREATE INDEX idx_tx_from_time ON transactions (from_account, created_at DESC);
CREATE INDEX idx_tx_to_time   ON transactions (to_account, created_at DESC);
CREATE INDEX idx_tx_status    ON transactions (status);

-- ----------------------------------------------------------------------------
-- 3. AUDIT_LEDGER TABLE (NOVELTY: SHA-256 HASH-CHAINED TAMPER-EVIDENT LEDGER)
-- Links every settled transaction cryptographically to the previous entry.
-- ----------------------------------------------------------------------------
CREATE TABLE audit_ledger (
    block_index      BIGINT         AUTO_INCREMENT PRIMARY KEY,
    tx_id            VARCHAR(24)    NOT NULL UNIQUE,
    payload_summary  VARCHAR(512)   NOT NULL,
    prev_hash        VARCHAR(64)    NOT NULL,
    curr_hash        VARCHAR(64)    NOT NULL,
    recorded_at      TIMESTAMP      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_ledger_tx FOREIGN KEY (tx_id) REFERENCES transactions(tx_id) ON DELETE RESTRICT
);

-- ----------------------------------------------------------------------------
-- 4. FRAUD_ALERTS TABLE (NOVELTY: RULE-BASED REAL-TIME RISK SCORING LOG)
-- Captures triggered heuristics whenever a transaction scores >= 30.
-- ----------------------------------------------------------------------------
CREATE TABLE fraud_alerts (
    alert_id         BIGINT         AUTO_INCREMENT PRIMARY KEY,
    tx_id            VARCHAR(24)    NOT NULL,
    account_number   VARCHAR(16)    NOT NULL,
    risk_score       INT            NOT NULL,
    triggered_rules  VARCHAR(255)   NOT NULL,
    action_taken     ENUM('MONITORED', 'OTP_CHALLENGE', 'BLOCKED', 'OTP_VERIFIED') NOT NULL,
    created_at       TIMESTAMP      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_alert_tx  FOREIGN KEY (tx_id) REFERENCES transactions(tx_id) ON DELETE CASCADE,
    CONSTRAINT fk_alert_acc FOREIGN KEY (account_number) REFERENCES accounts(account_number) ON DELETE CASCADE
);

-- ----------------------------------------------------------------------------
-- 5. ANALYTICAL VIEWS
-- ----------------------------------------------------------------------------
CREATE VIEW v_account_analytics AS
SELECT
    a.account_number,
    a.holder_name,
    a.account_type,
    a.balance,
    a.daily_limit,
    COALESCE(SUM(CASE WHEN t.to_account = a.account_number AND t.status = 'COMPLETED' THEN t.amount ELSE 0 END), 0.00) AS total_inflow,
    COALESCE(SUM(CASE WHEN t.from_account = a.account_number AND t.status = 'COMPLETED' THEN t.amount ELSE 0 END), 0.00) AS total_outflow,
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

-- ----------------------------------------------------------------------------
-- 6. SEED DATA (Demo Accounts — Default PIN for all demo accounts is 1234)
-- SHA-256("verivault_salt_01:1234") = precomputed deterministically by SecurityUtil
-- Note: The Java app auto-seeds valid salted SHA-256 hashes on startup if empty.
-- ----------------------------------------------------------------------------
INSERT INTO accounts (account_number, holder_name, email, phone, account_type, pin_salt, pin_hash, balance, daily_limit, status)
VALUES
('VV10010001', 'Aman Sangal',   'aman.sangal@thapar.edu',   '9876501001', 'SAVINGS', 'VV_SALT_001', '8f5f3c8e74e47e6369b53d100a08d0780723476c3f62362a84b7a3871c36e82b', 85000.00, 100000.00, 'ACTIVE'),
('VV10010002', 'Aditya Sharma', 'aditya.sharma@thapar.edu', '9876501002', 'SAVINGS', 'VV_SALT_002', '5d4026b032b0030b892b28b92f3430037f2a8825a7033b8685c24739a003497c', 125000.00, 150000.00, 'ACTIVE'),
('VV10010003', 'Sahil Sharma',  'sahil.sharma@thapar.edu',  '9876501003', 'CURRENT', 'VV_SALT_003', '0e6a32a3e8969e3545303c1b5f9c026853c59d409d387b6511c48660c4c271bc', 64500.00, 100000.00, 'ACTIVE');
