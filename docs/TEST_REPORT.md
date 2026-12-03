# VeriVault — Testing & Validation Report

All 10 core functional, security, ACID rollback, Fraud-Shield, and cryptographic audit tests are automated in `src/test/java/com/verivault/BankingTestSuite.java` and execute automatically on every launch via `run.sh` / `run.bat`.

| Test ID | Scenario | Expected Behavior | Status |
| :--- | :--- | :--- | :--- |
| TC-01 | Account Registration & Salted SHA-256 PIN Login | New account created, PIN salted & hashed, session token issued | Automated (`BankingTestSuite`) |
| TC-02 | Invalid PIN Authentication Rejected | `IllegalArgumentException` thrown; no session token issued | Automated (`BankingTestSuite`) |
| TC-03 | Deposit Credits Balance & Seals Audit Block | Balance increments accurately; SHA-256 block appended | Automated (`BankingTestSuite`) |
| TC-04 | Normal Withdrawal Debits Balance Safely | Balance decrements accurately; status `COMPLETED` | Automated (`BankingTestSuite`) |
| TC-05 | Atomic Transfer Debits Source & Credits Destination | Source debited and recipient credited atomically | Automated (`BankingTestSuite`) |
| TC-06 | Insufficient Balance & Self-Transfer Rejected | Exception thrown; balances remain unchanged (rollback verified) | Automated (`BankingTestSuite`) |
| TC-07 | Fraud-Shield Flags High-Value Rapid Drain for OTP | Status set to `FLAGGED_OTP`; valid 6-digit OTP settles atomically | Automated (`BankingTestSuite`) |
| TC-08 | Fraud-Shield Velocity Burst + High Value Auto-Blocks | Risk score ≥ 85 sets status `BLOCKED`; no funds moved | Automated (`BankingTestSuite`) |
| TC-09 | Daily Spending Limit Guard Enforced | Debit exceeding daily cap is rejected before balance change | Automated (`BankingTestSuite`) |
| TC-10 | SHA-256 Hash-Chained Audit Ledger Verification | Recomputed chain matches stored digests with zero breaks | Automated (`BankingTestSuite`) |
