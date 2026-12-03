package com.verivault;

import com.verivault.db.LocalStoreRepository;
import com.verivault.model.Account;
import com.verivault.service.AccountService;
import com.verivault.service.AuditChainService;
import com.verivault.service.FraudDetectionEngine;
import com.verivault.service.TransactionService;

/**
 * Self-contained Automated Test & Validation Suite for VeriVault (zero external test JARs needed).
 * Covers all 10 functional, ACID rollback, security, Fraud-Shield, and SHA-256 ledger tests.
 */
public class BankingTestSuite {
    private static int passed = 0;
    private static int failed = 0;

    public static void main(String[] args) {
        System.out.println("Running VeriVault Automated Test & Validation Suite...\n");

        LocalStoreRepository repo = new LocalStoreRepository(null); // in-memory isolated test run
        FraudDetectionEngine fraud = new FraudDetectionEngine();
        AuditChainService audit = new AuditChainService(repo);
        AccountService accSvc = new AccountService(repo);
        TransactionService txSvc = new TransactionService(repo, fraud, audit);

        accSvc.seedDemoAccountsIfEmpty();

        run("TC-01: Account Registration & Salted SHA-256 PIN Login", () -> {
            Account created = accSvc.registerAccount("Test User", "test@thapar.edu", "9999999999", "STUDENT", "4321", 5000.0);
            String token = accSvc.login(created.getAccountNumber(), "4321");
            assertTrue(token != null && token.startsWith("VVS_"), "Session token expected");
            assertTrue(accSvc.getAccountByToken(token).isPresent(), "Session lookup should succeed");
        });

        run("TC-02: Invalid PIN Authentication Rejected", () -> {
            expectException(() -> accSvc.login("VV10010001", "9999"), "Invalid PIN should fail");
        });

        run("TC-03: Deposit Credits Balance & Seals Audit Block", () -> {
            double before = accSvc.findByAccountNumber("VV10010001").get().getBalance();
            TransactionService.TransactionOutcome out = txSvc.deposit("VV10010001", 5000.0, "Salary", "Bonus");
            double after = accSvc.findByAccountNumber("VV10010001").get().getBalance();
            assertEquals(before + 5000.0, after, "Balance should increase by 5000");
            assertTrue("COMPLETED".equals(out.getTransaction().getStatus()), "Deposit must complete");
        });

        run("TC-04: Normal Withdrawal Debits Balance Safely", () -> {
            double before = accSvc.findByAccountNumber("VV10010001").get().getBalance();
            TransactionService.TransactionOutcome out = txSvc.withdraw("VV10010001", 2000.0, "Dining", "Lunch");
            double after = accSvc.findByAccountNumber("VV10010001").get().getBalance();
            assertEquals(before - 2000.0, after, "Balance should decrease by 2000");
            assertTrue("COMPLETED".equals(out.getTransaction().getStatus()), "Normal withdrawal must complete");
        });

        run("TC-05: Atomic Transfer Debits Source & Credits Destination", () -> {
            double fromBefore = accSvc.findByAccountNumber("VV10010001").get().getBalance();
            double toBefore = accSvc.findByAccountNumber("VV10010003").get().getBalance();
            TransactionService.TransactionOutcome out = txSvc.transfer("VV10010001", "VV10010003", 3000.0, "Transfer", "Rent Split");
            assertTrue("COMPLETED".equals(out.getTransaction().getStatus()), "Transfer should complete");
            assertEquals(fromBefore - 3000.0, accSvc.findByAccountNumber("VV10010001").get().getBalance(), "Source debited");
            assertEquals(toBefore + 3000.0, accSvc.findByAccountNumber("VV10010003").get().getBalance(), "Dest credited");
        });

        run("TC-06: Insufficient Balance & Self-Transfer Rejected Atomically", () -> {
            expectException(() -> txSvc.transfer("VV10010003", "VV10010001", 9999999.0, "Transfer", "Too large"),
                    "Insufficient balance must fail");
            expectException(() -> txSvc.transfer("VV10010001", "VV10010001", 500.0, "Transfer", "Self"),
                    "Self transfer must fail");
        });

        run("TC-07: Fraud-Shield Flags High-Value Rapid-Drain Transfer for OTP", () -> {
            // VV10010003 has ~67500; transferring 56000 triggers HIGH_VALUE (+35) + RAPID_DRAIN (+25) = 60 -> OTP_CHALLENGE
            TransactionService.TransactionOutcome out = txSvc.transfer("VV10010003", "VV10010002", 56000.0, "Shopping", "Laptop");
            assertTrue("FLAGGED_OTP".equals(out.getTransaction().getStatus()), "Expected FLAGGED_OTP status");
            assertTrue(out.getTransaction().getRiskScore() >= 55, "Risk score should be >= 55");
            assertTrue(out.getTransaction().getOtpCode() != null && out.getTransaction().getOtpCode().length() == 6, "6-digit OTP required");

            // Verify OTP settlement
            String otp = out.getTransaction().getOtpCode();
            TransactionService.TransactionOutcome settled = txSvc.verifyOtpAndSettle(out.getTransaction().getTxId(), otp);
            assertTrue("COMPLETED".equals(settled.getTransaction().getStatus()), "OTP verified tx must complete");
        });

        run("TC-08: Fraud-Shield Velocity Burst + High Value Auto-Blocks (Score >= 85)", () -> {
            // Execute 3 quick outgoing tx from VV10010002 to trigger VELOCITY_BURST (+35)
            txSvc.withdraw("VV10010002", 1000.0, "Dining", "Quick 1");
            txSvc.withdraw("VV10010002", 1000.0, "Dining", "Quick 2");
            txSvc.withdraw("VV10010002", 1000.0, "Dining", "Quick 3");
            // Now attempt high-value rapid drain -> +35 velocity +35 high-value +25 rapid drain = 95 -> BLOCKED
            double bal = accSvc.findByAccountNumber("VV10010002").get().getBalance();
            accSvc.updateDailyLimit("VV10010002", 250000.0);
            TransactionService.TransactionOutcome blocked = txSvc.transfer("VV10010002", "VV10010001", bal * 0.85, "Transfer", "Suspicious Drain");
            assertTrue("BLOCKED".equals(blocked.getTransaction().getStatus()), "Expected BLOCKED status");
            assertTrue(blocked.getTransaction().getRiskScore() >= 85, "Expected risk score >= 85");
        });

        run("TC-09: Daily Spending Limit Guard Enforced", () -> {
            accSvc.updateDailyLimit("VV10010001", 5000.0);
            expectException(() -> txSvc.withdraw("VV10010001", 4000.0, "Shopping", "Over daily limit"),
                    "Exceeding daily limit must fail");
        });

        run("TC-10: SHA-256 Hash-Chained Audit Ledger Verification", () -> {
            AuditChainService.VerificationResult vr = audit.verifyChainIntegrity();
            assertTrue(vr.isValid(), "Audit ledger chain must verify cleanly");
            assertTrue(vr.getTotalBlocks() >= 5, "At least 5 settled blocks expected in chain");
        });

        System.out.println("\n=========================================");
        System.out.println("Test Summary: " + passed + " PASSED, " + failed + " FAILED");
        System.out.println("=========================================");
        if (failed > 0) System.exit(1);
    }

    private static void run(String name, Runnable test) {
        try {
            test.run();
            passed++;
            System.out.println("[PASS] " + name);
        } catch (Throwable t) {
            failed++;
            System.out.println("[FAIL] " + name + " -> " + t.getMessage());
        }
    }

    private static void assertTrue(boolean cond, String msg) {
        if (!cond) throw new AssertionError(msg);
    }

    private static void assertEquals(double expected, double actual, String msg) {
        if (Math.abs(expected - actual) > 0.01) {
            throw new AssertionError(msg + " (expected " + expected + ", got " + actual + ")");
        }
    }

    private static void expectException(Runnable r, String msg) {
        try {
            r.run();
        } catch (Exception expected) {
            return;
        }
        throw new AssertionError(msg);
    }
}
