package com.billsnoop.service;

import com.billsnoop.dao.TariffSlabDao;
import com.billsnoop.model.AuditDiscrepancy;
import com.billsnoop.model.ElectricityBill;
import com.billsnoop.model.TariffSlab;
import com.billsnoop.model.TariffSlabNotFoundException;
import com.billsnoop.model.WaterBill;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class TariffReconciliationServiceTest {

    /** Slabs held in memory so the engine can be tested without a database. */
    private static TariffReconciliationService serviceWith(TariffSlab... slabs) {
        return new TariffReconciliationService(new TariffSlabDao() {
            @Override
            public List<TariffSlab> findByProviderId(int providerId) {
                return List.of(slabs);
            }
        });
    }

    private static final TariffReconciliationService ELECTRICITY = serviceWith(
            new TariffSlab(1, 1, "Slab 1", 0, 100, 4.50, 2026),
            new TariffSlab(2, 1, "Slab 2", 101, 300, 6.50, 2026),
            new TariffSlab(3, 1, "Slab 3", 301, 999999, 8.00, 2026));

    private static ElectricityBill electricity(double units, double billed, int days) {
        // fuel adjustment Rs. 0.20/kWh, meter rent Rs. 50
        return new ElectricityBill(null, 1, 1, "ACC-1", "2026-09", days, units, billed, 0.20, 50.00);
    }

    @Test
    void chargesAcrossAllThreeSlabs() throws Exception {
        // 100*4.50 + 200*6.50 + 112*8.00 = 2646.00; + 50 rent + 82.40 fuel = 2778.40; + 8% tax = 3000.67
        assertEquals(3000.67, ELECTRICITY.computeCharges(electricity(412, 0, 30)).total(), 0.001);
    }

    @Test
    void usageInsideFirstSlabOnly() throws Exception {
        // 80*4.50 = 360; + 50 + 16 = 426; * 1.08 = 460.08
        assertEquals(460.08, ELECTRICITY.computeCharges(electricity(80, 0, 30)).total(), 0.001);
    }

    @Test
    void slabBoundaryIsNotDoubleCounted() throws Exception {
        // exactly 300 units: 100*4.50 + 200*6.50 = 1750; + 50 + 60 = 1860; * 1.08 = 2008.80
        assertEquals(2008.80, ELECTRICITY.computeCharges(electricity(300, 0, 30)).total(), 0.001);
    }

    @Test
    void exactBillIsNotFlagged() throws Exception {
        AuditDiscrepancy result = ELECTRICITY.auditBill(electricity(412, 3000.67, 30));
        assertEquals("INFO", result.getSeverity());
        assertEquals(0.0, result.getOverchargeAmount(), 0.001);
        assertFalse(result.hasOvercharge());
    }

    @Test
    void overchargeIsCriticalWithExactDelta() throws Exception {
        AuditDiscrepancy result = ELECTRICITY.auditBill(electricity(412, 3541.00, 30));
        assertEquals("CRITICAL", result.getSeverity());
        assertEquals(540.33, result.getOverchargeAmount(), 0.001);
        assertEquals(3000.67, result.getExpectedAmount(), 0.001);
    }

    @Test
    void underchargeIsReportedWithoutOvercharge() throws Exception {
        AuditDiscrepancy result = ELECTRICITY.auditBill(electricity(412, 2500.00, 30));
        assertEquals("INFO", result.getSeverity());
        assertEquals(0.0, result.getOverchargeAmount(), 0.001);
        assertTrue(result.getDiscrepancyReason().contains("less than"));
    }

    @Test
    void longBillingCycleRaisesWarning() throws Exception {
        AuditDiscrepancy result = ELECTRICITY.auditBill(electricity(412, 3000.67, 38));
        assertEquals("WARNING", result.getSeverity());
        assertTrue(result.getDiscrepancyReason().contains("38-day"));
    }

    @Test
    void waterBillAddsSewerageAndServiceCharge() throws Exception {
        TariffReconciliationService water = serviceWith(
                new TariffSlab(1, 2, "Slab 1", 0, 20, 8.00, 2026),
                new TariffSlab(2, 2, "Slab 2", 21, 999999, 15.00, 2026));
        WaterBill bill = new WaterBill(null, 1, 2, "W-1", "2026-09", 30, 28, 0, 0.25, 40.00);
        // 20*8 + 8*15 = 280; sewerage 25% = 70; + 40 = 390; * 1.08 = 421.20
        assertEquals(421.20, water.computeCharges(bill).total(), 0.001);
    }

    @Test
    void missingSlabsThrow() {
        assertThrows(TariffSlabNotFoundException.class, () -> serviceWith().auditBill(electricity(100, 500, 30)));
    }
}
