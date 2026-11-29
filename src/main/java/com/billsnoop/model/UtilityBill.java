package com.billsnoop.model;

import java.io.Serializable;
import java.time.LocalDate;
import java.util.Objects;

/**
 * Abstract Base Class for all utility bills demonstrating:
 * 1. Abstraction & Encapsulation (protected fields, getters/setters)
 * 2. Polymorphic contract via getUtilityType() / getUnitLabel()
 * 3. Serializable for file persistence & caching
 */
public abstract class UtilityBill implements Serializable {
    private static final long serialVersionUID = 1L;

    protected Integer id;
    protected int userId;
    protected int providerId;
    protected String accountNumber;
    protected String billingMonth;      // Format: "YYYY-MM"
    protected int billingDays;          // Standard 30 days
    protected double unitsConsumed;
    protected double billedAmount;
    protected String status;            // PENDING, AUDITED, DISPUTED
    protected LocalDate createdAt;

    public UtilityBill() {
        this.billingDays = 30;
        this.status = "PENDING";
        this.createdAt = LocalDate.now();
    }

    public UtilityBill(Integer id, int userId, int providerId, String accountNumber, 
                       String billingMonth, int billingDays, double unitsConsumed, double billedAmount) {
        this.id = id;
        this.userId = userId;
        this.providerId = providerId;
        this.accountNumber = Objects.requireNonNull(accountNumber, "Account number cannot be null");
        this.billingMonth = Objects.requireNonNull(billingMonth, "Billing month cannot be null");
        this.billingDays = billingDays <= 0 ? 30 : billingDays;
        this.unitsConsumed = unitsConsumed;
        this.billedAmount = billedAmount;
        this.status = "PENDING";
        this.createdAt = LocalDate.now();
    }

    /** Utility category of the concrete bill: ELECTRICITY or WATER. */
    public abstract String getUtilityType();

    /** Unit of consumption printed next to quantities, e.g. kWh or kL. */
    public abstract String getUnitLabel();

    /** Creates an empty bill of the given utility type with that type's default surcharges. */
    public static UtilityBill ofType(String utilityType) {
        return "WATER".equalsIgnoreCase(utilityType) ? new WaterBill() : new ElectricityBill();
    }

    // Getters and Setters
    public Integer getId() { return id; }
    public void setId(Integer id) { this.id = id; }

    public int getUserId() { return userId; }
    public void setUserId(int userId) { this.userId = userId; }

    public int getProviderId() { return providerId; }
    public void setProviderId(int providerId) { this.providerId = providerId; }

    public String getAccountNumber() { return accountNumber; }
    public void setAccountNumber(String accountNumber) { this.accountNumber = accountNumber; }

    public String getBillingMonth() { return billingMonth; }
    public void setBillingMonth(String billingMonth) { this.billingMonth = billingMonth; }

    public int getBillingDays() { return billingDays; }
    public void setBillingDays(int billingDays) { this.billingDays = billingDays; }

    public double getUnitsConsumed() { return unitsConsumed; }
    public void setUnitsConsumed(double unitsConsumed) { this.unitsConsumed = unitsConsumed; }

    public double getBilledAmount() { return billedAmount; }
    public void setBilledAmount(double billedAmount) { this.billedAmount = billedAmount; }

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }

    public LocalDate getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDate createdAt) { this.createdAt = createdAt; }

    @Override
    public String toString() {
        return String.format("[%s] Account: %s | Month: %s | Units: %.1f | Billed: Rs. %.2f",
                getUtilityType(), accountNumber, billingMonth, unitsConsumed, billedAmount);
    }
}
