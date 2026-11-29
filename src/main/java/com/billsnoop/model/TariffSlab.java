package com.billsnoop.model;

import java.io.Serializable;

/**
 * Represents a tiered tariff rate slab (e.g., 0-100 kWh @ Rs. 4.50).
 * Implements Serializable for data persistence & caching.
 */
public class TariffSlab implements Serializable {
    private static final long serialVersionUID = 1L;

    private Integer id;
    private int providerId;
    private String tierName;
    private double minUnits;
    private double maxUnits;
    private double ratePerUnit;
    private int effectiveYear;

    public TariffSlab() {}

    public TariffSlab(Integer id, int providerId, String tierName, double minUnits, double maxUnits, double ratePerUnit, int effectiveYear) {
        this.id = id;
        this.providerId = providerId;
        this.tierName = tierName;
        this.minUnits = minUnits;
        this.maxUnits = maxUnits;
        this.ratePerUnit = ratePerUnit;
        this.effectiveYear = effectiveYear;
    }

    public Integer getId() { return id; }
    public void setId(Integer id) { this.id = id; }

    public int getProviderId() { return providerId; }
    public void setProviderId(int providerId) { this.providerId = providerId; }

    public String getTierName() { return tierName; }
    public void setTierName(String tierName) { this.tierName = tierName; }

    public double getMinUnits() { return minUnits; }
    public void setMinUnits(double minUnits) { this.minUnits = minUnits; }

    public double getMaxUnits() { return maxUnits; }
    public void setMaxUnits(double maxUnits) { this.maxUnits = maxUnits; }

    public double getRatePerUnit() { return ratePerUnit; }
    public void setRatePerUnit(double ratePerUnit) { this.ratePerUnit = ratePerUnit; }

    public int getEffectiveYear() { return effectiveYear; }
    public void setEffectiveYear(int effectiveYear) { this.effectiveYear = effectiveYear; }

    @Override
    public String toString() {
        return String.format("%s (%.0f-%.0f units @ Rs. %.2f/unit)", tierName, minUnits, maxUnits, ratePerUnit);
    }
}
