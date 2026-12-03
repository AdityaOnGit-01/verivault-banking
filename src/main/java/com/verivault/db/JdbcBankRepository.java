package com.verivault.db;

import com.verivault.model.Account;
import com.verivault.model.AuditBlock;
import com.verivault.model.FraudAlert;
import com.verivault.model.Transaction;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * JDBC implementation of BankRepository using parameterized PreparedStatements
 * (preventing SQL injection) and explicit ACID transactions for fund transfers.
 */
public class JdbcBankRepository implements BankRepository {
    private final DatabaseManager dbManager;
    private final String backendName;

    public JdbcBankRepository(DatabaseManager dbManager, String backendName) {
        this.dbManager = dbManager;
        this.backendName = backendName;
    }

    @Override
    public String getBackendName() {
        return backendName;
    }

    @Override
    public void saveAccount(Account a) {
        String sql = "INSERT INTO accounts (account_number, holder_name, email, phone, account_type, " +
                     "pin_salt, pin_hash, balance, daily_limit, status) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";
        try (Connection conn = dbManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, a.getAccountNumber());
            ps.setString(2, a.getHolderName());
            ps.setString(3, a.getEmail());
            ps.setString(4, a.getPhone());
            ps.setString(5, a.getAccountType());
            ps.setString(6, a.getPinSalt());
            ps.setString(7, a.getPinHash());
            ps.setDouble(8, a.getBalance());
            ps.setDouble(9, a.getDailyLimit());
            ps.setString(10, a.getStatus());
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new RuntimeException("Failed to save account: " + e.getMessage(), e);
        }
    }

    @Override
    public void updateAccount(Account a) {
        String sql = "UPDATE accounts SET holder_name=?, email=?, phone=?, account_type=?, " +
                     "balance=?, daily_limit=?, status=? WHERE account_number=?";
        try (Connection conn = dbManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, a.getHolderName());
            ps.setString(2, a.getEmail());
            ps.setString(3, a.getPhone());
            ps.setString(4, a.getAccountType());
            ps.setDouble(5, a.getBalance());
            ps.setDouble(6, a.getDailyLimit());
            ps.setString(7, a.getStatus());
            ps.setString(8, a.getAccountNumber());
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new RuntimeException("Failed to update account: " + e.getMessage(), e);
        }
    }

    @Override
    public Optional<Account> findAccountByNumber(String accountNumber) {
        String sql = "SELECT * FROM accounts WHERE account_number = ?";
        try (Connection conn = dbManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, accountNumber);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) return Optional.of(mapAccount(rs));
            }
        } catch (SQLException e) {
            throw new RuntimeException("Failed to find account: " + e.getMessage(), e);
        }
        return Optional.empty();
    }

    @Override
    public Optional<Account> findAccountByEmail(String email) {
        String sql = "SELECT * FROM accounts WHERE LOWER(email) = LOWER(?)";
        try (Connection conn = dbManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, email);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) return Optional.of(mapAccount(rs));
            }
        } catch (SQLException e) {
            throw new RuntimeException("Failed to find account by email: " + e.getMessage(), e);
        }
        return Optional.empty();
    }

    @Override
    public List<Account> findAllAccounts() {
        List<Account> list = new ArrayList<>();
        String sql = "SELECT * FROM accounts ORDER BY account_number ASC";
        try (Connection conn = dbManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) list.add(mapAccount(rs));
        } catch (SQLException e) {
            throw new RuntimeException("Failed to list accounts: " + e.getMessage(), e);
        }
        return list;
    }

    @Override
    public void saveTransaction(Transaction tx) {
        String sql = "INSERT INTO transactions (tx_id, from_account, to_account, tx_type, category, " +
                     "amount, description, risk_score, status, otp_code) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";
        try (Connection conn = dbManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            bindTransaction(ps, tx);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new RuntimeException("Failed to save transaction: " + e.getMessage(), e);
        }
    }

    @Override
    public void updateTransaction(Transaction tx) {
        String sql = "UPDATE transactions SET status=?, risk_score=?, otp_code=? WHERE tx_id=?";
        try (Connection conn = dbManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, tx.getStatus());
            ps.setInt(2, tx.getRiskScore());
            ps.setString(3, tx.getOtpCode());
            ps.setString(4, tx.getTxId());
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new RuntimeException("Failed to update transaction: " + e.getMessage(), e);
        }
    }

    @Override
    public Optional<Transaction> findTransactionById(String txId) {
        String sql = "SELECT * FROM transactions WHERE tx_id = ?";
        try (Connection conn = dbManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, txId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) return Optional.of(mapTransaction(rs));
            }
        } catch (SQLException e) {
            throw new RuntimeException("Failed to find transaction: " + e.getMessage(), e);
        }
        return Optional.empty();
    }

    @Override
    public List<Transaction> findTransactionsByAccount(String accountNumber) {
        List<Transaction> list = new ArrayList<>();
        String sql = "SELECT * FROM transactions WHERE from_account=? OR to_account=? ORDER BY created_at DESC";
        try (Connection conn = dbManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, accountNumber);
            ps.setString(2, accountNumber);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) list.add(mapTransaction(rs));
            }
        } catch (SQLException e) {
            throw new RuntimeException("Failed to query transactions: " + e.getMessage(), e);
        }
        return list;
    }

    @Override
    public List<Transaction> findAllTransactions() {
        List<Transaction> list = new ArrayList<>();
        String sql = "SELECT * FROM transactions ORDER BY created_at DESC";
        try (Connection conn = dbManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) list.add(mapTransaction(rs));
        } catch (SQLException e) {
            throw new RuntimeException("Failed to list transactions: " + e.getMessage(), e);
        }
        return list;
    }

    @Override
    public void executeAtomicTransfer(Account from, Account to, double amount, Transaction tx) {
        Connection conn = null;
        try {
            conn = dbManager.getConnection();
            conn.setAutoCommit(false);

            try (PreparedStatement debit = conn.prepareStatement(
                    "UPDATE accounts SET balance = balance - ? WHERE account_number = ? AND balance >= ?")) {
                debit.setDouble(1, amount);
                debit.setString(2, from.getAccountNumber());
                debit.setDouble(3, amount);
                int updated = debit.executeUpdate();
                if (updated != 1) {
                    throw new IllegalStateException("Insufficient funds during atomic debit.");
                }
            }

            try (PreparedStatement credit = conn.prepareStatement(
                    "UPDATE accounts SET balance = balance + ? WHERE account_number = ?")) {
                credit.setDouble(1, amount);
                credit.setString(2, to.getAccountNumber());
                int updated = credit.executeUpdate();
                if (updated != 1) {
                    throw new IllegalStateException("Destination account not found during atomic credit.");
                }
            }

            if (findTransactionById(tx.getTxId()).isPresent()) {
                try (PreparedStatement upd = conn.prepareStatement(
                        "UPDATE transactions SET status=?, otp_code=? WHERE tx_id=?")) {
                    upd.setString(1, tx.getStatus());
                    upd.setString(2, tx.getOtpCode());
                    upd.setString(3, tx.getTxId());
                    upd.executeUpdate();
                }
            } else {
                try (PreparedStatement ins = conn.prepareStatement(
                        "INSERT INTO transactions (tx_id, from_account, to_account, tx_type, category, " +
                        "amount, description, risk_score, status, otp_code) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)")) {
                    bindTransaction(ins, tx);
                    ins.executeUpdate();
                }
            }

            conn.commit();
            from.setBalance(from.getBalance() - amount);
            to.setBalance(to.getBalance() + amount);
        } catch (Exception e) {
            if (conn != null) {
                try { conn.rollback(); } catch (SQLException ignored) {}
            }
            throw new RuntimeException("Atomic transfer rolled back: " + e.getMessage(), e);
        } finally {
            if (conn != null) {
                try {
                    conn.setAutoCommit(true);
                    conn.close();
                } catch (SQLException ignored) {}
            }
        }
    }

    @Override
    public void saveFraudAlert(FraudAlert alert) {
        String sql = "INSERT INTO fraud_alerts (tx_id, account_number, risk_score, triggered_rules, action_taken) " +
                     "VALUES (?, ?, ?, ?, ?)";
        try (Connection conn = dbManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, alert.getTxId());
            ps.setString(2, alert.getAccountNumber());
            ps.setInt(3, alert.getRiskScore());
            ps.setString(4, alert.getTriggeredRules());
            ps.setString(5, alert.getActionTaken());
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new RuntimeException("Failed to save fraud alert: " + e.getMessage(), e);
        }
    }

    @Override
    public void updateFraudAlertAction(String txId, String newAction) {
        String sql = "UPDATE fraud_alerts SET action_taken=? WHERE tx_id=?";
        try (Connection conn = dbManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, newAction);
            ps.setString(2, txId);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new RuntimeException("Failed to update fraud alert: " + e.getMessage(), e);
        }
    }

    @Override
    public List<FraudAlert> findFraudAlertsByAccount(String accountNumber) {
        List<FraudAlert> list = new ArrayList<>();
        String sql = "SELECT * FROM fraud_alerts WHERE account_number=? ORDER BY created_at DESC";
        try (Connection conn = dbManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, accountNumber);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) list.add(mapAlert(rs));
            }
        } catch (SQLException e) {
            throw new RuntimeException("Failed to list fraud alerts: " + e.getMessage(), e);
        }
        return list;
    }

    @Override
    public List<FraudAlert> findAllFraudAlerts() {
        List<FraudAlert> list = new ArrayList<>();
        String sql = "SELECT * FROM fraud_alerts ORDER BY created_at DESC";
        try (Connection conn = dbManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) list.add(mapAlert(rs));
        } catch (SQLException e) {
            throw new RuntimeException("Failed to list fraud alerts: " + e.getMessage(), e);
        }
        return list;
    }

    @Override
    public AuditBlock appendAuditBlock(String txId, String payloadSummary, String prevHash, String currHash) {
        String sql = "INSERT INTO audit_ledger (tx_id, payload_summary, prev_hash, curr_hash) VALUES (?, ?, ?, ?)";
        try (Connection conn = dbManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, txId);
            ps.setString(2, payloadSummary);
            ps.setString(3, prevHash);
            ps.setString(4, currHash);
            ps.executeUpdate();
            long id = 0;
            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) id = keys.getLong(1);
            }
            return new AuditBlock(id, txId, payloadSummary, prevHash, currHash, Instant.now().toString());
        } catch (SQLException e) {
            throw new RuntimeException("Failed to append audit block: " + e.getMessage(), e);
        }
    }

    @Override
    public List<AuditBlock> findAllAuditBlocks() {
        List<AuditBlock> list = new ArrayList<>();
        String sql = "SELECT * FROM audit_ledger ORDER BY block_index ASC";
        try (Connection conn = dbManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) list.add(mapBlock(rs));
        } catch (SQLException e) {
            throw new RuntimeException("Failed to read audit ledger: " + e.getMessage(), e);
        }
        return list;
    }

    @Override
    public Optional<AuditBlock> findLatestAuditBlock() {
        String sql = "SELECT * FROM audit_ledger ORDER BY block_index DESC LIMIT 1";
        try (Connection conn = dbManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            if (rs.next()) return Optional.of(mapBlock(rs));
        } catch (SQLException e) {
            throw new RuntimeException("Failed to fetch latest audit block: " + e.getMessage(), e);
        }
        return Optional.empty();
    }

    private void bindTransaction(PreparedStatement ps, Transaction tx) throws SQLException {
        ps.setString(1, tx.getTxId());
        ps.setString(2, tx.getFromAccount());
        ps.setString(3, tx.getToAccount());
        ps.setString(4, tx.getTxType());
        ps.setString(5, tx.getCategory());
        ps.setDouble(6, tx.getAmount());
        ps.setString(7, tx.getDescription());
        ps.setInt(8, tx.getRiskScore());
        ps.setString(9, tx.getStatus());
        ps.setString(10, tx.getOtpCode());
    }

    private Account mapAccount(ResultSet rs) throws SQLException {
        return new Account(
                rs.getString("account_number"),
                rs.getString("holder_name"),
                rs.getString("email"),
                rs.getString("phone"),
                rs.getString("account_type"),
                rs.getString("pin_salt"),
                rs.getString("pin_hash"),
                rs.getDouble("balance"),
                rs.getDouble("daily_limit"),
                rs.getString("status"),
                rs.getString("created_at")
        );
    }

    private Transaction mapTransaction(ResultSet rs) throws SQLException {
        return new Transaction(
                rs.getString("tx_id"),
                rs.getString("from_account"),
                rs.getString("to_account"),
                rs.getString("tx_type"),
                rs.getString("category"),
                rs.getDouble("amount"),
                rs.getString("description"),
                rs.getInt("risk_score"),
                rs.getString("status"),
                rs.getString("otp_code"),
                rs.getString("created_at")
        );
    }

    private FraudAlert mapAlert(ResultSet rs) throws SQLException {
        return new FraudAlert(
                rs.getLong("alert_id"),
                rs.getString("tx_id"),
                rs.getString("account_number"),
                rs.getInt("risk_score"),
                rs.getString("triggered_rules"),
                rs.getString("action_taken"),
                rs.getString("created_at")
        );
    }

    private AuditBlock mapBlock(ResultSet rs) throws SQLException {
        return new AuditBlock(
                rs.getLong("block_index"),
                rs.getString("tx_id"),
                rs.getString("payload_summary"),
                rs.getString("prev_hash"),
                rs.getString("curr_hash"),
                rs.getString("recorded_at")
        );
    }
}
