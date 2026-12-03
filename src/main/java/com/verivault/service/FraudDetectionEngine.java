package com.verivault.service;

import com.verivault.model.Account;
import com.verivault.model.Transaction;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * NOVELTY MODULE 1: Rule-Based Real-Time Fraud & Anomaly Detection Engine.
 * Evaluates every outgoing transaction (withdrawal/transfer) on a 0-100 risk scale
 * across four deterministic heuristics before settlement.
 */
public class FraudDetectionEngine {

    public static class RiskAssessment {
        private final int score;
        private final List<String> triggeredRules;
        private final String decision; // APPROVE, OTP_CHALLENGE, BLOCK

        public RiskAssessment(int score, List<String> triggeredRules, String decision) {
            this.score = score;
            this.triggeredRules = triggeredRules;
            this.decision = decision;
        }

        public int getScore() { return score; }
        public List<String> getTriggeredRules() { return triggeredRules; }
        public String getDecision() { return decision; }
        public String getRulesSummary() {
            return triggeredRules.isEmpty() ? "NONE" : String.join("; ", triggeredRules);
        }
    }

    public RiskAssessment evaluate(Account sourceAccount, double amount, List<Transaction> accountHistory) {
        int score = 0;
        List<String> rules = new ArrayList<>();
        Instant now = Instant.now();

        // Rule 1: Velocity Burst Check (>3 outgoing transactions in last 5 minutes) -> +35 pts
        int recentOutgoing = 0;
        double historicalSum = 0.0;
        int historicalCount = 0;
        for (Transaction tx : accountHistory) {
            if (sourceAccount.getAccountNumber().equals(tx.getFromAccount())) {
                if ("COMPLETED".equals(tx.getStatus())) {
                    historicalSum += tx.getAmount();
                    historicalCount++;
                }
                try {
                    Instant txTime = Instant.parse(tx.getCreatedAt());
                    if (Duration.between(txTime, now).toMinutes() <= 5) {
                        recentOutgoing++;
                    }
                } catch (Exception ignored) {}
            }
        }
        if (recentOutgoing >= 3) {
            score += 35;
            rules.add("VELOCITY_BURST (>=3 outgoing tx in 5 min)");
        }

        // Rule 2: High-Value Anomaly (>= Rs. 50,000 OR > 3x rolling average) -> +35 pts
        double avgOutgoing = historicalCount > 0 ? (historicalSum / historicalCount) : 15000.0;
        if (amount >= 50000.0 || (historicalCount >= 2 && amount > avgOutgoing * 3.0 && amount >= 10000.0)) {
            score += 35;
            rules.add("HIGH_VALUE_ANOMALY (Amount exceeds Rs.50k or 3x user average)");
        }

        // Rule 3: Rapid Balance Drain (>= 80% of available balance in one debit) -> +25 pts
        if (sourceAccount.getBalance() > 0 && (amount / sourceAccount.getBalance()) >= 0.80) {
            score += 25;
            rules.add("RAPID_DRAIN (>=80% of current balance)");
        }

        // Rule 4: Unusual Hour Activity (00:00 - 05:00 local time for amount >= Rs. 10,000) -> +15 pts
        int hour = ZonedDateTime.now(ZoneId.systemDefault()).getHour();
        if (hour >= 0 && hour < 5 && amount >= 10000.0) {
            score += 15;
            rules.add("OFF_HOURS_HIGH_DEBIT (00:00-05:00)");
        }

        score = Math.min(score, 100);
        String decision;
        if (score >= 85) {
            decision = "BLOCK";
        } else if (score >= 55) {
            decision = "OTP_CHALLENGE";
        } else {
            decision = "APPROVE";
        }
        return new RiskAssessment(score, rules, decision);
    }
}
