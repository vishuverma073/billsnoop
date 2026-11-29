package com.billsnoop.ml;

import java.io.Serializable;

/**
 * Feature vector representing a single historical consumption point.
 * Encapsulates time index, consumed units, ambient temperature, and total billed cost.
 */
public class ConsumptionDataPoint implements Serializable {
    private static final long serialVersionUID = 1L;

    private int timeIndex;           // 1, 2, 3... (sequential month identifier)
    private String monthLabel;       // e.g., "Jan 2026", "2026-01"
    private double unitsConsumed;    // kWh or Gallons
    private double meanTemperature;  // Average monthly Celsius temperature (for weather normalization)
    private double billedAmount;     // Total billed cost in dollars

    public ConsumptionDataPoint(int timeIndex, String monthLabel, double unitsConsumed, double meanTemperature, double billedAmount) {
        this.timeIndex = timeIndex;
        this.monthLabel = monthLabel;
        this.unitsConsumed = unitsConsumed;
        this.meanTemperature = meanTemperature;
        this.billedAmount = billedAmount;
    }

    public int getTimeIndex() { return timeIndex; }
    public String getMonthLabel() { return monthLabel; }
    public double getUnitsConsumed() { return unitsConsumed; }
    public double getMeanTemperature() { return meanTemperature; }
    public double getBilledAmount() { return billedAmount; }

    @Override
    public String toString() {
        return String.format("[%s #%d] Units: %.1f | Temp: %.1f°C | Cost: $%.2f",
                monthLabel, timeIndex, unitsConsumed, meanTemperature, billedAmount);
    }
}
