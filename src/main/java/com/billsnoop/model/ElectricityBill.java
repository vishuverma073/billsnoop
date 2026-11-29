package com.billsnoop.model;

/**
 * Concrete implementation of UtilityBill for Electricity.
 * Incorporates kWh metrics, power factor ratings, and regulatory fixed charges.
 */
public class ElectricityBill extends UtilityBill {
    private static final long serialVersionUID = 1L;

    private double fuelAdjustmentCharge; // FPA rate per kWh
    private double fixedMeterRent;

    public ElectricityBill() {
        super();
        this.fuelAdjustmentCharge = 0.02; // Default $0.02/kWh
        this.fixedMeterRent = 5.00;        // Standard $5 fixed charge
    }

    public ElectricityBill(Integer id, int userId, int providerId, String accountNumber,
                           String billingMonth, int billingDays, double unitsConsumed, double billedAmount,
                           double fuelAdjustmentCharge, double fixedMeterRent) {
        super(id, userId, providerId, accountNumber, billingMonth, billingDays, unitsConsumed, billedAmount);
        this.fuelAdjustmentCharge = fuelAdjustmentCharge;
        this.fixedMeterRent = fixedMeterRent;
    }

    @Override
    public String getUtilityType() {
        return "ELECTRICITY";
    }

    public double getFuelAdjustmentCharge() { return fuelAdjustmentCharge; }
    public void setFuelAdjustmentCharge(double fuelAdjustmentCharge) { this.fuelAdjustmentCharge = fuelAdjustmentCharge; }

    public double getFixedMeterRent() { return fixedMeterRent; }
    public void setFixedMeterRent(double fixedMeterRent) { this.fixedMeterRent = fixedMeterRent; }
}
