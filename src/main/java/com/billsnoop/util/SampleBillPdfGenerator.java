package com.billsnoop.util;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;

/**
 * Generates sample utility bill PDFs to test Apache PDFBox ingestion.
 */
public class SampleBillPdfGenerator {
    private static final Logger logger = LoggerFactory.getLogger(SampleBillPdfGenerator.class);

    public static void generateSampleBills(File outputDir) throws IOException {
        if (!outputDir.exists()) {
            outputDir.mkdirs();
        }

        File overchargedBill = new File(outputDir, "Sample_Electricity_Bill_Overcharged.pdf");
        File normalBill = new File(outputDir, "Sample_Electricity_Bill_Normal.pdf");

        // 1. Generate Overcharged Bill (Billed $142.80 instead of expected $128.40)
        createPdf(
                overchargedBill,
                "METRO POWER & ELECTRIC CORP",
                "ACCOUNT NUMBER: MP-8839210-A",
                "BILLING MONTH: 2026-09",
                "BILLING PERIOD: 01-Sep-2026 to 30-Sep-2026",
                "BILLING DAYS: 30",
                "TOTAL CONSUMPTION: 412 kWh",
                "FUEL ADJUSTMENT SURCHARGE: $8.24",
                "FIXED METER RENT: $5.00",
                "TOTAL AMOUNT DUE: $142.80"
        );

        // 2. Generate Accurate/Normal Bill (Billed $114.00 for 380 kWh)
        createPdf(
                normalBill,
                "METRO POWER & ELECTRIC CORP",
                "ACCOUNT NUMBER: MP-1049283-B",
                "BILLING MONTH: 2026-08",
                "BILLING PERIOD: 01-Aug-2026 to 31-Aug-2026",
                "BILLING DAYS: 31",
                "TOTAL CONSUMPTION: 380 kWh",
                "FUEL ADJUSTMENT SURCHARGE: $7.60",
                "FIXED METER RENT: $5.00",
                "TOTAL AMOUNT DUE: $114.00"
        );

        logger.info("Sample test PDFs successfully created in: {}", outputDir.getAbsolutePath());
    }

    private static void createPdf(File file, String... lines) throws IOException {
        try (PDDocument doc = new PDDocument()) {
            PDPage page = new PDPage(PDRectangle.LETTER);
            doc.addPage(page);

            try (PDPageContentStream content = new PDPageContentStream(doc, page)) {
                content.beginText();
                content.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD), 14);
                content.newLineAtOffset(50, 720);
                content.showText(lines[0]);
                content.newLineAtOffset(0, -25);

                content.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 11);
                for (int i = 1; i < lines.length; i++) {
                    content.showText(lines[i]);
                    content.newLineAtOffset(0, -20);
                }
                content.endText();
            }

            doc.save(file);
        }
    }
}
