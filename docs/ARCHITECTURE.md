# VeriVault — System Architecture & Technical Documentation

## 1. Layered Architecture
VeriVault follows a clean 4-tier modular Java architecture:
1. **Presentation Tier (`web/`)**: Single-page responsive HTML5/CSS3/Vanilla JS banking portal served directly by the embedded Java HTTP server (`http://localhost:8080`). Zero external CDN dependencies ensure reliable offline execution in college labs.
2. **API Gateway Tier (`com.verivault.api.VeriVaultServer`)**: Multi-threaded `com.sun.net.httpserver.HttpServer` (8-thread pool) exposing 15 JSON REST endpoints with Bearer token authentication and CORS headers.
3. **Business & Novelty Service Tier (`com.verivault.service.*`)**:
   - `AccountService`: Account onboarding, salted SHA-256 PIN hashing, session token lifecycle, daily limit management.
   - `TransactionService`: Deposits, withdrawals, atomic ACID transfers, daily spending limit validation, OTP settlement, and category spend analytics.
   - `FraudDetectionEngine`: 4-rule real-time risk scorer (Velocity Burst, High-Value Deviation, Rapid Balance Drain, Off-Hours Activity).
   - `AuditChainService`: SHA-256 cryptographic hash-chaining across all settled transactions.
4. **Persistence Tier (`com.verivault.db.*`)**:
   - `BankRepository` interface decoupling services from storage details.
   - `JdbcBankRepository`: Parameterized `PreparedStatement` queries with explicit `setAutoCommit(false)` / `commit()` / `rollback()` atomic transfers for MySQL 8 and SQLite 3.
   - `LocalStoreRepository`: Zero-setup thread-safe TSV persistent ledger fallback with identical atomic rollback guarantees.

## 2. Database Schema (3NF)
- `accounts` (`account_number` PK, `email` UNIQUE, `pin_salt`, `pin_hash`, `balance >= 0`, `daily_limit > 0`, `status`)
- `transactions` (`tx_id` PK, `from_account` FK, `to_account` FK, `tx_type`, `category`, `amount > 0`, `risk_score`, `status`, `otp_code`, `created_at`)
- `audit_ledger` (`block_index` PK, `tx_id` UNIQUE FK, `payload_summary`, `prev_hash`, `curr_hash`, `recorded_at`)
- `fraud_alerts` (`alert_id` PK, `tx_id` FK, `account_number` FK, `risk_score`, `triggered_rules`, `action_taken`, `created_at`)
- Analytical Views: `v_account_analytics`, `v_recent_flagged_transactions`.

## 3. REST API Endpoints
| Method | Endpoint | Auth | Purpose |
| :--- | :--- | :--- | :--- |
| GET | `/api/health` | No | Server health & active DB backend |
| POST | `/api/register` | No | Register new customer account |
| POST | `/api/login` | No | Authenticate with PIN & issue Bearer token |
| POST | `/api/logout` | Yes | Invalidate session token |
| GET | `/api/me` | Yes | Fetch logged-in account profile |
| GET | `/api/accounts` | No | List active accounts for transfer directory |
| POST | `/api/deposit` | Yes | Deposit funds & seal SHA-256 audit block |
| POST | `/api/withdraw` | Yes | Risk-scored withdrawal (Approve / OTP / Block) |
| POST | `/api/transfer` | Yes | Risk-scored atomic ACID fund transfer |
| POST | `/api/verify-otp` | Yes | Verify 6-digit OTP and settle held transaction |
| GET | `/api/transactions` | Yes | Account transaction history |
| GET | `/api/fraud-alerts` | Yes | Account Fraud-Shield alert log |
| GET | `/api/analytics` | Yes | Balance, daily limit usage, inflow/outflow, category spend |
| GET | `/api/ledger` | No | Verify & return full SHA-256 hash-chained audit ledger |
| POST | `/api/limit` | Yes | Update daily outgoing spending limit |
