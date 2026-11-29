package com.billsnoop.service;

import com.billsnoop.dao.TariffSlabDao;
import com.billsnoop.model.AuditDiscrepancy;
import com.billsnoop.model.ChargeBreakdown;
import com.billsnoop.model.ChargeBreakdown.ChargeLine;
import com.billsnoop.model.ElectricityBill;
import com.billsnoop.model.TariffSlab;
import com.billsnoop.model.TariffSlabNotFoundException;
import com.billsnoop.model.UtilityBill;
import com.billsnoop.model.WaterBill;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Core business logic: recomputes what a bill should cost under the provider's tariff slabs
 * and compares that with the amount the provider actually billed.
 */
public class TariffReconciliationService {
    private static final Logger logger = LoggerFactory.getLogger(TariffReconciliationService.class);

    /** Tax applied on the pre-tax total (sample electricity duty). */
    public static final double STATUTORY_TAX_RATE = 0.08;
    /** A slab whose max_units is at least this value has no upper limit. */
    public static final double UNCAPPED_SLAB_LIMIT = 999_999;
    /** Differences up to this many rupees are treated as rounding, not as a discrepancy. */
    private static final double TOLERANCE = 1.00;

    private final TariffSlabDao tariffSlabDao;

    public TariffReconciliationService() {
        this(new TariffSlabDao());
    }

    public TariffReconciliationService(TariffSlabDao tariffSlabDao) {
        this.tariffSlabDao = tariffSlabDao;
    }

    /**
     * Recalculates a bill slab by slab, then adds surcharges and tax.
     *
     * @throws TariffSlabNotFoundException if no slabs are registered for the bill's provider
     */
    public ChargeBreakdown computeCharges(UtilityBill bill) throws TariffSlabNotFoundException, SQLException {
        List<TariffSlab> slabs = new ArrayList<>(tariffSlabDao.findByProviderId(bill.getProviderId()));
        if (slabs.isEmpty()) {
            throw new TariffSlabNotFoundException(
                    "No statutory tariff slabs configured for provider ID: " + bill.getProviderId());
        }
        slabs.sort(Comparator.comparingDouble(TariffSlab::getMinUnits));

        String unit = bill.getUnitLabel();
        List<ChargeLine> lines = new ArrayList<>();
        double units = bill.getUnitsConsumed();
        double previousUpper = 0.0;
        double consumptionCharge = 0.0;

        for (int i = 0; i < slabs.size(); i++) {
            TariffSlab slab = slabs.get(i);
            // The last slab absorbs everything above it, even if it was configured with a cap.
            boolean uncapped = i == slabs.size() - 1 || slab.getMaxUnits() >= UNCAPPED_SLAB_LIMIT;
            double upper = uncapped ? Double.MAX_VALUE : slab.getMaxUnits();
            double unitsInSlab = Math.min(units, upper) - previousUpper;
            if (unitsInSlab <= 0) {
                break;
            }
            double cost = unitsInSlab * slab.getRatePerUnit();
            lines.add(new ChargeLine(slab.getTierName(),
                    String.format("%.1f %s x Rs. %.2f", unitsInSlab, unit, slab.getRatePerUnit()), round2(cost)));
            consumptionCharge += cost;
            previousUpper = upper;
        }

        double surcharges = 0.0;
        if (bill instanceof ElectricityBill elec) {
            double fuel = bill.getUnitsConsumed() * elec.getFuelAdjustmentCharge();
            lines.add(new ChargeLine("Fixed meter rent", "per billing cycle", round2(elec.getFixedMeterRent())));
            lines.add(new ChargeLine("Fuel adjustment charge",
                    String.format("%.1f %s x Rs. %.2f", bill.getUnitsConsumed(), unit, elec.getFuelAdjustmentCharge()),
                    round2(fuel)));
            surcharges = elec.getFixedMeterRent() + fuel;
        } else if (bill instanceof WaterBill water) {
            double sewerage = consumptionCharge * water.getSewerageRatioPercent();
            lines.add(new ChargeLine("Fixed service charge", "per billing cycle", round2(water.getFixedServiceCharge())));
            lines.add(new ChargeLine("Sewerage charge",
                    String.format("%.0f%% of water charge", water.getSewerageRatioPercent() * 100), round2(sewerage)));
            surcharges = water.getFixedServiceCharge() + sewerage;
        }

        double totalBeforeTax = consumptionCharge + surcharges;
        double tax = totalBeforeTax * STATUTORY_TAX_RATE;
        lines.add(new ChargeLine("Statutory tax",
                String.format("%.0f%% of Rs. %.2f", STATUTORY_TAX_RATE * 100, totalBeforeTax), round2(tax)));

        return new ChargeBreakdown(List.copyOf(lines), round2(totalBeforeTax + tax));
    }

    /**
     * Audits a bill: the expected total under the tariff versus the billed amount.
     *
     * @throws TariffSlabNotFoundException if no slabs are registered for the provider
     */
    public AuditDiscrepancy auditBill(UtilityBill bill) throws TariffSlabNotFoundException, SQLException {
        double legalExpectedTotal = computeCharges(bill).total();
        double delta = round2(bill.getBilledAmount() - legalExpectedTotal);

        String reason;
        String severity;
        if (delta > TOLERANCE) {
            severity = "CRITICAL";
            reason = String.format("Overcharged by Rs. %.2f. The billed amount exceeds the tariff slabs and permitted surcharges.", delta);
        } else if (delta < -TOLERANCE) {
            severity = "INFO";
            reason = String.format("Billed Rs. %.2f less than the tariff calculation (subsidy or rebate applied).", Math.abs(delta));
        } else {
            severity = "INFO";
            reason = "Bill matches the tariff calculation.";
        }

        // A stretched billing cycle pushes more units into the expensive slabs.
        if (bill.getBillingDays() > 31) {
            if (!"CRITICAL".equals(severity)) {
                severity = "WARNING";
            }
            reason += String.format(" Warning: the %d-day billing cycle is longer than a month, which can push consumption into a higher slab.",
                    bill.getBillingDays());
        }

        AuditDiscrepancy discrepancy = new AuditDiscrepancy(null, bill.getId() != null ? bill.getId() : 0,
                legalExpectedTotal, bill.getBilledAmount(), Math.max(0.0, delta), reason, severity);
        logger.info("Audit complete for account {}: {}", bill.getAccountNumber(), discrepancy);
        return discrepancy;
    }

    private static double round2(double value) {
        return Math.round(value * 100.0) / 100.0;
    }
}
