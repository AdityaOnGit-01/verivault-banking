package com.verivault;

import com.verivault.api.VeriVaultServer;
import com.verivault.db.BankRepository;
import com.verivault.db.DatabaseManager;
import com.verivault.service.AccountService;
import com.verivault.service.AuditChainService;
import com.verivault.service.FraudDetectionEngine;
import com.verivault.service.TransactionService;

import java.io.File;

/**
 * Entry point for VeriVault: Smart Banking Transaction & Real-Time Fraud-Shield System.
 * Initializes persistence (JDBC MySQL/SQLite or Zero-Setup Local Store), seeds demo
 * accounts & initial transactions if empty, and starts the live Web UI + REST server.
 */
public class Main {
    public static void main(String[] args) throws Exception {
        int port = 8080;
        String envPort = System.getenv("PORT");
        if (envPort != null && !envPort.isEmpty()) {
            port = Integer.parseInt(envPort.trim());
        } else if (args.length > 0) {
            port = Integer.parseInt(args[0].trim());
        }

        BankRepository repository = DatabaseManager.createRepository();
        FraudDetectionEngine fraudEngine = new FraudDetectionEngine();
        AuditChainService auditChain = new AuditChainService(repository);
        AccountService accountService = new AccountService(repository);
        TransactionService transactionService = new TransactionService(repository, fraudEngine, auditChain);

        accountService.seedDemoAccountsIfEmpty();
        if (repository.findAllTransactions().isEmpty()) {
            // Seed a few realistic starter transactions so Analytics & SHA-256 Ledger are populated on first launch
            transactionService.deposit("VV10010001", 15000.00, "Salary", "Monthly Stipend Credit");
            transactionService.transfer("VV10010002", "VV10010001", 4500.00, "Education", "Shared Lab Project Books");
            transactionService.withdraw("VV10010001", 2200.00, "Dining", "Campus Cafeteria & Groceries");
            transactionService.transfer("VV10010001", "VV10010003", 3800.00, "Utilities", "Hostel Wi-Fi & Electricity Split");
        }

        File webRoot = new File("web");
        if (!webRoot.exists()) {
            webRoot = new File("VeriVault_Banking_System/web");
        }

        VeriVaultServer server = new VeriVaultServer(port, repository, accountService,
                transactionService, auditChain, webRoot);
        server.start();
    }
}
