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
import java.util.Optional;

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

    /** Usage analysis for one user. Anomaly and forecast are null until there are enough bills. */
    public record Insights(String utilityType, String unitLabel, List<ConsumptionDataPoint> series,
                           AnomalyReport anomaly, ForecastResult forecast, String forecastMonth) {
    }

    /**
     * Parses and audits a bill PDF.
     *
     * @param saveForUserId the account to store the result under, or null to audit without saving
     */
    public AuditedBill auditPdf(File pdf, Integer saveForUserId)
            throws BillParsingException, TariffSlabNotFoundException, SQLException {
        UtilityBill bill = parser.parse(pdf);
        Provider provider = providerDao.findByUtilityType(bill.getUtilityType())
                .orElseThrow(() -> new TariffSlabNotFoundException(
                        "No provider is configured for " + bill.getUtilityType() + " bills"));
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

    /** A single bill, only if it belongs to the given user. */
    public Optional<AuditedBill> find(int userId, int billId) throws SQLException, TariffSlabNotFoundException {
        Optional<UtilityBill> bill = billDao.findById(billId);
        if (bill.isEmpty() || bill.get().getUserId() != userId) {
            return Optional.empty();
        }
        return Optional.of(toAudited(bill.get()));
    }

    public boolean delete(int userId, int billId) throws SQLException {
        Optional<UtilityBill> bill = billDao.findById(billId);
        return bill.isPresent() && bill.get().getUserId() == userId && billDao.deleteById(billId);
    }

    public void markDisputed(UtilityBill bill) throws SQLException {
        bill.setStatus("DISPUTED");
        billDao.update(bill);
    }

    /**
     * Builds the consumption series for the utility of the user's most recent bill, then runs
     * anomaly detection on the latest month and forecasts the next one.
     */
    public Insights insights(int userId) throws SQLException {
        List<UtilityBill> all = billDao.findByUserId(userId);
        if (all.isEmpty()) {
            return new Insights(null, null, List.of(), null, null, null);
        }
        UtilityBill latest = all.get(all.size() - 1);
        List<UtilityBill> bills = all.stream()
                .filter(b -> b.getProviderId() == latest.getProviderId())
                .toList();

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
        if (series.size() >= ConsumptionForecaster.MIN_HISTORY) {
            forecast = forecaster.forecastNextMonth(series, units -> expectedCost(latest, units));
            forecastMonth = YearMonth.parse(latest.getBillingMonth()).plusMonths(1).toString();
        }
        return new Insights(latest.getUtilityType(), latest.getUnitLabel(), series, anomaly, forecast, forecastMonth);
    }

    /** What the given consumption would cost under the tariff of the template bill's provider. */
    private double expectedCost(UtilityBill template, double units) {
        UtilityBill projected = UtilityBill.ofType(template.getUtilityType());
        projected.setProviderId(template.getProviderId());
        projected.setUnitsConsumed(units);
        try {
            return reconciliation.computeCharges(projected).total();
        } catch (TariffSlabNotFoundException | SQLException e) {
            throw new IllegalStateException("Cannot price the forecast: " + e.getMessage(), e);
        }
    }

    private AuditedBill toAudited(UtilityBill bill) throws SQLException, TariffSlabNotFoundException {
        Provider provider = providerDao.findById(bill.getProviderId())
                .orElseThrow(() -> new SQLException("Bill " + bill.getId() + " references a missing provider"));
        // Every stored bill has a stored audit; recompute only if the row is somehow missing.
        Optional<AuditDiscrepancy> stored = discrepancyDao.findByBillId(bill.getId());
        AuditDiscrepancy discrepancy = stored.isPresent() ? stored.get() : reconciliation.auditBill(bill);
        return new AuditedBill(bill, discrepancy, provider);
    }
}
