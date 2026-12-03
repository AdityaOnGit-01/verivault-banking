package com.verivault.model;

import java.time.Instant;

/**
 * Represents a single financial transaction (DEPOSIT, WITHDRAWAL, or TRANSFER)
 * along with its Fraud-Shield risk score, OTP challenge state, and audit status.
 */
public class Transaction {
    private final String txId;
    private final String fromAccount;
    private final String toAccount;
    private final String txType;      // DEPOSIT, WITHDRAWAL, TRANSFER
    private final String category;
    private final double amount;
    private final String description;
    private int riskScore;
    private String status;            // COMPLETED, FLAGGED_OTP, BLOCKED, FAILED
    private String otpCode;
    private final String createdAt;

    public Transaction(String txId, String fromAccount, String toAccount, String txType,
                       String category, double amount, String description,
                       int riskScore, String status, String otpCode, String createdAt) {
        this.txId = txId;
        this.fromAccount = fromAccount;
        this.toAccount = toAccount;
        this.txType = txType;
        this.category = (category != null && !category.isEmpty()) ? category : "General";
        this.amount = Math.round(amount * 100.0) / 100.0;
        this.description = (description != null) ? description : "";
        this.riskScore = riskScore;
        this.status = status;
        this.otpCode = otpCode;
        this.createdAt = (createdAt != null && !createdAt.isEmpty()) ? createdAt : Instant.now().toString();
    }

    public String getTxId() { return txId; }
    public String getFromAccount() { return fromAccount; }
    public String getToAccount() { return toAccount; }
    public String getTxType() { return txType; }
    public String getCategory() { return category; }
    public double getAmount() { return amount; }
    public String getDescription() { return description; }
    public int getRiskScore() { return riskScore; }
    public void setRiskScore(int riskScore) { this.riskScore = riskScore; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getOtpCode() { return otpCode; }
    public void setOtpCode(String otpCode) { this.otpCode = otpCode; }
    public String getCreatedAt() { return createdAt; }
}
