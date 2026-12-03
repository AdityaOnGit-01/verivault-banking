package com.verivault.service;

import com.verivault.db.BankRepository;
import com.verivault.model.Account;
import com.verivault.util.SecurityUtil;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Handles customer onboarding, salted SHA-256 PIN authentication, session management,
 * account status controls, and demo data seeding.
 */
public class AccountService {
    private final BankRepository repository;
    private final Map<String, String> activeSessions = new ConcurrentHashMap<>();
    private final AtomicInteger accountCounter = new AtomicInteger(10010004);

    public AccountService(BankRepository repository) {
        this.repository = repository;
    }

    public Account registerAccount(String holderName, String email, String phone,
                                   String accountType, String rawPin, double initialDeposit) {
        if (holderName == null || holderName.trim().isEmpty()) {
            throw new IllegalArgumentException("Account holder name is required.");
        }
        if (email == null || !email.contains("@")) {
            throw new IllegalArgumentException("Valid email address is required.");
        }
        if (rawPin == null || !rawPin.matches("\\d{4,6}")) {
            throw new IllegalArgumentException("PIN must be 4 to 6 numeric digits.");
        }
        if (initialDeposit < 0) {
            throw new IllegalArgumentException("Initial deposit cannot be negative.");
        }
        if (repository.findAccountByEmail(email.trim()).isPresent()) {
            throw new IllegalArgumentException("An account with this email already exists.");
        }

        String accNum = generateUniqueAccountNumber();
        String salt = SecurityUtil.generateSalt();
        String pinHash = SecurityUtil.hashPin(salt, rawPin);
        String type = (accountType != null && !accountType.isEmpty()) ? accountType.toUpperCase() : "SAVINGS";
        double dailyLimit = "CURRENT".equals(type) ? 200000.0 : ("STUDENT".equals(type) ? 50000.0 : 100000.0);

        Account account = new Account(accNum, holderName.trim(), email.trim(),
                phone != null ? phone.trim() : "0000000000", type, salt, pinHash,
                initialDeposit, dailyLimit, "ACTIVE", Instant.now().toString());
        repository.saveAccount(account);
        return account;
    }

    public String login(String accountNumberOrEmail, String rawPin) {
        Optional<Account> opt = repository.findAccountByNumber(accountNumberOrEmail.trim());
        if (!opt.isPresent()) {
            opt = repository.findAccountByEmail(accountNumberOrEmail.trim());
        }
        Account acc = opt.orElseThrow(() -> new IllegalArgumentException("Account not found."));
        if (!"ACTIVE".equals(acc.getStatus())) {
            throw new IllegalStateException("Account is currently " + acc.getStatus() + ".");
        }
        if (!SecurityUtil.verifyPin(acc.getPinSalt(), rawPin, acc.getPinHash())) {
            throw new IllegalArgumentException("Invalid PIN. Please try again.");
        }
        String token = SecurityUtil.generateSessionToken();
        activeSessions.put(token, acc.getAccountNumber());
        return token;
    }

    public void logout(String token) {
        if (token != null) activeSessions.remove(token);
    }

    public Optional<Account> getAccountByToken(String token) {
        if (token == null) return Optional.empty();
        String accNum = activeSessions.get(token);
        if (accNum == null) return Optional.empty();
        return repository.findAccountByNumber(accNum);
    }

    public Optional<Account> findByAccountNumber(String accountNumber) {
        return repository.findAccountByNumber(accountNumber);
    }

    public List<Account> listAllAccounts() {
        return repository.findAllAccounts();
    }

    public Account updateDailyLimit(String accountNumber, double newLimit) {
        if (newLimit < 1000.0 || newLimit > 500000.0) {
            throw new IllegalArgumentException("Daily limit must be between Rs. 1,000 and Rs. 5,00,000.");
        }
        Account acc = repository.findAccountByNumber(accountNumber)
                .orElseThrow(() -> new IllegalArgumentException("Account not found."));
        acc.setDailyLimit(newLimit);
        repository.updateAccount(acc);
        return acc;
    }

    public void seedDemoAccountsIfEmpty() {
        if (!repository.findAllAccounts().isEmpty()) return;
        seedFixed("VV10010001", "Aman Sangal",   "aman.sangal@thapar.edu",   "9876501001", "SAVINGS", "1234", 85000.00, 100000.00);
        seedFixed("VV10010002", "Aditya Sharma", "aditya.sharma@thapar.edu", "9876501002", "SAVINGS", "1234", 125000.00, 150000.00);
        seedFixed("VV10010003", "Sahil Sharma",  "sahil.sharma@thapar.edu",  "9876501003", "CURRENT", "1234", 64500.00, 100000.00);
    }

    private void seedFixed(String accNum, String name, String email, String phone,
                           String type, String pin, double balance, double limit) {
        String salt = SecurityUtil.generateSalt();
        String hash = SecurityUtil.hashPin(salt, pin);
        Account a = new Account(accNum, name, email, phone, type, salt, hash, balance, limit, "ACTIVE", Instant.now().toString());
        repository.saveAccount(a);
    }

    private String generateUniqueAccountNumber() {
        String candidate;
        do {
            candidate = "VV" + accountCounter.getAndIncrement();
        } while (repository.findAccountByNumber(candidate).isPresent());
        return candidate;
    }
}
