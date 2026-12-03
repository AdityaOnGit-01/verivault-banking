package com.verivault.service;

import com.verivault.db.BankRepository;
import com.verivault.model.AuditBlock;
import com.verivault.model.Transaction;
import com.verivault.util.SecurityUtil;

import java.util.List;
import java.util.Optional;

/**
 * NOVELTY MODULE 2: Tamper-Evident SHA-256 Hash-Chained Audit Ledger.
 * Each settled transaction is cryptographically linked to the previous block's hash,
 * allowing real-time integrity verification across the entire banking ledger.
 */
public class AuditChainService {
    public static final String GENESIS_HASH = "0000000000000000000000000000000000000000000000000000000000000000";
    private final BankRepository repository;

    public AuditChainService(BankRepository repository) {
        this.repository = repository;
    }

    public static class VerificationResult {
        private final boolean valid;
        private final int totalBlocks;
        private final String message;
        private final String latestHash;

        public VerificationResult(boolean valid, int totalBlocks, String message, String latestHash) {
            this.valid = valid;
            this.totalBlocks = totalBlocks;
            this.message = message;
            this.latestHash = latestHash;
        }

        public boolean isValid() { return valid; }
        public int getTotalBlocks() { return totalBlocks; }
        public String getMessage() { return message; }
        public String getLatestHash() { return latestHash; }
    }

    public synchronized AuditBlock recordTransaction(Transaction tx) {
        Optional<AuditBlock> latest = repository.findLatestAuditBlock();
        String prevHash = latest.map(AuditBlock::getCurrHash).orElse(GENESIS_HASH);
        String payload = buildPayload(tx);
        String currHash = SecurityUtil.sha256(prevHash + "|" + payload);
        return repository.appendAuditBlock(tx.getTxId(), payload, prevHash, currHash);
    }

    public VerificationResult verifyChainIntegrity() {
        List<AuditBlock> blocks = repository.findAllAuditBlocks();
        if (blocks.isEmpty()) {
            return new VerificationResult(true, 0, "Ledger initialized cleanly (0 blocks).", GENESIS_HASH);
        }

        String expectedPrev = GENESIS_HASH;
        for (AuditBlock block : blocks) {
            if (!expectedPrev.equals(block.getPrevHash())) {
                return new VerificationResult(false, blocks.size(),
                        "Chain break detected at Block #" + block.getBlockIndex() + " (TX: " + block.getTxId() + ").",
                        block.getCurrHash());
            }
            String recomputed = SecurityUtil.sha256(block.getPrevHash() + "|" + block.getPayloadSummary());
            if (!recomputed.equals(block.getCurrHash())) {
                return new VerificationResult(false, blocks.size(),
                        "Hash mismatch (tampering detected) at Block #" + block.getBlockIndex() + ".",
                        block.getCurrHash());
            }
            expectedPrev = block.getCurrHash();
        }
        return new VerificationResult(true, blocks.size(),
                "All " + blocks.size() + " audit blocks cryptographically verified via SHA-256 chain.",
                expectedPrev);
    }

    private String buildPayload(Transaction tx) {
        return tx.getTxId() + "|" +
               (tx.getFromAccount() == null ? "EXTERNAL" : tx.getFromAccount()) + "|" +
               (tx.getToAccount() == null ? "EXTERNAL" : tx.getToAccount()) + "|" +
               tx.getTxType() + "|" +
               String.format("%.2f", tx.getAmount()) + "|" +
               tx.getStatus();
    }
}
