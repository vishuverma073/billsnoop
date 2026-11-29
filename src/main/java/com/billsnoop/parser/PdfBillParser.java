package com.billsnoop.parser;

import com.billsnoop.model.BillParsingException;
import com.billsnoop.model.ElectricityBill;
import com.billsnoop.model.UtilityBill;
import com.billsnoop.model.WaterBill;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * PDF Ingestion Engine using Apache PDFBox 3.x.
 * Extracts textual streams from uploaded utility statements and parses key billing metadata.
 */
public class PdfBillParser {
    private static final Logger logger = LoggerFactory.getLogger(PdfBillParser.class);

    // Regular Expression patterns for key bill metadata
    private static final Pattern ACCOUNT_PATTERN = Pattern.compile("Account\\s*(?:Number|No|#)?[:\\s]*([A-Za-z0-9\\-]+)", Pattern.CASE_INSENSITIVE);
    private static final Pattern BILLING_MONTH_PATTERN = Pattern.compile("(?:Billing\\s*Month|Bill\\s*Period|Billing\\s*Date)[:\\s]*([A-Za-z0-9\\-]+)", Pattern.CASE_INSENSITIVE);
    private static final Pattern UNITS_PATTERN = Pattern.compile("(?:Units|Consumption|Usage|Total\\s*kWh|Gallons)[:\\s]*([0-9]+(?:\\.[0-9]+)?)\\s*(?:kWh|Gal|Units)?", Pattern.CASE_INSENSITIVE);
    private static final Pattern AMOUNT_PATTERN = Pattern.compile("(?:Total\\s*Amount\\s*Due|Amount\\s*Billed|Total\\s*Due|Gross\\s*Amount)[:\\s]*\\$?([0-9]+(?:\\.[0-9]+)?)", Pattern.CASE_INSENSITIVE);
    private static final Pattern BILLING_DAYS_PATTERN = Pattern.compile("(?:Billing\\s*Days|Period\\s*Days)[:\\s]*([0-9]+)", Pattern.CASE_INSENSITIVE);

    /**
     * Parses a digital utility bill PDF and returns a structured UtilityBill object.
     *
     * @param file The PDF file on disk
     * @param defaultUserId The ID of the user performing the audit
     * @param defaultProviderId The ID of the provider in the database
     * @return Extracted UtilityBill (ElectricityBill or WaterBill)
     * @throws BillParsingException If PDF is unreadable or required fields are missing
     */
    public UtilityBill parse(File file, int defaultUserId, int defaultProviderId) throws BillParsingException {
        if (file == null || !file.exists()) {
            throw new BillParsingException("Specified PDF file does not exist or is null", file != null ? file.getPath() : "null");
        }

        logger.info("Starting PDF ingestion for file: {}", file.getAbsolutePath());
        String extractedText;

        try (PDDocument document = Loader.loadPDF(file)) {
            if (document.isEncrypted()) {
                throw new BillParsingException("PDF is password protected or encrypted", file.getAbsolutePath());
            }

            PDFTextStripper textStripper = new PDFTextStripper();
            extractedText = textStripper.getText(document);
        } catch (IOException e) {
            logger.error("Failed to read PDF byte stream via PDFBox", e);
            throw new BillParsingException("Failed to read PDF document stream", file.getAbsolutePath(), e);
        }

        if (extractedText == null || extractedText.trim().isEmpty()) {
            throw new BillParsingException("PDF contains no extractable text (may be a raw raster scan or blank)", file.getAbsolutePath());
        }

        logger.debug("Extracted {} characters of text from PDF.", extractedText.length());

        // Extract metadata using regex
        String accountNumber = extractRegex(ACCOUNT_PATTERN, extractedText, "ACC-UNKNOWN");
        String billingMonth = extractRegex(BILLING_MONTH_PATTERN, extractedText, "2026-09");
        double unitsConsumed = extractDoubleRegex(UNITS_PATTERN, extractedText, 0.0);
        double billedAmount = extractDoubleRegex(AMOUNT_PATTERN, extractedText, 0.0);
        int billingDays = extractIntRegex(BILLING_DAYS_PATTERN, extractedText, 30);

        if (unitsConsumed <= 0.0 || billedAmount <= 0.0) {
            throw new BillParsingException(
                    String.format("Failed to extract mandatory billing metrics (Units: %.1f, Amount: $%.2f)", unitsConsumed, billedAmount),
                    file.getAbsolutePath()
            );
        }

        // Determine bill type (Check for water indicators or default to electricity)
        boolean isWater = extractedText.toLowerCase().contains("water") || extractedText.toLowerCase().contains("gallons");

        UtilityBill bill;
        if (isWater) {
            bill = new WaterBill(null, defaultUserId, defaultProviderId, accountNumber, billingMonth, billingDays, unitsConsumed, billedAmount, 0.75, 8.00);
        } else {
            bill = new ElectricityBill(null, defaultUserId, defaultProviderId, accountNumber, billingMonth, billingDays, unitsConsumed, billedAmount, 0.02, 5.00);
        }

        logger.info("Successfully parsed PDF into {}: {}", bill.getUtilityType(), bill);
        return bill;
    }

    private String extractRegex(Pattern pattern, String text, String defaultValue) {
        Matcher matcher = pattern.matcher(text);
        if (matcher.find()) {
            return matcher.group(1).trim();
        }
        return defaultValue;
    }

    private double extractDoubleRegex(Pattern pattern, String text, double defaultValue) {
        Matcher matcher = pattern.matcher(text);
        if (matcher.find()) {
            try {
                return Double.parseDouble(matcher.group(1).trim());
            } catch (NumberFormatException ignored) {}
        }
        return defaultValue;
    }

    private int extractIntRegex(Pattern pattern, String text, int defaultValue) {
        Matcher matcher = pattern.matcher(text);
        if (matcher.find()) {
            try {
                return Integer.parseInt(matcher.group(1).trim());
            } catch (NumberFormatException ignored) {}
        }
        return defaultValue;
    }
}
