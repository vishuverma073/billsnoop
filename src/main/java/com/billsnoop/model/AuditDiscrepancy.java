package com.billsnoop.model;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * Domain model representing an audit discrepancy (e.g. detected overcharges or illegal slab shifts).
 */
public class AuditDiscrepancy implements Serializable {
    private static final long serialVersionUID = 1L;

    private Integer id;
    private int billId;
    private double expectedAmount;
    private double billedAmount;
    private double overchargeAmount;
    private String discrepancyReason;
    private String severity; // CRITICAL, WARNING, INFO
    private LocalDateTime createdAt;

    public AuditDiscrepancy() {
        this.createdAt = LocalDateTime.now();
    }

    public AuditDiscrepancy(Integer id, int billId, double expectedAmount, double billedAmount,
                            double overchargeAmount, String discrepancyReason, String severity) {
        this.id = id;
        this.billId = billId;
        this.expectedAmount = expectedAmount;
        this.billedAmount = billedAmount;
        this.overchargeAmount = overchargeAmount;
        this.discrepancyReason = discrepancyReason;
        this.severity = severity;
        this.createdAt = LocalDateTime.now();
    }

    public Integer getId() { return id; }
    public void setId(Integer id) { this.id = id; }

    public int getBillId() { return billId; }
    public void setBillId(int billId) { this.billId = billId; }

    public double getExpectedAmount() { return expectedAmount; }
    public void setExpectedAmount(double expectedAmount) { this.expectedAmount = expectedAmount; }

    public double getBilledAmount() { return billedAmount; }
    public void setBilledAmount(double billedAmount) { this.billedAmount = billedAmount; }

    public double getOverchargeAmount() { return overchargeAmount; }
    public void setOverchargeAmount(double overchargeAmount) { this.overchargeAmount = overchargeAmount; }

    public String getDiscrepancyReason() { return discrepancyReason; }
    public void setDiscrepancyReason(String discrepancyReason) { this.discrepancyReason = discrepancyReason; }

    public String getSeverity() { return severity; }
    public void setSeverity(String severity) { this.severity = severity; }

    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }

    public boolean hasOvercharge() {
        return overchargeAmount > 0.05; // ignore rounding noise
    }

    @Override
    public String toString() {
        return String.format("[%s] Billed: Rs. %.2f | Legal Expected: Rs. %.2f | Delta: +Rs. %.2f | Reason: %s",
                severity, billedAmount, expectedAmount, overchargeAmount, discrepancyReason);
    }
}
