package com.billsnoop.model;

/**
 * Concrete implementation of UtilityBill for Electricity.
 * Adds the per-unit fuel adjustment charge and the fixed meter rent.
 */
public class ElectricityBill extends UtilityBill {
    private static final long serialVersionUID = 1L;

    public static final double DEFAULT_FUEL_ADJUSTMENT_CHARGE = 0.20; // Rs. per kWh
    public static final double DEFAULT_FIXED_METER_RENT = 50.00;      // Rs. per cycle

    private double fuelAdjustmentCharge; // FPA rate per kWh
    private double fixedMeterRent;

    public ElectricityBill() {
        super();
        this.fuelAdjustmentCharge = DEFAULT_FUEL_ADJUSTMENT_CHARGE;
        this.fixedMeterRent = DEFAULT_FIXED_METER_RENT;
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

    @Override
    public String getUnitLabel() {
        return "kWh";
    }

    public double getFuelAdjustmentCharge() { return fuelAdjustmentCharge; }
    public void setFuelAdjustmentCharge(double fuelAdjustmentCharge) { this.fuelAdjustmentCharge = fuelAdjustmentCharge; }

    public double getFixedMeterRent() { return fixedMeterRent; }
    public void setFixedMeterRent(double fixedMeterRent) { this.fixedMeterRent = fixedMeterRent; }
}
