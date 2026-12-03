package com.verivault.db;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;

/**
 * Manages JDBC connections for MySQL or SQLite based on environment configuration,
 * and gracefully falls back to LocalStoreRepository if no JDBC driver or DB server is present.
 */
public class DatabaseManager {
    private final String jdbcUrl;
    private final String dbUser;
    private final String dbPassword;

    public DatabaseManager(String jdbcUrl, String dbUser, String dbPassword) {
        this.jdbcUrl = jdbcUrl;
        this.dbUser = dbUser;
        this.dbPassword = dbPassword;
    }

    public Connection getConnection() throws SQLException {
        if (dbUser == null || dbUser.isEmpty()) {
            return DriverManager.getConnection(jdbcUrl);
        }
        return DriverManager.getConnection(jdbcUrl, dbUser, dbPassword);
    }

    public boolean testConnection() {
        try (Connection conn = getConnection()) {
            return conn != null && !conn.isClosed();
        } catch (SQLException e) {
            return false;
        }
    }

    /**
     * Factory that selects JdbcBankRepository when DB_MODE=mysql or DB_MODE=sqlite
     * and the JDBC driver is reachable; otherwise falls back to LocalStoreRepository.
     */
    public static BankRepository createRepository() {
        String mode = System.getenv("DB_MODE");
        if (mode == null) mode = System.getProperty("verivault.db.mode", "auto");
        mode = mode.trim().toLowerCase();

        if ("mysql".equals(mode)) {
            String url = envOrDefault("DB_URL", "jdbc:mysql://localhost:3306/verivault_bank?useSSL=false&allowPublicKeyRetrieval=true");
            String user = envOrDefault("DB_USER", "root");
            String pass = envOrDefault("DB_PASS", "");
            DatabaseManager dm = new DatabaseManager(url, user, pass);
            if (dm.testConnection()) {
                System.out.println("[DB] Connected to MySQL via JDBC: " + url);
                return new JdbcBankRepository(dm, "MySQL (JDBC)");
            }
            System.out.println("[DB] MySQL unavailable; falling back to Local File Ledger Store.");
        } else if ("sqlite".equals(mode)) {
            String url = envOrDefault("DB_URL", "jdbc:sqlite:data/verivault.db");
            DatabaseManager dm = new DatabaseManager(url, "", "");
            if (dm.testConnection()) {
                System.out.println("[DB] Connected to SQLite via JDBC: " + url);
                return new JdbcBankRepository(dm, "SQLite (JDBC)");
            }
            System.out.println("[DB] SQLite JDBC driver unavailable; falling back to Local File Ledger Store.");
        }

        System.out.println("[DB] Using Zero-Setup Local Persistent Store (data/verivault_store.tsv).");
        return new LocalStoreRepository("data/verivault_store.tsv");
    }

    private static String envOrDefault(String key, String defVal) {
        String v = System.getenv(key);
        return (v != null && !v.isEmpty()) ? v : defVal;
    }
}
