package com.billsnoop.service;

import com.billsnoop.dao.AuditDiscrepancyDao;
import com.billsnoop.dao.BillDao;
import com.billsnoop.dao.ProviderDao;
import com.billsnoop.ml.AnomalyDetector;
import com.billsnoop.ml.AnomalyReport;
import com.billsnoop.ml.ConsumptionDataPoint;
import com.billsnoop.ml.ConsumptionForecaster;
import com.billsnoop.ml.ConsumptionForecaster.ForecastResult;
import com.billsnoop.ml.SeasonalTemperatureProfile;
import com.billsnoop.model.AuditDiscrepancy;
import com.billsnoop.model.AuditedBill;
import com.billsnoop.model.BillParsingException;
import com.billsnoop.model.ChargeBreakdown;
import com.billsnoop.model.Provider;
import com.billsnoop.model.TariffSlabNotFoundException;
import com.billsnoop.model.UtilityBill;
import com.billsnoop.parser.PdfBillParser;

import java.io.File;
import java.sql.SQLException;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

/**
 * Application service tying the pipeline together:
 * PDF -> parsed bill -> tariff audit -> database, plus the ledger and usage insights read back from it.
 */
public class BillAuditService {
    private final PdfBillParser parser = new PdfBillParser();
    private final TariffReconciliationService reconciliation = new TariffReconciliationService();
    private final BillDao billDao = new BillDao();
    private final AuditDiscrepancyDao discrepancyDao = new AuditDiscrepancyDao();
    private final ProviderDao providerDao = new ProviderDao();
    private final AnomalyDetector anomalyDetector = new AnomalyDetector();
    private final ConsumptionForecaster forecaster = new ConsumptionForecaster();

    /**
     * Usage analysis for one user. Anomaly and forecast are null until there are enough bills.
     * forecastCost is what the forecast consumption would cost under the tariff.
     */
    public record Insights(String utilityType, String unitLabel, List<ConsumptionDataPoint> series,
                           AnomalyReport anomaly, ForecastResult forecast, String forecastMonth,
                           double forecastCost) {
    }

    /**
     * Parses and audits a bill PDF.
     *
     * @param saveForUserId the account to store the result under, or null to audit without saving
     */
    public AuditedBill auditPdf(File pdf, Integer saveForUserId)
            throws BillParsingException, TariffSlabNotFoundException, SQLException {
        UtilityBill bill = parser.parse(pdf);
        Provider provider = providerDao.findByUtilityType(bill.getUtilityType());
        if (provider == null) {
            throw new TariffSlabNotFoundException("No provider is configured for " + bill.getUtilityType() + " bills");
        }
        bill.setProviderId(provider.id());

        AuditDiscrepancy discrepancy = reconciliation.auditBill(bill);
        bill.setStatus("AUDITED");
        if (saveForUserId != null) {
            bill.setUserId(saveForUserId);
            billDao.saveAudit(bill, discrepancy);
        }
        return new AuditedBill(bill, discrepancy, provider);
    }

    /** The slab-by-slab recalculation behind a bill's expected amount. */
    public ChargeBreakdown breakdown(UtilityBill bill) throws TariffSlabNotFoundException, SQLException {
        return reconciliation.computeCharges(bill);
    }

    /** All audited bills of a user, oldest billing month first. */
    public List<AuditedBill> ledger(int userId) throws SQLException, TariffSlabNotFoundException {
        List<AuditedBill> ledger = new ArrayList<>();
        for (UtilityBill bill : billDao.findByUserId(userId)) {
            ledger.add(toAudited(bill));
        }
        return ledger;
    }

    /** A single bill, or null if it does not exist or belongs to another user. */
    public AuditedBill find(int userId, int billId) throws SQLException, TariffSlabNotFoundException {
        UtilityBill bill = billDao.findById(billId).orElse(null);
        if (bill == null || bill.getUserId() != userId) {
            return null;
        }
        return toAudited(bill);
    }

    /** Deletes a bill. Returns false if it does not exist or belongs to another user. */
    public boolean delete(int userId, int billId) throws SQLException {
        UtilityBill bill = billDao.findById(billId).orElse(null);
        if (bill == null || bill.getUserId() != userId) {
            return false;
        }
        return billDao.deleteById(billId);
    }

    public void markDisputed(UtilityBill bill) throws SQLException {
        bill.setStatus("DISPUTED");
        billDao.update(bill);
    }

    /**
     * Builds the consumption series for the utility of the user's most recent bill, then runs
     * anomaly detection on the latest month and forecasts the next one.
     */
    public Insights insights(int userId) throws SQLException, TariffSlabNotFoundException {
        List<UtilityBill> all = billDao.findByUserId(userId);
        if (all.isEmpty()) {
            return new Insights(null, null, List.of(), null, null, null, 0.0);
        }
        UtilityBill latest = all.get(all.size() - 1);
        // Keep only the bills from the same provider as the latest one.
        List<UtilityBill> bills = new ArrayList<>();
        for (UtilityBill bill : all) {
            if (bill.getProviderId() == latest.getProviderId()) {
                bills.add(bill);
            }
        }

        YearMonth first = YearMonth.parse(bills.get(0).getBillingMonth());
        List<ConsumptionDataPoint> series = new ArrayList<>();
        for (UtilityBill bill : bills) {
            YearMonth month = YearMonth.parse(bill.getBillingMonth());
            // Index by calendar distance so a skipped month leaves a gap in the trend line.
            int index = (int) ChronoUnit.MONTHS.between(first, month) + 1;
            series.add(new ConsumptionDataPoint(index, bill.getBillingMonth(), bill.getUnitsConsumed(),
                    SeasonalTemperatureProfile.meanTemperature(month), bill.getBilledAmount()));
        }

        AnomalyReport anomaly = null;
        if (series.size() > AnomalyDetector.MIN_HISTORY) {
            anomaly = anomalyDetector.detectAnomaly(series.subList(0, series.size() - 1), series.get(series.size() - 1));
        }

        ForecastResult forecast = null;
        String forecastMonth = null;
        double forecastCost = 0.0;
        if (series.size() >= ConsumptionForecaster.MIN_HISTORY) {
            forecast = forecaster.forecastNextMonth(series);
            forecastMonth = YearMonth.parse(latest.getBillingMonth()).plusMonths(1).toString();

            // Price the predicted units with the same tariff calculation used for audits.
            UtilityBill projected = UtilityBill.ofType(latest.getUtilityType());
            projected.setProviderId(latest.getProviderId());
            projected.setUnitsConsumed(forecast.predictedUnits());
            forecastCost = reconciliation.computeCharges(projected).total();
        }
        return new Insights(latest.getUtilityType(), latest.getUnitLabel(), series, anomaly, forecast,
                forecastMonth, forecastCost);
    }

    private AuditedBill toAudited(UtilityBill bill) throws SQLException, TariffSlabNotFoundException {
        Provider provider = providerDao.findById(bill.getProviderId());
        if (provider == null) {
            throw new SQLException("Bill " + bill.getId() + " references a missing provider");
        }
        // Every stored bill has a stored audit; recompute only if the row is somehow missing.
        AuditDiscrepancy discrepancy = discrepancyDao.findByBillId(bill.getId());
        if (discrepancy == null) {
            discrepancy = reconciliation.auditBill(bill);
        }
        return new AuditedBill(bill, discrepancy, provider);
    }
}
