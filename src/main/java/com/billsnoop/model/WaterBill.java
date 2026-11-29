package com.billsnoop.model;

/**
 * Concrete UtilityBill subclass for Water bills.
 * Demonstrates polymorphism alongside ElectricityBill.
 */
public class WaterBill extends UtilityBill {
    private static final long serialVersionUID = 1L;

    public static final double DEFAULT_SEWERAGE_RATIO = 0.25;        // sewer charge = 25% of water charge
    public static final double DEFAULT_FIXED_SERVICE_CHARGE = 40.00; // Rs. per cycle

    private double sewerageRatioPercent; // fraction of the water charge billed as sewerage
    private double fixedServiceCharge;   // Flat monthly connection fee

    public WaterBill() {
        super();
        this.sewerageRatioPercent = DEFAULT_SEWERAGE_RATIO;
        this.fixedServiceCharge = DEFAULT_FIXED_SERVICE_CHARGE;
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

    @Override
    public String getUnitLabel() {
        return "kL";
    }

    public double getSewerageRatioPercent() { return sewerageRatioPercent; }
    public void setSewerageRatioPercent(double sewerageRatioPercent) { this.sewerageRatioPercent = sewerageRatioPercent; }

    public double getFixedServiceCharge() { return fixedServiceCharge; }
    public void setFixedServiceCharge(double fixedServiceCharge) { this.fixedServiceCharge = fixedServiceCharge; }
}
