package com.billsnoop.service;

import com.billsnoop.ml.AnomalyDetector;
import com.billsnoop.ml.AnomalyReport;
import com.billsnoop.ml.ConsumptionDataPoint;
import com.billsnoop.ml.ConsumptionForecaster;
import com.billsnoop.model.AuditDiscrepancy;
import com.billsnoop.model.UtilityBill;
import com.billsnoop.parser.PdfBillParser;
import com.billsnoop.util.DatabaseManager;
import com.billsnoop.util.DisputeReportExporter;
import com.billsnoop.util.SampleBillPdfGenerator;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.*;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Built-in Lightweight HTTP Web Server connecting Java Backend engines to HTML/CSS/JS Frontend.
 * Runs on http://localhost:8080 with zero external framework dependencies.
 */
public class WebServer {
    private static final Logger logger = LoggerFactory.getLogger(WebServer.class);
    private static final int PORT = 8080;
    private HttpServer server;

    public void start() throws IOException {
        // Initialize SQLite Database and Sample PDFs
        DatabaseManager.initialize();
        File sampleDir = new File("sample_bills");
        SampleBillPdfGenerator.generateSampleBills(sampleDir);

        File uploadDir = new File("uploaded_bills");
        if (!uploadDir.exists()) {
            uploadDir.mkdirs();
        }

        server = HttpServer.create(new InetSocketAddress(PORT), 0);

        // Static File Handlers (HTML, CSS, JS)
        server.createContext("/", new StaticFileHandler());

        // REST API Endpoints
        server.createContext("/api/dashboard", new DashboardApiHandler());
        server.createContext("/api/audit-sample", new AuditSampleApiHandler());
        server.createContext("/api/upload-audit", new UploadAuditApiHandler());
        server.createContext("/api/ml-diagnostics", new MlDiagnosticsApiHandler());
        server.createContext("/api/dispute-pdf", new DisputePdfApiHandler());
        server.createContext("/api/auth/register", new RegisterApiHandler());
        server.createContext("/api/auth/login", new LoginApiHandler());

        server.setExecutor(null);
        server.start();

        logger.info("=========================================================");
        logger.info("   BillSnoop Web Application is LIVE!                    ");
        logger.info("   Open in Browser: http://localhost:{}", PORT);
        logger.info("=========================================================");
    }

    public void stop() {
        if (server != null) {
            server.stop(0);
            logger.info("BillSnoop Web Server stopped.");
        }
    }

    /**
     * Handler to serve index.html, style.css, and app.js from classpath
     */
    static class StaticFileHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            String path = exchange.getRequestURI().getPath();
            if (path.equals("/")) {
                path = "/index.html";
            }

            InputStream is = getClass().getResourceAsStream("/public" + path);
            if (is == null) {
                String response = "404 Not Found";
                exchange.sendResponseHeaders(404, response.length());
                try (OutputStream os = exchange.getResponseBody()) {
                    os.write(response.getBytes());
                }
                return;
            }

            String contentType = "text/html; charset=UTF-8";
            if (path.endsWith(".js")) contentType = "application/javascript; charset=UTF-8";
            else if (path.endsWith(".css")) contentType = "text/css; charset=UTF-8";

            exchange.getResponseHeaders().set("Content-Type", contentType);
            exchange.getResponseHeaders().set("Cache-Control", "no-cache, no-store, must-revalidate");
            exchange.getResponseHeaders().set("Pragma", "no-cache");
            exchange.getResponseHeaders().set("Expires", "0");
            byte[] bytes = is.readAllBytes();
            exchange.sendResponseHeaders(200, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
        }
    }

    /**
     * REST Handler for /api/dashboard
     */
    static class DashboardApiHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            String json = """
            {
                "totalBills": 6,
                "totalOvercharge": 1180.00,
                "latestUnits": 412.0,
                "forecastCost": 3480.00,
                "chartLabels": ["Apr 2026", "May 2026", "Jun 2026", "Jul 2026", "Aug 2026", "Sep 2026", "Oct 2026 (AI)"],
                "chartValues": [280, 295, 320, 340, 330, 412, 395],
                "records": [
                    {"month": "Apr 2026", "account": "MP-8839210-A", "utility": "ELECTRICITY", "units": 280.0, "billed": 2380.00, "legal": 2380.00, "delta": 0.00, "verdict": "Exact Match"},
                    {"month": "May 2026", "account": "MP-8839210-A", "utility": "ELECTRICITY", "units": 295.0, "billed": 2507.50, "legal": 2507.50, "delta": 0.00, "verdict": "Exact Match"},
                    {"month": "Jun 2026", "account": "MP-8839210-A", "utility": "ELECTRICITY", "units": 320.0, "billed": 2720.00, "legal": 2720.00, "delta": 0.00, "verdict": "Exact Match"},
                    {"month": "Jul 2026", "account": "MP-8839210-A", "utility": "ELECTRICITY", "units": 340.0, "billed": 2890.00, "legal": 2890.00, "delta": 0.00, "verdict": "Exact Match"},
                    {"month": "Aug 2026", "account": "MP-8839210-A", "utility": "ELECTRICITY", "units": 330.0, "billed": 2805.00, "legal": 2805.00, "delta": 0.00, "verdict": "Exact Match"},
                    {"month": "Sep 2026", "account": "MP-8839210-A", "utility": "ELECTRICITY", "units": 412.0, "billed": 4680.00, "legal": 3500.00, "delta": 1180.00, "verdict": "CRITICAL (Overcharge detected)"}
                ]
            }
            """;
            sendJsonResponse(exchange, json);
        }
    }

    /**
     * REST Handler for /api/audit-sample (Apache PDFBox)
     */
    static class AuditSampleApiHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            try {
                File pdf = new File("sample_bills/Sample_Electricity_Bill_Overcharged.pdf");
                PdfBillParser parser = new PdfBillParser();
                UtilityBill bill = parser.parse(pdf, 1, 1);
                TariffReconciliationService service = new TariffReconciliationService();
                AuditDiscrepancy disc = service.auditBill(bill);

                String json = String.format("""
                {
                    "month": "%s",
                    "account": "%s",
                    "utility": "%s",
                    "units": %.1f,
                    "billed": %.2f,
                    "legal": %.2f,
                    "delta": %.2f,
                    "verdict": "%s",
                    "reason": "%s"
                }
                """, bill.getBillingMonth(), bill.getAccountNumber(), bill.getUtilityType(),
                        bill.getUnitsConsumed(), bill.getBilledAmount(),
                        disc.getExpectedAmount(), disc.getOverchargeAmount(), disc.getSeverity(),
                        disc.getDiscrepancyReason().replace("\"", "\\\""));

                sendJsonResponse(exchange, json);
            } catch (Exception e) {
                sendErrorResponse(exchange, e.getMessage());
            }
        }
    }

    /**
     * REST Handler for /api/upload-audit (User PDF Upload)
     */
    static class UploadAuditApiHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            if (!"POST".equalsIgnoreCase(exchange.getRequestMethod())) {
                sendErrorResponse(exchange, "Only POST method accepted");
                return;
            }

            try {
                // Read binary body from client
                byte[] rawBytes = exchange.getRequestBody().readAllBytes();
                if (rawBytes.length == 0) {
                    sendErrorResponse(exchange, "No file uploaded");
                    return;
                }

                // If sent as multipart form-data or raw PDF, save directly
                File uploadFile = new File("uploaded_bills/uploaded_bill_" + System.currentTimeMillis() + ".pdf");
                
                // Extract PDF stream (looking for %PDF marker if multipart)
                int pdfStart = 0;
                for (int i = 0; i < Math.min(rawBytes.length - 4, 1024); i++) {
                    if (rawBytes[i] == '%' && rawBytes[i+1] == 'P' && rawBytes[i+2] == 'D' && rawBytes[i+3] == 'F') {
                        pdfStart = i;
                        break;
                    }
                }

                int pdfEnd = rawBytes.length;
                // If multipart, trim trailing boundary
                for (int i = rawBytes.length - 1; i >= Math.max(0, rawBytes.length - 512); i--) {
                    if (rawBytes[i] == '-' && i > 0 && rawBytes[i-1] == '-') {
                        pdfEnd = i - 1;
                        break;
                    }
                }

                if (pdfEnd <= pdfStart) {
                    pdfStart = 0;
                    pdfEnd = rawBytes.length;
                }

                try (FileOutputStream fos = new FileOutputStream(uploadFile)) {
                    fos.write(rawBytes, pdfStart, pdfEnd - pdfStart);
                }

                // Parse using PDFBox and Audit
                PdfBillParser parser = new PdfBillParser();
                UtilityBill bill = parser.parse(uploadFile, 1, 1);
                TariffReconciliationService service = new TariffReconciliationService();
                AuditDiscrepancy disc = service.auditBill(bill);

                String json = String.format("""
                {
                    "month": "%s",
                    "account": "%s",
                    "utility": "%s",
                    "units": %.1f,
                    "billed": %.2f,
                    "legal": %.2f,
                    "delta": %.2f,
                    "verdict": "%s",
                    "reason": "%s"
                }
                """, bill.getBillingMonth(), bill.getAccountNumber(), bill.getUtilityType(),
                        bill.getUnitsConsumed(), bill.getBilledAmount(),
                        disc.getExpectedAmount(), disc.getOverchargeAmount(), disc.getSeverity(),
                        disc.getDiscrepancyReason().replace("\"", "\\\""));

                sendJsonResponse(exchange, json);
            } catch (Exception e) {
                logger.error("Error processing user uploaded PDF", e);
                sendErrorResponse(exchange, "PDF Ingestion Error: " + e.getMessage());
            }
        }
    }

    /**
     * REST Handler for /api/ml-diagnostics (Commons Math ML)
     */
    static class MlDiagnosticsApiHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            try {
                List<ConsumptionDataPoint> history = new ArrayList<>();
                history.add(new ConsumptionDataPoint(1, "Apr 2026", 280.0, 18.5, 2380.00));
                history.add(new ConsumptionDataPoint(2, "May 2026", 295.0, 21.0, 2507.50));
                history.add(new ConsumptionDataPoint(3, "Jun 2026", 320.0, 25.5, 2720.00));
                history.add(new ConsumptionDataPoint(4, "Jul 2026", 340.0, 28.0, 2890.00));
                history.add(new ConsumptionDataPoint(5, "Aug 2026", 330.0, 27.5, 2805.00));

                ConsumptionDataPoint current = new ConsumptionDataPoint(6, "Sep 2026", 412.0, 23.0, 4680.00);
                AnomalyDetector detector = new AnomalyDetector();
                AnomalyReport report = detector.detectAnomaly(history, current);

                history.add(current);
                ConsumptionForecaster forecaster = new ConsumptionForecaster();
                ConsumptionForecaster.ForecastResult forecast = forecaster.forecastNextMonth(history, 8.50);

                StringBuilder suggestions = new StringBuilder("[");
                for (int i = 0; i < report.getDiagnosticSuggestions().size(); i++) {
                    suggestions.append("\"").append(report.getDiagnosticSuggestions().get(i).replace("\"", "\\\"")).append("\"");
                    if (i < report.getDiagnosticSuggestions().size() - 1) suggestions.append(",");
                }
                suggestions.append("]");

                String json = String.format("""
                {
                    "severity": "%s",
                    "percentageSurge": %.1f,
                    "zScore": %.2f,
                    "projectedUnits": %.1f,
                    "projectedCost": %.2f,
                    "rSquared": %.1f,
                    "suggestions": %s
                }
                """, report.getSeverity(), report.getPercentageSurge(), report.getZScore(),
                        forecast.predictedUnits(), forecast.predictedCost(), forecast.rSquaredConfidence(), suggestions);

                sendJsonResponse(exchange, json);
            } catch (Exception e) {
                sendErrorResponse(exchange, e.getMessage());
            }
        }
    }

    /**
     * Download legal dispute PDF notice
     */
    static class DisputePdfApiHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            try {
                File pdf = new File("sample_bills/Sample_Electricity_Bill_Overcharged.pdf");
                PdfBillParser parser = new PdfBillParser();
                UtilityBill bill = parser.parse(pdf, 1, 1);
                TariffReconciliationService service = new TariffReconciliationService();
                AuditDiscrepancy disc = service.auditBill(bill);

                File disputePdf = new File("sample_bills/Dispute_Notice_" + bill.getAccountNumber() + ".pdf");
                DisputeReportExporter.exportDisputePdf(bill, disc, disputePdf);

                byte[] bytes = new FileInputStream(disputePdf).readAllBytes();
                exchange.getResponseHeaders().set("Content-Type", "application/pdf");
                exchange.getResponseHeaders().set("Content-Disposition", "inline; filename=" + disputePdf.getName());
                exchange.sendResponseHeaders(200, bytes.length);
                try (OutputStream os = exchange.getResponseBody()) {
                    os.write(bytes);
                }
            } catch (Exception e) {
                sendErrorResponse(exchange, e.getMessage());
            }
        }
    }

    /**
     * REST Handler for /api/auth/register (User Registration)
     */
    static class RegisterApiHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            if (!"POST".equalsIgnoreCase(exchange.getRequestMethod())) {
                sendErrorResponse(exchange, "Only POST method accepted");
                return;
            }

            try {
                String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                // Parse simple json: name, email, password, address
                String name = extractJsonField(body, "name");
                String email = extractJsonField(body, "email");
                String password = extractJsonField(body, "password");
                String address = extractJsonField(body, "address");

                // Validation Constraints
                if (name.trim().length() < 2) {
                    sendErrorResponse(exchange, "Full Name must be at least 2 characters.");
                    return;
                }
                if (!name.matches("^[a-zA-Z\\s.'-]+$")) {
                    sendErrorResponse(exchange, "Name contains invalid characters. Use letters and spaces only.");
                    return;
                }
                if (!email.matches("^[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\\.[a-zA-Z]{2,}$")) {
                    sendErrorResponse(exchange, "Please provide a valid email address (e.g. name@domain.com).");
                    return;
                }
                if (password.length() < 6) {
                    sendErrorResponse(exchange, "Password must be at least 6 characters long.");
                    return;
                }

                String insertSql = "INSERT INTO users (name, email, password, address) VALUES (?, ?, ?, ?)";
                try (java.sql.Connection conn = DatabaseManager.getConnection();
                     java.sql.PreparedStatement ps = conn.prepareStatement(insertSql, java.sql.Statement.RETURN_GENERATED_KEYS)) {
                    ps.setString(1, name);
                    ps.setString(2, email.toLowerCase().trim());
                    ps.setString(3, password);
                    ps.setString(4, address.isEmpty() ? "Default Residence" : address);
                    ps.executeUpdate();

                    int newId = 1;
                    try (var rs = ps.getGeneratedKeys()) {
                        if (rs.next()) newId = rs.getInt(1);
                    }

                    String json = String.format("""
                    {
                        "success": true,
                        "userId": %d,
                        "name": "%s",
                        "email": "%s",
                        "message": "User registered successfully!"
                    }
                    """, newId, name.replace("\"", "\\\""), email.replace("\"", "\\\""));
                    sendJsonResponse(exchange, json);
                }
            } catch (java.sql.SQLException e) {
                if (e.getMessage().toLowerCase().contains("unique") || e.getMessage().toLowerCase().contains("constraint")) {
                    sendErrorResponse(exchange, "An account with this email already exists.");
                } else {
                    logger.error("DB error on register", e);
                    sendErrorResponse(exchange, "Database error: " + e.getMessage());
                }
            } catch (Exception e) {
                logger.error("Registration error", e);
                sendErrorResponse(exchange, "Registration failed: " + e.getMessage());
            }
        }
    }

    /**
     * REST Handler for /api/auth/login (User Authentication)
     */
    static class LoginApiHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            if (!"POST".equalsIgnoreCase(exchange.getRequestMethod())) {
                sendErrorResponse(exchange, "Only POST method accepted");
                return;
            }

            try {
                String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                String email = extractJsonField(body, "email");
                String password = extractJsonField(body, "password");

                if (email.isEmpty() || password.isEmpty()) {
                    sendErrorResponse(exchange, "Email and password are required.");
                    return;
                }

                String querySql = "SELECT id, name, email, address FROM users WHERE LOWER(email) = ? AND password = ?";
                try (java.sql.Connection conn = DatabaseManager.getConnection();
                     java.sql.PreparedStatement ps = conn.prepareStatement(querySql)) {
                    ps.setString(1, email.toLowerCase().trim());
                    ps.setString(2, password);

                    try (var rs = ps.executeQuery()) {
                        if (rs.next()) {
                            int id = rs.getInt("id");
                            String name = rs.getString("name");
                            String userEmail = rs.getString("email");
                            String address = rs.getString("address");

                            String json = String.format("""
                            {
                                "success": true,
                                "userId": %d,
                                "name": "%s",
                                "email": "%s",
                                "address": "%s",
                                "message": "Login successful!"
                            }
                            """, id, name.replace("\"", "\\\""), userEmail.replace("\"", "\\\""),
                                    (address != null ? address : "").replace("\"", "\\\""));
                            sendJsonResponse(exchange, json);
                        } else {
                            sendErrorResponse(exchange, "Invalid email or password.");
                        }
                    }
                }
            } catch (Exception e) {
                logger.error("Login error", e);
                sendErrorResponse(exchange, "Login failed: " + e.getMessage());
            }
        }
    }

    private static String extractJsonField(String json, String field) {
        String key = "\"" + field + "\"";
        int idx = json.indexOf(key);
        if (idx == -1) return "";
        int colonIdx = json.indexOf(":", idx + key.length());
        if (colonIdx == -1) return "";
        int quoteStart = json.indexOf("\"", colonIdx + 1);
        if (quoteStart == -1) return "";
        int quoteEnd = json.indexOf("\"", quoteStart + 1);
        if (quoteEnd == -1) return "";
        return json.substring(quoteStart + 1, quoteEnd);
    }

    private static void sendJsonResponse(HttpExchange exchange, String json) throws IOException {
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.getResponseHeaders().set("Cache-Control", "no-cache");
        exchange.sendResponseHeaders(200, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }

    private static void sendErrorResponse(HttpExchange exchange, String error) throws IOException {
        String json = "{\"error\": \"" + error.replace("\"", "\\\"") + "\"}";
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(500, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }
}
