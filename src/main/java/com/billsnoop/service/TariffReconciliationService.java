package com.billsnoop.service;

import com.billsnoop.dao.TariffSlabDao;
import com.billsnoop.model.AuditDiscrepancy;
import com.billsnoop.model.ElectricityBill;
import com.billsnoop.model.TariffSlab;
import com.billsnoop.model.TariffSlabNotFoundException;
import com.billsnoop.model.UtilityBill;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.sql.SQLException;
import java.util.Comparator;
import java.util.List;

/**
 * Core Business Logic Service for reconciling utility bills against statutory slabs.
 * Fulfills OOP Principles, Collections (List, Streams), Exception Handling, and Math Precision.
 */
public class TariffReconciliationService {
    private static final Logger logger = LoggerFactory.getLogger(TariffReconciliationService.class);

    private final TariffSlabDao tariffSlabDao;
    private static final double STATUTORY_TAX_RATE = 0.08; // 8% standard regulatory tax

    public TariffReconciliationService() {
        this.tariffSlabDao = new TariffSlabDao();
    }

    public TariffReconciliationService(TariffSlabDao tariffSlabDao) {
        this.tariffSlabDao = tariffSlabDao;
    }

    /**
     * Reconciles a bill by computing expected tiered slab costs and comparing to billed amounts.
     *
     * @param bill The utility bill to audit
     * @return AuditDiscrepancy containing exact legal recalculation and delta
     * @throws TariffSlabNotFoundException If no slabs are registered for the provider
     * @throws SQLException If database access fails
     */
    public AuditDiscrepancy auditBill(UtilityBill bill) throws TariffSlabNotFoundException, SQLException {
        logger.info("Auditing bill for account {} (Units: {}, Billed: ${})",
                bill.getAccountNumber(), bill.getUnitsConsumed(), bill.getBilledAmount());

        List<TariffSlab> slabs = tariffSlabDao.findByProviderId(bill.getProviderId());
        if (slabs == null || slabs.isEmpty()) {
            throw new TariffSlabNotFoundException("No statutory tariff slabs configured for provider ID: " + bill.getProviderId());
        }

        // Sort slabs by minUnits ascending using Collections/Comparator
        slabs.sort(Comparator.comparingDouble(TariffSlab::getMinUnits));

        // 1. Calculate tiered energy base cost
        double unitsRemaining = bill.getUnitsConsumed();
        double baseCalculatedCost = 0.0;

        for (TariffSlab slab : slabs) {
            if (unitsRemaining <= 0) break;

            double slabCapacity = slab.getMaxUnits() - slab.getMinUnits() + (slab.getMinUnits() == 0 ? 0 : 1);
            if (slab.getMaxUnits() >= 999999) { // Uncapped final tier
                slabCapacity = Double.MAX_VALUE;
            }

            double unitsInThisSlab = Math.min(unitsRemaining, slabCapacity);
            double slabCost = unitsInThisSlab * slab.getRatePerUnit();
            baseCalculatedCost += slabCost;
            unitsRemaining -= unitsInThisSlab;

            logger.debug("Slab [{}] - {} units @ ${} = ${}",
                    slab.getTierName(), unitsInThisSlab, slab.getRatePerUnit(), slabCost);
        }

        // 2. Add fixed rents and surcharges (Electricity or Water specific)
        double surcharges = 0.0;
        if (bill instanceof ElectricityBill elecBill) {
            surcharges += elecBill.getFixedMeterRent();
            surcharges += (bill.getUnitsConsumed() * elecBill.getFuelAdjustmentCharge());
        } else if (bill instanceof com.billsnoop.model.WaterBill waterBill) {
            surcharges += waterBill.getFixedServiceCharge();
            surcharges += (baseCalculatedCost * waterBill.getSewerageRatioPercent());
        }

        // 3. Add statutory tax
        double totalBeforeTax = baseCalculatedCost + surcharges;
        double taxAmount = totalBeforeTax * STATUTORY_TAX_RATE;
        double legalExpectedTotal = Math.round((totalBeforeTax + taxAmount) * 100.0) / 100.0;

        // 4. Determine discrepancy
        double overchargeDelta = Math.round((bill.getBilledAmount() - legalExpectedTotal) * 100.0) / 100.0;

        String reason;
        String severity;

        if (overchargeDelta > 1.00) {
            severity = "CRITICAL";
            reason = String.format("Overcharged by Rs. %.2f. Utility company applied non-statutory tariff slabs or excessive surcharges.", overchargeDelta);
        } else if (overchargeDelta < -1.00) {
            severity = "INFO";
            reason = String.format("Undercharged by Rs. %.2f (Subsidized or rebate applied).", Math.abs(overchargeDelta));
        } else {
            severity = "INFO";
            reason = "Exact match with statutory tariff regulations. Bill is accurate.";
        }

        // Check if billing days exceeded standard 30 days (artificial slab inflation)
        if (bill.getBillingDays() > 31) {
            if (!"CRITICAL".equals(severity)) {
                severity = "WARNING";
            }
            reason += String.format(" [Warning: Extended %d-day billing cycle pushed consumption into higher rate tier]", bill.getBillingDays());
        }

        AuditDiscrepancy discrepancy = new AuditDiscrepancy(
                null,
                bill.getId() != null ? bill.getId() : 0,
                legalExpectedTotal,
                bill.getBilledAmount(),
                Math.max(0.0, overchargeDelta),
                reason,
                severity
        );

        logger.info("Audit complete: {}", discrepancy);
        return discrepancy;
    }
}
