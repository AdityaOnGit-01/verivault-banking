# VeriVault — Smart Banking Transaction & Real-Time Fraud-Shield System

**Team Members (Thapar Institute of Engineering & Technology):**
- **Aman Sangal** — Roll No: `1024170331` (Lead Backend Architect & Core Transaction Engine)
- **Aditya Sharma** — Roll No: `1024170332` (Database Integration, Fraud-Shield Novelty & Audit Ledger Lead)
- **Sahil Sharma** — Roll No: `1024170333` (Frontend Developer, REST API Gateway & Demo Experience Lead)

---

## Key Features & Novelty
1. **Real-Time Fraud-Shield Engine (`FraudDetectionEngine.java`)**: Scores every outgoing debit (`0–100`) across 4 deterministic heuristics (Velocity Burst, High-Value Deviation, Rapid Balance Drain ≥ 80%, Off-Hours Activity). Transactions scoring `55–84` trigger a **6-digit OTP Hold**; scores `≥ 85` are **auto-blocked**.
2. **Tamper-Evident SHA-256 Hash-Chained Audit Ledger (`AuditChainService.java`)**: Links every completed transaction cryptographically (`curr_hash = SHA256(prev_hash | payload)`) with one-click integrity verification from the web UI.
3. **Atomic ACID Fund Transfers & Spend Analytics (`TransactionService.java`)**: Enforces atomic debit + credit with explicit SQL rollback in JDBC mode, daily spending limits, category analytics, and CSV statement export.
4. **Dual-Mode Persistence (`DatabaseManager.java`)**: Connects via standard JDBC (`PreparedStatement`) to **MySQL 8** or **SQLite 3**, and automatically falls back to a zero-setup local persistent ledger (`data/verivault_store.tsv`) so the demo runs reliably on any lab machine with JDK 11+.

---

## How to Run the Project & Live Frontend (30 Seconds)

### Prerequisites
- **Java JDK 11, 17, or 21** installed (`javac -version` and `java -version` working in terminal/CMD).

### Option A: One-Click Launch (Recommended for Lab Demo)
- **Windows**: Double-click `run.bat` (or run `run.bat` in Command Prompt inside the extracted folder).
- **macOS / Linux**: Open Terminal in the extracted folder and run:
  ```bash
  chmod +x run.sh
  ./run.sh
  ```
This automatically compiles all Java classes, executes the 10-case `BankingTestSuite`, and starts the embedded Java server on **`http://localhost:8080`**.

### Option B: Manual Terminal Commands
```bash
mkdir -p out
javac -d out src/main/java/com/verivault/model/*.java \
             src/main/java/com/verivault/util/*.java \
             src/main/java/com/verivault/db/*.java \
             src/main/java/com/verivault/service/*.java \
             src/main/java/com/verivault/api/*.java \
             src/main/java/com/verivault/Main.java
java -cp out com.verivault.Main
```

### Viewing the Working Frontend
1. Open Chrome, Edge, or Firefox and go to **`http://localhost:8080`**.
2. Click any demo account chip (**Aman `VV10010001`**, **Aditya `VV10010002`**, or **Sahil `VV10010003`**) — default PIN is **`1234`**.
3. Demo live deposits, atomic transfers, high-value OTP Fraud-Shield challenges (e.g., transfer `₹70,000` from Aman's account), Spend Analytics, and **Verify Ledger Integrity**!

---

## Connecting MySQL or SQLite via JDBC (Optional)
1. Run `database/schema.sql` in MySQL Workbench / CLI (or `database/schema_sqlite.sql` in SQLite).
2. Place `mysql-connector-j-*.jar` (or `sqlite-jdbc-*.jar`) into a `lib/` folder inside the project root.
3. Set environment variables before running:
   ```bash
   export DB_MODE=mysql
   export DB_URL="jdbc:mysql://localhost:3306/verivault_bank?useSSL=false&allowPublicKeyRetrieval=true"
   export DB_USER=root
   export DB_PASS=your_password
   ./run.sh
   ```
