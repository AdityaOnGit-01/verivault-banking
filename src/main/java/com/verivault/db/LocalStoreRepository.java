package com.verivault.db;

import com.verivault.model.Account;
import com.verivault.model.AuditBlock;
import com.verivault.model.FraudAlert;
import com.verivault.model.Transaction;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Thread-safe, zero-dependency file-backed repository with atomic transfer semantics.
 * Automatically activates when MySQL/SQLite JDBC is not configured so the project runs
 * immediately on any machine with JDK 11+.
 */
public class LocalStoreRepository implements BankRepository {
    private final File storeFile;
    private final Map<String, Account> accounts = new LinkedHashMap<>();
    private final Map<String, Transaction> transactions = new LinkedHashMap<>();
    private final List<FraudAlert> fraudAlerts = new ArrayList<>();
    private final List<AuditBlock> auditBlocks = new ArrayList<>();
    private final AtomicLong alertSeq = new AtomicLong(1);
    private final AtomicLong blockSeq = new AtomicLong(1);

    public LocalStoreRepository(String filePath) {
        this.storeFile = (filePath != null && !filePath.isEmpty()) ? new File(filePath) : null;
        if (this.storeFile != null && this.storeFile.exists()) {
            loadFromDisk();
        }
    }

    @Override
    public String getBackendName() {
        return "Local Persistent Ledger Store (Zero-Setup Mode)";
    }

    @Override
    public synchronized void saveAccount(Account account) {
        accounts.put(account.getAccountNumber(), account);
        persistToDisk();
    }

    @Override
    public synchronized void updateAccount(Account account) {
        accounts.put(account.getAccountNumber(), account);
        persistToDisk();
    }

    @Override
    public synchronized Optional<Account> findAccountByNumber(String accountNumber) {
        return Optional.ofNullable(accounts.get(accountNumber));
    }

    @Override
    public synchronized Optional<Account> findAccountByEmail(String email) {
        if (email == null) return Optional.empty();
        for (Account a : accounts.values()) {
            if (email.equalsIgnoreCase(a.getEmail())) return Optional.of(a);
        }
        return Optional.empty();
    }

    @Override
    public synchronized List<Account> findAllAccounts() {
        return new ArrayList<>(accounts.values());
    }

    @Override
    public synchronized void saveTransaction(Transaction tx) {
        transactions.put(tx.getTxId(), tx);
        persistToDisk();
    }

    @Override
    public synchronized void updateTransaction(Transaction tx) {
        transactions.put(tx.getTxId(), tx);
        persistToDisk();
    }

    @Override
    public synchronized Optional<Transaction> findTransactionById(String txId) {
        return Optional.ofNullable(transactions.get(txId));
    }

    @Override
    public synchronized List<Transaction> findTransactionsByAccount(String accountNumber) {
        List<Transaction> list = new ArrayList<>();
        for (Transaction tx : transactions.values()) {
            if (accountNumber.equals(tx.getFromAccount()) || accountNumber.equals(tx.getToAccount())) {
                list.add(tx);
            }
        }
        Collections.reverse(list);
        return list;
    }

    @Override
    public synchronized List<Transaction> findAllTransactions() {
        List<Transaction> list = new ArrayList<>(transactions.values());
        Collections.reverse(list);
        return list;
    }

    @Override
    public synchronized void executeAtomicTransfer(Account from, Account to, double amount, Transaction tx) {
        double origFrom = from.getBalance();
        double origTo = to.getBalance();
        try {
            if (origFrom < amount) {
                throw new IllegalStateException("Insufficient balance for atomic transfer.");
            }
            from.setBalance(origFrom - amount);
            to.setBalance(origTo + amount);
            accounts.put(from.getAccountNumber(), from);
            accounts.put(to.getAccountNumber(), to);
            transactions.put(tx.getTxId(), tx);
            persistToDisk();
        } catch (RuntimeException e) {
            from.setBalance(origFrom);
            to.setBalance(origTo);
            throw e;
        }
    }

    @Override
    public synchronized void saveFraudAlert(FraudAlert alert) {
        long id = alert.getAlertId() > 0 ? alert.getAlertId() : alertSeq.getAndIncrement();
        FraudAlert stored = new FraudAlert(id, alert.getTxId(), alert.getAccountNumber(),
                alert.getRiskScore(), alert.getTriggeredRules(), alert.getActionTaken(), alert.getCreatedAt());
        fraudAlerts.add(stored);
        persistToDisk();
    }

    @Override
    public synchronized void updateFraudAlertAction(String txId, String newAction) {
        for (FraudAlert f : fraudAlerts) {
            if (f.getTxId().equals(txId)) {
                f.setActionTaken(newAction);
            }
        }
        persistToDisk();
    }

    @Override
    public synchronized List<FraudAlert> findFraudAlertsByAccount(String accountNumber) {
        List<FraudAlert> list = new ArrayList<>();
        for (FraudAlert f : fraudAlerts) {
            if (accountNumber.equals(f.getAccountNumber())) list.add(f);
        }
        Collections.reverse(list);
        return list;
    }

    @Override
    public synchronized List<FraudAlert> findAllFraudAlerts() {
        List<FraudAlert> list = new ArrayList<>(fraudAlerts);
        Collections.reverse(list);
        return list;
    }

    @Override
    public synchronized AuditBlock appendAuditBlock(String txId, String payloadSummary, String prevHash, String currHash) {
        AuditBlock block = new AuditBlock(blockSeq.getAndIncrement(), txId, payloadSummary,
                prevHash, currHash, Instant.now().toString());
        auditBlocks.add(block);
        persistToDisk();
        return block;
    }

    @Override
    public synchronized List<AuditBlock> findAllAuditBlocks() {
        return new ArrayList<>(auditBlocks);
    }

    @Override
    public synchronized Optional<AuditBlock> findLatestAuditBlock() {
        if (auditBlocks.isEmpty()) return Optional.empty();
        return Optional.of(auditBlocks.get(auditBlocks.size() - 1));
    }

    private void persistToDisk() {
        if (storeFile == null) return;
        File parent = storeFile.getParentFile();
        if (parent != null && !parent.exists()) {
            parent.mkdirs();
        }
        try (BufferedWriter bw = new BufferedWriter(new OutputStreamWriter(
                new FileOutputStream(storeFile), StandardCharsets.UTF_8))) {
            for (Account a : accounts.values()) {
                bw.write("ACC\t" + clean(a.getAccountNumber()) + "\t" + clean(a.getHolderName()) + "\t" +
                         clean(a.getEmail()) + "\t" + clean(a.getPhone()) + "\t" + clean(a.getAccountType()) + "\t" +
                         clean(a.getPinSalt()) + "\t" + clean(a.getPinHash()) + "\t" + a.getBalance() + "\t" +
                         a.getDailyLimit() + "\t" + clean(a.getStatus()) + "\t" + clean(a.getCreatedAt()));
                bw.newLine();
            }
            for (Transaction t : transactions.values()) {
                bw.write("TXN\t" + clean(t.getTxId()) + "\t" + clean(t.getFromAccount()) + "\t" +
                         clean(t.getToAccount()) + "\t" + clean(t.getTxType()) + "\t" + clean(t.getCategory()) + "\t" +
                         t.getAmount() + "\t" + clean(t.getDescription()) + "\t" + t.getRiskScore() + "\t" +
                         clean(t.getStatus()) + "\t" + clean(t.getOtpCode()) + "\t" + clean(t.getCreatedAt()));
                bw.newLine();
            }
            for (FraudAlert f : fraudAlerts) {
                bw.write("FRD\t" + f.getAlertId() + "\t" + clean(f.getTxId()) + "\t" + clean(f.getAccountNumber()) + "\t" +
                         f.getRiskScore() + "\t" + clean(f.getTriggeredRules()) + "\t" +
                         clean(f.getActionTaken()) + "\t" + clean(f.getCreatedAt()));
                bw.newLine();
            }
            for (AuditBlock b : auditBlocks) {
                bw.write("BLK\t" + b.getBlockIndex() + "\t" + clean(b.getTxId()) + "\t" +
                         clean(b.getPayloadSummary()) + "\t" + clean(b.getPrevHash()) + "\t" +
                         clean(b.getCurrHash()) + "\t" + clean(b.getRecordedAt()));
                bw.newLine();
            }
        } catch (IOException e) {
            System.err.println("[WARN] Unable to persist store to disk: " + e.getMessage());
        }
    }

    private void loadFromDisk() {
        try (BufferedReader br = new BufferedReader(new InputStreamReader(
                new FileInputStream(storeFile), StandardCharsets.UTF_8))) {
            String line;
            while ((line = br.readLine()) != null) {
                String[] p = line.split("\t", -1);
                if (p.length < 2) continue;
                switch (p[0]) {
                    case "ACC":
                        if (p.length >= 12) {
                            Account a = new Account(p[1], p[2], p[3], p[4], p[5], p[6], p[7],
                                    Double.parseDouble(p[8]), Double.parseDouble(p[9]), p[10], p[11]);
                            accounts.put(a.getAccountNumber(), a);
                        }
                        break;
                    case "TXN":
                        if (p.length >= 12) {
                            Transaction t = new Transaction(p[1], emptyToNull(p[2]), emptyToNull(p[3]),
                                    p[4], p[5], Double.parseDouble(p[6]), p[7], Integer.parseInt(p[8]),
                                    p[9], emptyToNull(p[10]), p[11]);
                            transactions.put(t.getTxId(), t);
                        }
                        break;
                    case "FRD":
                        if (p.length >= 8) {
                            long id = Long.parseLong(p[1]);
                            alertSeq.set(Math.max(alertSeq.get(), id + 1));
                            fraudAlerts.add(new FraudAlert(id, p[2], p[3], Integer.parseInt(p[4]), p[5], p[6], p[7]));
                        }
                        break;
                    case "BLK":
                        if (p.length >= 7) {
                            long idx = Long.parseLong(p[1]);
                            blockSeq.set(Math.max(blockSeq.get(), idx + 1));
                            auditBlocks.add(new AuditBlock(idx, p[2], p[3], p[4], p[5], p[6]));
                        }
                        break;
                    default:
                        break;
                }
            }
        } catch (Exception e) {
            System.err.println("[WARN] Could not load persisted store: " + e.getMessage());
        }
    }

    private String clean(String s) {
        if (s == null) return "";
        return s.replace("\t", " ").replace("\n", " ").replace("\r", " ");
    }

    private String emptyToNull(String s) {
        return (s == null || s.isEmpty()) ? null : s;
    }
}
