package com.verivault.model;

import java.time.Instant;

/**
 * Represents a single cryptographic block in VeriVault's tamper-evident SHA-256 audit ledger.
 */
public class AuditBlock {
    private final long blockIndex;
    private final String txId;
    private final String payloadSummary;
    private final String prevHash;
    private final String currHash;
    private final String recordedAt;

    public AuditBlock(long blockIndex, String txId, String payloadSummary,
                      String prevHash, String currHash, String recordedAt) {
        this.blockIndex = blockIndex;
        this.txId = txId;
        this.payloadSummary = payloadSummary;
        this.prevHash = prevHash;
        this.currHash = currHash;
        this.recordedAt = (recordedAt != null && !recordedAt.isEmpty()) ? recordedAt : Instant.now().toString();
    }

    public long getBlockIndex() { return blockIndex; }
    public String getTxId() { return txId; }
    public String getPayloadSummary() { return payloadSummary; }
    public String getPrevHash() { return prevHash; }
    public String getCurrHash() { return currHash; }
    public String getRecordedAt() { return recordedAt; }
}
