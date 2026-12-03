package com.verivault.service;

import com.verivault.db.BankRepository;
import com.verivault.model.Account;
import com.verivault.model.FraudAlert;
import com.verivault.model.Transaction;
import com.verivault.util.SecurityUtil;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Core Banking Transaction Engine supporting deposits, withdrawals, deadlock-free atomic transfers,
 * daily spending limits, Fraud-Shield risk checks, OTP challenge verification, and spend analytics.
 */
public class TransactionService {
    private final BankRepository repository;
    private final FraudDetectionEngine fraudEngine;
    private final AuditChainService auditChain;

    public TransactionService(BankRepository repository,
                              FraudDetectionEngine fraudEngine,
                              AuditChainService auditChain) {
        this.repository = repository;
        this.fraudEngine = fraudEngine;
        this.auditChain = auditChain;
    }

    public static class TransactionOutcome {
        private final Transaction transaction;
        private final String message;
        private final String triggeredRules;

        public TransactionOutcome(Transaction transaction, String message, String triggeredRules) {
            this.transaction = transaction;
            this.message = message;
            this.triggeredRules = triggeredRules;
        }

        public Transaction getTransaction() { return transaction; }
        public String getMessage() { return message; }
        public String getTriggeredRules() { return triggeredRules; }
    }

    public synchronized TransactionOutcome deposit(String accountNumber, double amount,
                                                   String category, String description) {
        validatePositiveAmount(amount);
        Account acc = requireActiveAccount(accountNumber);

        acc.setBalance(acc.getBalance() + amount);
        repository.updateAccount(acc);

        Transaction tx = new Transaction(
                SecurityUtil.generateTxId(), null, accountNumber, "DEPOSIT",
                category, amount, description, 0, "COMPLETED", null, Instant.now().toString());
        repository.saveTransaction(tx);
        auditChain.recordTransaction(tx);

        return new TransactionOutcome(tx, "Deposit completed and sealed in SHA-256 audit ledger.", "NONE");
    }

    public synchronized TransactionOutcome withdraw(String accountNumber, double amount,
                                                    String category, String description) {
        validatePositiveAmount(amount);
        Account acc = requireActiveAccount(accountNumber);
        checkBalanceAndDailyLimit(acc, amount);

        List<Transaction> history = repository.findTransactionsByAccount(accountNumber);
        FraudDetectionEngine.RiskAssessment risk = fraudEngine.evaluate(acc, amount, history);
        String txId = SecurityUtil.generateTxId();

        if ("BLOCK".equals(risk.getDecision())) {
            Transaction tx = new Transaction(txId, accountNumber, null, "WITHDRAWAL", category,
                    amount, description, risk.getScore(), "BLOCKED", null, Instant.now().toString());
            repository.saveTransaction(tx);
            repository.saveFraudAlert(new FraudAlert(0, txId, accountNumber, risk.getScore(),
                    risk.getRulesSummary(), "BLOCKED", Instant.now().toString()));
            return new TransactionOutcome(tx,
                    "Withdrawal BLOCKED by Fraud-Shield (Risk Score: " + risk.getScore() + "/100).",
                    risk.getRulesSummary());
        }

        if ("OTP_CHALLENGE".equals(risk.getDecision())) {
            String otp = SecurityUtil.generateOtp();
            Transaction tx = new Transaction(txId, accountNumber, null, "WITHDRAWAL", category,
                    amount, description, risk.getScore(), "FLAGGED_OTP", otp, Instant.now().toString());
            repository.saveTransaction(tx);
            repository.saveFraudAlert(new FraudAlert(0, txId, accountNumber, risk.getScore(),
                    risk.getRulesSummary(), "OTP_CHALLENGE", Instant.now().toString()));
            return new TransactionOutcome(tx,
                    "Suspicious activity detected (Risk: " + risk.getScore() + "/100). Verify OTP to complete withdrawal.",
                    risk.getRulesSummary());
        }

        acc.setBalance(acc.getBalance() - amount);
        repository.updateAccount(acc);
        Transaction tx = new Transaction(txId, accountNumber, null, "WITHDRAWAL", category,
                amount, description, risk.getScore(), "COMPLETED", null, Instant.now().toString());
        repository.saveTransaction(tx);
        if (risk.getScore() >= 25) {
            repository.saveFraudAlert(new FraudAlert(0, txId, accountNumber, risk.getScore(),
                    risk.getRulesSummary(), "MONITORED", Instant.now().toString()));
        }
        auditChain.recordTransaction(tx);
        return new TransactionOutcome(tx, "Withdrawal completed successfully.", risk.getRulesSummary());
    }

    public synchronized TransactionOutcome transfer(String fromAccountNum, String toAccountNum,
                                                    double amount, String category, String description) {
        validatePositiveAmount(amount);
        if (fromAccountNum.equals(toAccountNum)) {
            throw new IllegalArgumentException("Source and destination accounts cannot be the same.");
        }
        Account from = requireActiveAccount(fromAccountNum);
        Account to = requireActiveAccount(toAccountNum);
        checkBalanceAndDailyLimit(from, amount);

        List<Transaction> history = repository.findTransactionsByAccount(fromAccountNum);
        FraudDetectionEngine.RiskAssessment risk = fraudEngine.evaluate(from, amount, history);
        String txId = SecurityUtil.generateTxId();

        if ("BLOCK".equals(risk.getDecision())) {
            Transaction tx = new Transaction(txId, fromAccountNum, toAccountNum, "TRANSFER", category,
                    amount, description, risk.getScore(), "BLOCKED", null, Instant.now().toString());
            repository.saveTransaction(tx);
            repository.saveFraudAlert(new FraudAlert(0, txId, fromAccountNum, risk.getScore(),
                    risk.getRulesSummary(), "BLOCKED", Instant.now().toString()));
            return new TransactionOutcome(tx,
                    "Transfer BLOCKED by Fraud-Shield (Risk Score: " + risk.getScore() + "/100).",
                    risk.getRulesSummary());
        }

        if ("OTP_CHALLENGE".equals(risk.getDecision())) {
            String otp = SecurityUtil.generateOtp();
            Transaction tx = new Transaction(txId, fromAccountNum, toAccountNum, "TRANSFER", category,
                    amount, description, risk.getScore(), "FLAGGED_OTP", otp, Instant.now().toString());
            repository.saveTransaction(tx);
            repository.saveFraudAlert(new FraudAlert(0, txId, fromAccountNum, risk.getScore(),
                    risk.getRulesSummary(), "OTP_CHALLENGE", Instant.now().toString()));
            return new TransactionOutcome(tx,
                    "Transfer held for OTP verification (Risk Score: " + risk.getScore() + "/100).",
                    risk.getRulesSummary());
        }

        Transaction tx = new Transaction(txId, fromAccountNum, toAccountNum, "TRANSFER", category,
                amount, description, risk.getScore(), "COMPLETED", null, Instant.now().toString());
        repository.executeAtomicTransfer(from, to, amount, tx);
        if (risk.getScore() >= 25) {
            repository.saveFraudAlert(new FraudAlert(0, txId, fromAccountNum, risk.getScore(),
                    risk.getRulesSummary(), "MONITORED", Instant.now().toString()));
        }
        auditChain.recordTransaction(tx);
        return new TransactionOutcome(tx, "Atomic transfer completed and sealed in SHA-256 ledger.", risk.getRulesSummary());
    }

    public synchronized TransactionOutcome verifyOtpAndSettle(String txId, String submittedOtp) {
        Transaction tx = repository.findTransactionById(txId)
                .orElseThrow(() -> new IllegalArgumentException("Transaction not found: " + txId));
        if (!"FLAGGED_OTP".equals(tx.getStatus())) {
            throw new IllegalStateException("Transaction is not awaiting OTP verification.");
        }
        if (tx.getOtpCode() == null || !tx.getOtpCode().equals(submittedOtp.trim())) {
            throw new IllegalArgumentException("Invalid OTP code. Settlement rejected.");
        }

        Account from = requireActiveAccount(tx.getFromAccount());
        checkBalanceAndDailyLimit(from, tx.getAmount());

        tx.setStatus("COMPLETED");
        tx.setOtpCode(null);

        if ("TRANSFER".equals(tx.getTxType())) {
            Account to = requireActiveAccount(tx.getToAccount());
            repository.executeAtomicTransfer(from, to, tx.getAmount(), tx);
        } else {
            from.setBalance(from.getBalance() - tx.getAmount());
            repository.updateAccount(from);
            repository.updateTransaction(tx);
        }
        repository.updateFraudAlertAction(txId, "OTP_VERIFIED");
        auditChain.recordTransaction(tx);
        return new TransactionOutcome(tx, "OTP verified! Transaction settled and sealed in audit ledger.", "OTP_VERIFIED");
    }

    public Map<String, Object> getAnalyticsForAccount(String accountNumber) {
        Account acc = requireActiveAccount(accountNumber);
        List<Transaction> txs = repository.findTransactionsByAccount(accountNumber);
        double totalInflow = 0.0;
        double totalOutflow = 0.0;
        double todayOutflow = 0.0;
        int flaggedCount = 0;
        Map<String, Double> spendByCategory = new LinkedHashMap<>();
        LocalDate today = LocalDate.now(ZoneId.systemDefault());

        for (Transaction tx : txs) {
            if ("FLAGGED_OTP".equals(tx.getStatus()) || "BLOCKED".equals(tx.getStatus())) {
                flaggedCount++;
            }
            if (!"COMPLETED".equals(tx.getStatus())) continue;

            if (accountNumber.equals(tx.getToAccount())) {
                totalInflow += tx.getAmount();
            }
            if (accountNumber.equals(tx.getFromAccount())) {
                totalOutflow += tx.getAmount();
                spendByCategory.merge(tx.getCategory(), tx.getAmount(), Double::sum);
                try {
                    LocalDate txDate = Instant.parse(tx.getCreatedAt()).atZone(ZoneId.systemDefault()).toLocalDate();
                    if (today.equals(txDate)) {
                        todayOutflow += tx.getAmount();
                    }
                } catch (Exception ignored) {}
            }
        }

        Map<String, Object> res = new LinkedHashMap<>();
        res.put("accountNumber", acc.getAccountNumber());
        res.put("balance", acc.getBalance());
        res.put("dailyLimit", acc.getDailyLimit());
        res.put("todayOutflow", Math.round(todayOutflow * 100.0) / 100.0);
        res.put("totalInflow", Math.round(totalInflow * 100.0) / 100.0);
        res.put("totalOutflow", Math.round(totalOutflow * 100.0) / 100.0);
        res.put("flaggedCount", flaggedCount);
        res.put("spendByCategory", spendByCategory);
        return res;
    }

    public List<Transaction> getTransactionsForAccount(String accountNumber) {
        return repository.findTransactionsByAccount(accountNumber);
    }

    public List<FraudAlert> getFraudAlertsForAccount(String accountNumber) {
        return repository.findFraudAlertsByAccount(accountNumber);
    }

    private void validatePositiveAmount(double amount) {
        if (Double.isNaN(amount) || Double.isInfinite(amount) || amount <= 0.0) {
            throw new IllegalArgumentException("Transaction amount must be greater than zero.");
        }
    }

    private Account requireActiveAccount(String accountNumber) {
        Account acc = repository.findAccountByNumber(accountNumber)
                .orElseThrow(() -> new IllegalArgumentException("Account not found: " + accountNumber));
        if (!"ACTIVE".equals(acc.getStatus())) {
            throw new IllegalStateException("Account " + accountNumber + " is not ACTIVE.");
        }
        return acc;
    }

    private void checkBalanceAndDailyLimit(Account acc, double amount) {
        if (acc.getBalance() < amount) {
            throw new IllegalArgumentException("Insufficient balance. Available: Rs. " + String.format("%.2f", acc.getBalance()));
        }
        double todaySpent = 0.0;
        LocalDate today = LocalDate.now(ZoneId.systemDefault());
        for (Transaction tx : repository.findTransactionsByAccount(acc.getAccountNumber())) {
            if ("COMPLETED".equals(tx.getStatus()) && acc.getAccountNumber().equals(tx.getFromAccount())) {
                try {
                    LocalDate txDate = Instant.parse(tx.getCreatedAt()).atZone(ZoneId.systemDefault()).toLocalDate();
                    if (today.equals(txDate)) todaySpent += tx.getAmount();
                } catch (Exception ignored) {}
            }
        }
        if (todaySpent + amount > acc.getDailyLimit()) {
            throw new IllegalArgumentException("Daily limit exceeded. Remaining today: Rs. " +
                    String.format("%.2f", Math.max(0.0, acc.getDailyLimit() - todaySpent)));
        }
    }
}
