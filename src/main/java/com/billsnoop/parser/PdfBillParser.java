package com.billsnoop.parser;

import com.billsnoop.model.BillParsingException;
import com.billsnoop.model.UtilityBill;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.time.Month;
import java.time.YearMonth;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * PDF ingestion using Apache PDFBox 3.x.
 * Extracts the text layer of a utility statement and pulls the billing fields out with regular expressions.
 */
public class PdfBillParser {
    private static final Logger logger = LoggerFactory.getLogger(PdfBillParser.class);

    private static final String NUMBER = "([0-9][0-9,]*(?:\\.[0-9]+)?)";
    private static final Pattern ACCOUNT_PATTERN = Pattern.compile(
            "\\b(?:Account|Consumer|CA)\\b\\s*(?:Number|No\\.?|ID|#)?\\s*[:\\s]\\s*([A-Za-z0-9][A-Za-z0-9\\-/]*)", Pattern.CASE_INSENSITIVE);
    private static final Pattern BILLING_MONTH_PATTERN = Pattern.compile(
            "(?:Billing\\s*Month|Bill\\s*Month|Bill\\s*Period|Billing\\s*Period|Billing\\s*Date|Bill\\s*Date)\\s*[:\\s]\\s*([^\\r\\n]+)", Pattern.CASE_INSENSITIVE);
    private static final Pattern UNITS_PATTERN = Pattern.compile(
            "(?:Total\\s*Consumption|Units\\s*Consumed|Net\\s*Units|Consumption|Units|Usage|Total\\s*kWh)\\s*[:\\s]\\s*" + NUMBER, Pattern.CASE_INSENSITIVE);
    private static final Pattern AMOUNT_PATTERN = Pattern.compile(
            "(?:Total\\s*Amount\\s*Due|Net\\s*Amount\\s*Payable|Amount\\s*Payable|Amount\\s*Billed|Total\\s*Due|Gross\\s*Amount)\\s*[:\\s]\\s*(?:Rs\\.?|INR|\\u20B9|\\$)?\\s*" + NUMBER, Pattern.CASE_INSENSITIVE);
    private static final Pattern BILLING_DAYS_PATTERN = Pattern.compile(
            "(?:Billing\\s*Days|Period\\s*Days|No\\.?\\s*of\\s*Days)\\s*[:\\s]\\s*([0-9]+)", Pattern.CASE_INSENSITIVE);

    private static final Pattern ISO_MONTH = Pattern.compile("(\\d{4})-(\\d{1,2})(?!\\d)");
    private static final Pattern NAMED_MONTH = Pattern.compile("([A-Za-z]{3,9})[\\s\\-,/]*(\\d{4})");
    private static final Pattern NUMERIC_MONTH = Pattern.compile("(?<!\\d)(\\d{1,2})[/\\-](\\d{4})");

    /**
     * Parses a digital utility bill PDF into an ElectricityBill or WaterBill.
     * The returned bill has no user or provider assigned yet.
     *
     * @throws BillParsingException if the PDF is unreadable or a mandatory field is missing
     */
    public UtilityBill parse(File file) throws BillParsingException {
        if (file == null || !file.exists()) {
            throw new BillParsingException("The PDF file does not exist", file != null ? file.getPath() : "null");
        }
        String path = file.getAbsolutePath();

        String text;
        try (PDDocument document = Loader.loadPDF(file)) {
            if (document.isEncrypted()) {
                throw new BillParsingException("The PDF is password protected", path);
            }
            text = new PDFTextStripper().getText(document);
        } catch (IOException e) {
            throw new BillParsingException("The file is not a readable PDF document", path, e);
        }

        if (text == null || text.isBlank()) {
            throw new BillParsingException("The PDF contains no extractable text (it may be a scanned image)", path);
        }

        Double units = findNumber(UNITS_PATTERN, text);
        Double amount = findNumber(AMOUNT_PATTERN, text);
        if (units == null || units <= 0) {
            throw new BillParsingException("Could not find the units consumed on this bill", path);
        }
        if (amount == null || amount <= 0) {
            throw new BillParsingException("Could not find the total amount due on this bill", path);
        }
        String monthText = find(BILLING_MONTH_PATTERN, text);
        YearMonth month = monthText == null ? null : parseBillingMonth(monthText);
        if (month == null) {
            throw new BillParsingException("Could not find the billing month on this bill", path);
        }

        String account = find(ACCOUNT_PATTERN, text);
        Double days = findNumber(BILLING_DAYS_PATTERN, text);

        UtilityBill bill = UtilityBill.ofType(detectUtilityType(text));
        bill.setAccountNumber(account != null ? account : "UNKNOWN");
        bill.setBillingMonth(month.toString());
        bill.setBillingDays(days != null && days > 0 ? days.intValue() : 30);
        bill.setUnitsConsumed(units);
        bill.setBilledAmount(amount);

        logger.info("Parsed PDF into {}", bill);
        return bill;
    }

    /** Accepts "2026-09", "Sep 2026", "September-2026" and "09/2026". Returns null when none match. */
    static YearMonth parseBillingMonth(String text) {
        try {
            Matcher iso = ISO_MONTH.matcher(text);
            if (iso.find()) {
                return YearMonth.of(Integer.parseInt(iso.group(1)), Integer.parseInt(iso.group(2)));
            }
            Matcher named = NAMED_MONTH.matcher(text);
            while (named.find()) {
                String prefix = named.group(1).substring(0, 3).toUpperCase(Locale.ROOT);
                for (Month m : Month.values()) {
                    if (m.name().startsWith(prefix)) {
                        return YearMonth.of(Integer.parseInt(named.group(2)), m);
                    }
                }
            }
            Matcher numeric = NUMERIC_MONTH.matcher(text);
            if (numeric.find()) {
                return YearMonth.of(Integer.parseInt(numeric.group(2)), Integer.parseInt(numeric.group(1)));
            }
        } catch (RuntimeException ignored) {
            // an out-of-range month number: treat as not found
        }
        return null;
    }

    private static String detectUtilityType(String text) {
        String lower = text.toLowerCase(Locale.ROOT);
        if (lower.contains("kwh") || lower.contains("electric")) {
            return "ELECTRICITY";
        }
        return lower.contains("water") || lower.contains("sewer") ? "WATER" : "ELECTRICITY";
    }

    private static String find(Pattern pattern, String text) {
        Matcher matcher = pattern.matcher(text);
        return matcher.find() ? matcher.group(1).trim() : null;
    }

    private static Double findNumber(Pattern pattern, String text) {
        String raw = find(pattern, text);
        if (raw == null) {
            return null;
        }
        try {
            return Double.parseDouble(raw.replace(",", ""));
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
