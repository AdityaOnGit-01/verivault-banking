package com.verivault.db;

import com.verivault.model.Account;
import com.verivault.model.AuditBlock;
import com.verivault.model.FraudAlert;
import com.verivault.model.Transaction;

import java.util.List;
import java.util.Optional;

/**
 * Repository interface decoupling VeriVault business services from the underlying
 * persistence implementation (JDBC MySQL/SQLite or zero-setup local file store).
 */
public interface BankRepository {
    String getBackendName();

    void saveAccount(Account account);
    void updateAccount(Account account);
    Optional<Account> findAccountByNumber(String accountNumber);
    Optional<Account> findAccountByEmail(String email);
    List<Account> findAllAccounts();

    void saveTransaction(Transaction tx);
    void updateTransaction(Transaction tx);
    Optional<Transaction> findTransactionById(String txId);
    List<Transaction> findTransactionsByAccount(String accountNumber);
    List<Transaction> findAllTransactions();

    /**
     * Atomically updates balances of source and destination accounts and saves the transaction.
     * In JDBC mode, executes inside a single SQL transaction with explicit rollback on failure.
     */
    void executeAtomicTransfer(Account from, Account to, double amount, Transaction tx);

    void saveFraudAlert(FraudAlert alert);
    void updateFraudAlertAction(String txId, String newAction);
    List<FraudAlert> findFraudAlertsByAccount(String accountNumber);
    List<FraudAlert> findAllFraudAlerts();

    AuditBlock appendAuditBlock(String txId, String payloadSummary, String prevHash, String currHash);
    List<AuditBlock> findAllAuditBlocks();
    Optional<AuditBlock> findLatestAuditBlock();
}
