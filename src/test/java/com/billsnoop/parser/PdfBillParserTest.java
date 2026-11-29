package com.billsnoop.parser;

import com.billsnoop.model.BillParsingException;
import com.billsnoop.model.ElectricityBill;
import com.billsnoop.model.UtilityBill;
import com.billsnoop.model.WaterBill;
import com.billsnoop.util.SampleBillPdfGenerator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.YearMonth;

import static org.junit.jupiter.api.Assertions.*;

class PdfBillParserTest {
    private final PdfBillParser parser = new PdfBillParser();

    @Test
    void electricityBillFieldsAreExtracted(@TempDir Path dir) throws Exception {
        File pdf = SampleBillPdfGenerator.createBillPdf(dir.resolve("e.pdf").toFile(), "METRO POWER & ELECTRIC CORP",
                "ELECTRICITY BILL", "MP-8839210-A", YearMonth.of(2026, 9), 30, 412, "kWh", 3541.00);

        UtilityBill bill = parser.parse(pdf);

        assertInstanceOf(ElectricityBill.class, bill);
        assertEquals("MP-8839210-A", bill.getAccountNumber());
        assertEquals("2026-09", bill.getBillingMonth());
        assertEquals(30, bill.getBillingDays());
        assertEquals(412.0, bill.getUnitsConsumed(), 0.001);
        assertEquals(3541.00, bill.getBilledAmount(), 0.001);
    }

    @Test
    void waterBillIsRecognised(@TempDir Path dir) throws Exception {
        File pdf = SampleBillPdfGenerator.createBillPdf(dir.resolve("w.pdf").toFile(), "CITY CLEAN WATER BOARD",
                "WATER SUPPLY AND SEWERAGE BILL", "CW-5521873", YearMonth.of(2026, 10), 31, 28, "kL", 421.20);

        UtilityBill bill = parser.parse(pdf);

        assertInstanceOf(WaterBill.class, bill);
        assertEquals("kL", bill.getUnitLabel());
        assertEquals(28.0, bill.getUnitsConsumed(), 0.001);
        assertEquals(421.20, bill.getBilledAmount(), 0.001);
    }

    @Test
    void billingMonthFormats() {
        assertEquals(YearMonth.of(2026, 9), PdfBillParser.parseBillingMonth("2026-09"));
        assertEquals(YearMonth.of(2026, 9), PdfBillParser.parseBillingMonth("Sep 2026"));
        assertEquals(YearMonth.of(2026, 9), PdfBillParser.parseBillingMonth("September-2026"));
        assertEquals(YearMonth.of(2026, 9), PdfBillParser.parseBillingMonth("09/2026"));
        assertEquals(YearMonth.of(2026, 9), PdfBillParser.parseBillingMonth("01-Sep-2026 to 30-Sep-2026"));
        assertNull(PdfBillParser.parseBillingMonth("not a date"));
        assertNull(PdfBillParser.parseBillingMonth("2026-13"));
    }

    @Test
    void nonPdfFileIsRejectedWithoutLeakingItsPath(@TempDir Path dir) throws Exception {
        Path fake = dir.resolve("fake.pdf");
        Files.writeString(fake, "this is not a pdf");

        BillParsingException e = assertThrows(BillParsingException.class, () -> parser.parse(fake.toFile()));
        assertFalse(e.getUserMessage().contains(dir.toString()));
    }

    @Test
    void missingFileIsRejected(@TempDir Path dir) {
        assertThrows(BillParsingException.class, () -> parser.parse(dir.resolve("nope.pdf").toFile()));
    }
}
