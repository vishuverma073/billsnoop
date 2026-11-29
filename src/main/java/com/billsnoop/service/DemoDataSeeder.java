package com.billsnoop.service;

import com.billsnoop.dao.UserDao;
import com.billsnoop.model.ElectricityBill;
import com.billsnoop.model.User;
import com.billsnoop.model.WaterBill;
import com.billsnoop.util.SampleBillPdfGenerator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.time.YearMonth;
import java.util.Optional;

/**
 * Prepares the demo experience: writes sample bill PDFs and loads six months of them into a
 * read-only demo account through the real pipeline (PDF parser -> tariff audit -> database).
 * Signed-out visitors see this account's data.
 */
public final class DemoDataSeeder {
    private static final Logger logger = LoggerFactory.getLogger(DemoDataSeeder.class);

    public static final String DEMO_EMAIL = "demo@billsnoop.local";
    public static final String DEMO_ACCOUNT_NUMBER = "MP-8839210-A";
    private static final double[] DEMO_UNITS = {280, 295, 320, 340, 330, 412};
    /** The provider's "mistake" on the latest sample bill: 18% above the tariff. */
    private static final double OVERCHARGE_FACTOR = 1.18;

    private DemoDataSeeder() {
    }

    /** The sample bill offered by the "Audit sample bill" button: the overcharged latest month. */
    public static File overchargedSample(File sampleDir, YearMonth latestMonth) {
        return new File(sampleDir, "Sample_Electricity_Bill_" + latestMonth + ".pdf");
    }

    /**
     * @param latestMonth billing month of the newest sample bill; the five months before it are also generated
     * @return the demo user
     */
    public static User seed(File sampleDir, YearMonth latestMonth, BillAuditService audits) throws Exception {
        UserDao userDao = new UserDao();
        Optional<User> existing = userDao.findByEmail(DEMO_EMAIL);
        // "!" is not a valid password hash, so nobody can sign in as the demo account.
        User demo = existing.isPresent() ? existing.get()
                : userDao.create("Demo Household", DEMO_EMAIL, "!", "742 Evergreen Terrace");
        boolean loadLedger = audits.ledger(demo.id()).isEmpty();

        for (int i = 0; i < DEMO_UNITS.length; i++) {
            YearMonth month = latestMonth.minusMonths(DEMO_UNITS.length - 1 - i);
            boolean isLatest = i == DEMO_UNITS.length - 1;

            ElectricityBill template = new ElectricityBill();
            template.setProviderId(1);
            template.setUnitsConsumed(DEMO_UNITS[i]);
            double correct = audits.breakdown(template).total();
            double billed = isLatest ? Math.round(correct * OVERCHARGE_FACTOR) : correct;

            File pdf = new File(sampleDir, "Sample_Electricity_Bill_" + month + ".pdf");
            SampleBillPdfGenerator.createBillPdf(pdf, "METRO POWER & ELECTRIC CORP", "ELECTRICITY BILL",
                    DEMO_ACCOUNT_NUMBER, month, 30, DEMO_UNITS[i], "kWh", billed);
            if (loadLedger) {
                audits.auditPdf(pdf, demo.id());
            }
        }

        // One water bill too, so the second utility type can be tried by uploading it.
        WaterBill water = new WaterBill();
        water.setProviderId(2);
        water.setUnitsConsumed(28);
        SampleBillPdfGenerator.createBillPdf(new File(sampleDir, "Sample_Water_Bill_" + latestMonth + ".pdf"),
                "CITY CLEAN WATER BOARD", "WATER SUPPLY AND SEWERAGE BILL", "CW-5521873", latestMonth, 30,
                28, "kL", audits.breakdown(water).total());

        logger.info("Sample bills written to {}", sampleDir.getAbsolutePath());
        return demo;
    }
}
