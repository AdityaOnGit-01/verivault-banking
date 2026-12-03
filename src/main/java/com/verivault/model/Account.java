package com.verivault.model;

import java.time.Instant;

/**
 * Represents a customer bank account in the VeriVault Banking Transaction System.
 * Encapsulates identity metadata, salted SHA-256 PIN credentials, balance, and daily limits.
 */
public class Account {
    private final String accountNumber;
    private String holderName;
    private String email;
    private String phone;
    private String accountType; // SAVINGS, CURRENT, STUDENT
    private String pinSalt;
    private String pinHash;
    private double balance;
    private double dailyLimit;
    private String status;      // ACTIVE, FROZEN, CLOSED
    private final String createdAt;

    public Account(String accountNumber, String holderName, String email, String phone,
                   String accountType, String pinSalt, String pinHash,
                   double balance, double dailyLimit, String status, String createdAt) {
        this.accountNumber = accountNumber;
        this.holderName = holderName;
        this.email = email;
        this.phone = phone;
        this.accountType = accountType;
        this.pinSalt = pinSalt;
        this.pinHash = pinHash;
        this.balance = balance;
        this.dailyLimit = dailyLimit;
        this.status = status;
        this.createdAt = (createdAt != null && !createdAt.isEmpty()) ? createdAt : Instant.now().toString();
    }

    public String getAccountNumber() { return accountNumber; }
    public String getHolderName() { return holderName; }
    public void setHolderName(String holderName) { this.holderName = holderName; }
    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }
    public String getPhone() { return phone; }
    public void setPhone(String phone) { this.phone = phone; }
    public String getAccountType() { return accountType; }
    public void setAccountType(String accountType) { this.accountType = accountType; }
    public String getPinSalt() { return pinSalt; }
    public void setPinSalt(String pinSalt) { this.pinSalt = pinSalt; }
    public String getPinHash() { return pinHash; }
    public void setPinHash(String pinHash) { this.pinHash = pinHash; }
    public double getBalance() { return balance; }
    public void setBalance(double balance) { this.balance = Math.round(balance * 100.0) / 100.0; }
    public double getDailyLimit() { return dailyLimit; }
    public void setDailyLimit(double dailyLimit) { this.dailyLimit = dailyLimit; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getCreatedAt() { return createdAt; }
}
