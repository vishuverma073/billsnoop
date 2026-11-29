package com.billsnoop.model;

/**
 * Concrete UtilityBill subclass for Water bills.
 * Demonstrates polymorphism alongside ElectricityBill.
 */
public class WaterBill extends UtilityBill {
    private static final long serialVersionUID = 1L;

    private double sewerageRatioPercent; // e.g., 0.75 means sewer charge = 75% of water charge
    private double fixedServiceCharge;   // Flat monthly connection fee

    public WaterBill() {
        super();
        this.sewerageRatioPercent = 0.75;
        this.fixedServiceCharge = 8.00;
    }

    public WaterBill(Integer id, int userId, int providerId, String accountNumber,
                     String billingMonth, int billingDays, double unitsConsumed, double billedAmount,
                     double sewerageRatioPercent, double fixedServiceCharge) {
        super(id, userId, providerId, accountNumber, billingMonth, billingDays, unitsConsumed, billedAmount);
        this.sewerageRatioPercent = sewerageRatioPercent;
        this.fixedServiceCharge = fixedServiceCharge;
    }

    @Override
    public String getUtilityType() {
        return "WATER";
    }

    public double getSewerageRatioPercent() { return sewerageRatioPercent; }
    public void setSewerageRatioPercent(double sewerageRatioPercent) { this.sewerageRatioPercent = sewerageRatioPercent; }

    public double getFixedServiceCharge() { return fixedServiceCharge; }
    public void setFixedServiceCharge(double fixedServiceCharge) { this.fixedServiceCharge = fixedServiceCharge; }
}
