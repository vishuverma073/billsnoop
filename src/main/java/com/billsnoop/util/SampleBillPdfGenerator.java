package com.billsnoop.util;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;

import java.io.File;
import java.io.IOException;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * Writes sample utility bill PDFs. They feed the demo account and give users
 * something to upload when they have no real statement at hand.
 */
public class SampleBillPdfGenerator {
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd-MMM-yyyy", Locale.ENGLISH);

    private SampleBillPdfGenerator() {
    }

    /**
     * @param providerTitle heading printed on the bill, e.g. "METRO POWER &amp; ELECTRIC CORP"
     * @param unitLabel     kWh for electricity, kL for water
     */
    public static File createBillPdf(File file, String providerTitle, String statementType, String accountNumber,
                                     YearMonth month, int billingDays, double units, String unitLabel,
                                     double amountDue) throws IOException {
        if (file.getParentFile() != null) {
            file.getParentFile().mkdirs();
        }
        String[] lines = {
                statementType,
                "ACCOUNT NUMBER: " + accountNumber,
                "BILLING MONTH: " + month,
                "BILLING PERIOD: " + month.atDay(1).format(DAY) + " to " + month.atEndOfMonth().format(DAY),
                "BILLING DAYS: " + billingDays,
                String.format(Locale.ENGLISH, "TOTAL CONSUMPTION: %.0f %s", units, unitLabel),
                String.format(Locale.ENGLISH, "TOTAL AMOUNT DUE: Rs. %.2f", amountDue)
        };

        try (PDDocument doc = new PDDocument()) {
            PDPage page = new PDPage(PDRectangle.A4);
            doc.addPage(page);
            try (PDPageContentStream content = new PDPageContentStream(doc, page)) {
                content.beginText();
                content.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD), 14);
                content.newLineAtOffset(50, 770);
                content.showText(PdfText.sanitize(providerTitle));
                content.newLineAtOffset(0, -25);
                content.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 11);
                for (String line : lines) {
                    content.showText(PdfText.sanitize(line));
                    content.newLineAtOffset(0, -20);
                }
                content.endText();
            }
            doc.save(file);
        }
        return file;
    }
}
