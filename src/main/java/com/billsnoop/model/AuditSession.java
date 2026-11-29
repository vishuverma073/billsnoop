package com.billsnoop.model;

import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Represents a cached workspace session for offline storage and fast recovery.
 * Fully Serializable to demonstrate Java Object Serialization.
 */
public class AuditSession implements Serializable {
    private static final long serialVersionUID = 1L;

    private String sessionTitle;
    private LocalDateTime savedTimestamp;
    private List<UtilityBill> auditedBills;
    private List<AuditDiscrepancy> activeDiscrepancies;
    private double totalOverchargesDetected;

    public AuditSession() {
        this.sessionTitle = "Default Audit Session";
        this.savedTimestamp = LocalDateTime.now();
        this.auditedBills = new ArrayList<>();
        this.activeDiscrepancies = new ArrayList<>();
        this.totalOverchargesDetected = 0.0;
    }

    public AuditSession(String sessionTitle) {
        this();
        this.sessionTitle = sessionTitle;
    }

    public String getSessionTitle() { return sessionTitle; }
    public void setSessionTitle(String sessionTitle) { this.sessionTitle = sessionTitle; }

    public LocalDateTime getSavedTimestamp() { return savedTimestamp; }
    public void setSavedTimestamp(LocalDateTime savedTimestamp) { this.savedTimestamp = savedTimestamp; }

    public List<UtilityBill> getAuditedBills() { return auditedBills; }
    public void setAuditedBills(List<UtilityBill> auditedBills) { this.auditedBills = auditedBills; }

    public List<AuditDiscrepancy> getActiveDiscrepancies() { return activeDiscrepancies; }
    public void setActiveDiscrepancies(List<AuditDiscrepancy> activeDiscrepancies) { this.activeDiscrepancies = activeDiscrepancies; }

    public double getTotalOverchargesDetected() { return totalOverchargesDetected; }
    public void setTotalOverchargesDetected(double totalOverchargesDetected) { this.totalOverchargesDetected = totalOverchargesDetected; }

    public void addAuditResult(UtilityBill bill, AuditDiscrepancy discrepancy) {
        this.auditedBills.add(bill);
        this.activeDiscrepancies.add(discrepancy);
        if (discrepancy.hasOvercharge()) {
            this.totalOverchargesDetected += discrepancy.getOverchargeAmount();
        }
    }

    @Override
    public String toString() {
        return String.format("AuditSession['%s', SavedAt=%s, Bills=%d, Discrepancies=%d, TotalOvercharge=Rs. %.2f]",
                sessionTitle, savedTimestamp, auditedBills.size(), activeDiscrepancies.size(), totalOverchargesDetected);
    }
}
