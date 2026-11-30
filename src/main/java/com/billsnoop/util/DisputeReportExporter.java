package com.billsnoop.util;

import com.billsnoop.model.AuditedBill;
import com.billsnoop.model.ChargeBreakdown;
import com.billsnoop.model.User;
import com.billsnoop.model.UtilityBill;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * Generates a printable billing dispute letter as a PDF using Apache PDFBox.
 * The letter is laid out like a formal notice: sender and receiver, a subject line,
 * a table of bill details, the slab-by-slab recalculation and a signature block.
 */
public class DisputeReportExporter {
    private static final PDType1Font REGULAR = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
    private static final PDType1Font BOLD = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd MMMM yyyy", Locale.ENGLISH);

    // Page geometry in points (A4 is 595 x 842). y is measured from the bottom of the page.
    private static final float LEFT = 50;
    private static final float RIGHT = 545;
    private static final float WIDTH = RIGHT - LEFT;
    private static final float ROW_HEIGHT = 18;
    private static final int WRAP_COLUMNS = 104;

    private DisputeReportExporter() {
    }

    public static byte[] exportDisputePdf(User customer, AuditedBill audited, ChargeBreakdown breakdown) throws IOException {
        UtilityBill bill = audited.bill();
        double overcharge = audited.discrepancy().getOverchargeAmount();

        try (PDDocument doc = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            PDPage page = new PDPage(PDRectangle.A4);
            doc.addPage(page);

            try (PDPageContentStream content = new PDPageContentStream(doc, page)) {
                float y = 790;

                // ---- Title band
                fillRect(content, LEFT, y - 12, WIDTH, 34, 0.07f, 0.25f, 0.42f);
                content.setNonStrokingColor(1f, 1f, 1f);
                text(content, BOLD, 15, LEFT + 12, y, "NOTICE OF BILLING DISCREPANCY");
                textRight(content, REGULAR, 9, RIGHT - 12, y + 1, "Date: " + LocalDate.now().format(DATE));
                content.setNonStrokingColor(0f, 0f, 0f);
                y -= 42;

                // ---- From and To blocks, side by side
                text(content, BOLD, 9, LEFT, y, "FROM");
                text(content, BOLD, 9, LEFT + 260, y, "TO");
                y -= 14;
                text(content, BOLD, 10.5f, LEFT, y, customer.name());
                text(content, BOLD, 10.5f, LEFT + 260, y, "The Billing Grievance Department");
                y -= 14;
                String address = customer.address() == null || customer.address().isBlank()
                        ? "Address on record" : customer.address();
                text(content, REGULAR, 10, LEFT, y, address);
                text(content, REGULAR, 10, LEFT + 260, y, audited.provider().name());
                y -= 14;
                text(content, REGULAR, 10, LEFT, y, "Account number: " + bill.getAccountNumber());
                y -= 20;
                line(content, LEFT, y, RIGHT, y);
                y -= 20;

                // ---- Subject and opening paragraph
                text(content, BOLD, 11, LEFT, y, String.format(Locale.ENGLISH,
                        "Subject: Overcharge of Rs. %,.2f in the bill for %s", overcharge, bill.getBillingMonth()));
                y -= 20;
                text(content, REGULAR, 10, LEFT, y, "Dear Sir / Madam,");
                y -= 16;
                y = paragraph(content, REGULAR, 10, y, "I have checked the above bill against the applicable tariff slabs. "
                        + "The amount billed is higher than the amount due under the tariff. "
                        + "The details of the bill and the recalculation are given below.");
                y -= 10;

                // ---- Bill details table (label and value)
                text(content, BOLD, 10.5f, LEFT, y, "BILL DETAILS");
                y -= 8;
                y = detailRow(content, y, "Billing month", bill.getBillingMonth() + " (" + bill.getBillingDays() + " days)", false);
                y = detailRow(content, y, "Consumption billed",
                        String.format(Locale.ENGLISH, "%.1f %s", bill.getUnitsConsumed(), bill.getUnitLabel()), false);
                y = detailRow(content, y, "Amount invoiced by provider",
                        String.format(Locale.ENGLISH, "Rs. %,.2f", bill.getBilledAmount()), false);
                y = detailRow(content, y, "Amount due under the tariff",
                        String.format(Locale.ENGLISH, "Rs. %,.2f", audited.discrepancy().getExpectedAmount()), false);
                y = detailRow(content, y, "Overcharge", String.format(Locale.ENGLISH, "Rs. %,.2f", overcharge), true);
                y -= 22;

                // ---- Tariff recalculation table (charge, calculation, amount)
                text(content, BOLD, 10.5f, LEFT, y, "TARIFF RECALCULATION");
                y -= 8;
                y = chargeRow(content, y, "Charge", "Calculation", "Amount (Rs.)", true);
                for (ChargeBreakdown.ChargeLine charge : breakdown.lines()) {
                    y = chargeRow(content, y, charge.label(), charge.detail(),
                            String.format(Locale.ENGLISH, "%,.2f", charge.amount()), false);
                }
                y = chargeRow(content, y, "Total due under the tariff", "",
                        String.format(Locale.ENGLISH, "%,.2f", breakdown.total()), true);
                y -= 24;

                // ---- Request
                text(content, BOLD, 10.5f, LEFT, y, "REQUEST FOR ADJUSTMENT");
                y -= 15;
                y = paragraph(content, REGULAR, 10, y, String.format(Locale.ENGLISH,
                        "Please review this bill and apply a credit of Rs. %,.2f to my next billing statement, "
                                + "or explain in writing how the billed amount was calculated. "
                                + "I request a reply within 15 days of receiving this notice.", overcharge));
                y -= 6;
                y = paragraph(content, REGULAR, 8.5f, y, "Audit note: " + audited.discrepancy().getDiscrepancyReason());
                y -= 24;

                // ---- Signature block
                text(content, REGULAR, 10, LEFT, y, "Yours faithfully,");
                y -= 38;
                line(content, LEFT, y, LEFT + 170, y);
                y -= 13;
                text(content, BOLD, 10, LEFT, y, customer.name());

                // ---- Footer
                line(content, LEFT, 52, RIGHT, 52);
                text(content, REGULAR, 7.5f, LEFT, 40,
                        "Generated by BillSnoop. The recalculation uses the tariff rates configured in the application.");
            }

            doc.save(out);
            return out.toByteArray();
        }
    }

    /** One row of the bill details table. A highlighted row is shaded and printed in bold. */
    private static float detailRow(PDPageContentStream content, float y, String label, String value,
                                   boolean highlight) throws IOException {
        float top = y;
        float bottom = y - ROW_HEIGHT;
        if (highlight) {
            fillRect(content, LEFT, bottom, WIDTH, ROW_HEIGHT, 0.99f, 0.90f, 0.90f);
        }
        strokeRect(content, LEFT, bottom, WIDTH, ROW_HEIGHT);
        line(content, LEFT + 220, top, LEFT + 220, bottom);
        text(content, highlight ? BOLD : REGULAR, 10, LEFT + 8, bottom + 5.5f, label);
        text(content, highlight ? BOLD : REGULAR, 10, LEFT + 228, bottom + 5.5f, value);
        return bottom;
    }

    /** One row of the recalculation table. A strong row (header or total) is shaded and bold. */
    private static float chargeRow(PDPageContentStream content, float y, String charge, String calculation,
                                   String amount, boolean strong) throws IOException {
        float top = y;
        float bottom = y - ROW_HEIGHT;
        if (strong) {
            fillRect(content, LEFT, bottom, WIDTH, ROW_HEIGHT, 0.91f, 0.94f, 0.97f);
        }
        strokeRect(content, LEFT, bottom, WIDTH, ROW_HEIGHT);
        line(content, LEFT + 200, top, LEFT + 200, bottom);
        line(content, LEFT + 395, top, LEFT + 395, bottom);
        PDType1Font font = strong ? BOLD : REGULAR;
        text(content, font, 10, LEFT + 8, bottom + 5.5f, charge);
        text(content, font, 10, LEFT + 208, bottom + 5.5f, calculation);
        textRight(content, font, 10, RIGHT - 8, bottom + 5.5f, amount);
        return bottom;
    }

    /** Writes wrapped text starting at y and returns the y position below the last line. */
    private static float paragraph(PDPageContentStream content, PDType1Font font, float size, float y,
                                   String words) throws IOException {
        for (String wrapped : PdfText.wrap(words, WRAP_COLUMNS)) {
            text(content, font, size, LEFT, y, wrapped);
            y -= size + 4;
        }
        return y;
    }

    private static void text(PDPageContentStream content, PDType1Font font, float size, float x, float y,
                             String words) throws IOException {
        content.beginText();
        content.setFont(font, size);
        content.newLineAtOffset(x, y);
        content.showText(PdfText.sanitize(words));
        content.endText();
    }

    /** Writes text so that it ends at rightX (used for the amount column). */
    private static void textRight(PDPageContentStream content, PDType1Font font, float size, float rightX, float y,
                                  String words) throws IOException {
        String clean = PdfText.sanitize(words);
        float width = font.getStringWidth(clean) / 1000 * size;
        text(content, font, size, rightX - width, y, clean);
    }

    private static void line(PDPageContentStream content, float x1, float y1, float x2, float y2) throws IOException {
        content.setStrokingColor(0.55f, 0.60f, 0.66f);
        content.setLineWidth(0.7f);
        content.moveTo(x1, y1);
        content.lineTo(x2, y2);
        content.stroke();
    }

    private static void strokeRect(PDPageContentStream content, float x, float y, float width, float height) throws IOException {
        content.setStrokingColor(0.55f, 0.60f, 0.66f);
        content.setLineWidth(0.7f);
        content.addRect(x, y, width, height);
        content.stroke();
    }

    private static void fillRect(PDPageContentStream content, float x, float y, float width, float height,
                                 float red, float green, float blue) throws IOException {
        content.setNonStrokingColor(red, green, blue);
        content.addRect(x, y, width, height);
        content.fill();
        content.setNonStrokingColor(0f, 0f, 0f);
    }
}
