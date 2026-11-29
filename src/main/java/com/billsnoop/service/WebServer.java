package com.billsnoop.service;

import com.billsnoop.ml.AnomalyReport;
import com.billsnoop.ml.ConsumptionDataPoint;
import com.billsnoop.ml.ConsumptionForecaster.ForecastResult;
import com.billsnoop.model.AuditedBill;
import com.billsnoop.model.BillParsingException;
import com.billsnoop.model.ChargeBreakdown;
import com.billsnoop.model.User;
import com.billsnoop.model.UtilityBill;
import com.billsnoop.service.BillAuditService.Insights;
import com.billsnoop.util.DatabaseManager;
import com.billsnoop.util.DisputeReportExporter;
import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonSyntaxException;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Executors;

/**
 * Embedded HTTP server (JDK com.sun.net.httpserver) serving the static frontend and the JSON API.
 *
 * Signed-in users work on their own bills. Signed-out visitors get a read-only view of the
 * demo account and can audit a PDF without it being stored.
 */
public class WebServer {
    private static final Logger logger = LoggerFactory.getLogger(WebServer.class);
    private static final int MAX_UPLOAD_BYTES = 10 * 1024 * 1024;
    private static final int MAX_JSON_BYTES = 64 * 1024;
    private static final DateTimeFormatter MONTH_LABEL = DateTimeFormatter.ofPattern("MMM yyyy", Locale.ENGLISH);

    private final int port;
    private final File sampleDir;
    private final Gson gson = new Gson();
    private final AuthService auth = new AuthService();
    private final BillAuditService audits = new BillAuditService();

    private HttpServer server;
    private User demoUser;
    private File sampleBill;

    public WebServer(int port, File sampleDir) {
        this.port = port;
        this.sampleDir = sampleDir;
    }

    /** A handler that may fail; failures are turned into JSON error responses by {@link #route}. */
    private interface Handler {
        void handle(HttpExchange exchange) throws Exception;
    }

    /** An error with an HTTP status and a message that is safe to show to the client. */
    private static class ApiException extends Exception {
        final int status;

        ApiException(int status, String message) {
            super(message);
            this.status = status;
        }
    }

    public void start() throws Exception {
        DatabaseManager.initialize();
        YearMonth latestSampleMonth = YearMonth.now().minusMonths(1);
        demoUser = DemoDataSeeder.seed(sampleDir, latestSampleMonth, audits);
        sampleBill = DemoDataSeeder.overchargedSample(sampleDir, latestSampleMonth);

        server = HttpServer.create(new InetSocketAddress(port), 0);
        server.createContext("/", this::serveStatic);
        route("/api/dashboard", "GET", this::dashboard);
        route("/api/ml-diagnostics", "GET", this::mlDiagnostics);
        route("/api/upload-audit", "POST", this::uploadAudit);
        route("/api/audit-sample", "POST", this::auditSample);
        route("/api/dispute-pdf", "GET", this::disputePdf);
        route("/api/bills", "DELETE", this::deleteBill);
        route("/api/auth/register", "POST", this::register);
        route("/api/auth/login", "POST", this::login);
        route("/api/auth/logout", "POST", this::logout);
        route("/api/auth/me", "GET", this::me);
        server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        server.start();
        logger.info("BillSnoop is running at http://localhost:{}", getPort());
    }

    public void stop() {
        if (server != null) {
            server.stop(0);
            server = null;
        }
    }

    /** The port actually bound (useful when the server was started on port 0). */
    public int getPort() {
        return server != null ? server.getAddress().getPort() : port;
    }

    private void route(String path, String method, Handler handler) {
        server.createContext(path, exchange -> {
            try {
                if (!path.equals(exchange.getRequestURI().getPath())) {
                    throw new ApiException(404, "Not found");
                }
                if (!method.equalsIgnoreCase(exchange.getRequestMethod())) {
                    throw new ApiException(405, "Only " + method + " is accepted on " + path);
                }
                handler.handle(exchange);
            } catch (ApiException e) {
                sendError(exchange, e.status, e.getMessage());
            } catch (BillParsingException e) {
                sendError(exchange, 422, e.getUserMessage() + ".");
            } catch (Exception e) {
                logger.error("Unhandled error on {} {}", exchange.getRequestMethod(), path, e);
                sendError(exchange, 500, "Internal server error.");
            } finally {
                exchange.close();
            }
        });
    }

    // ------------------------------------------------------------------ static files

    private void serveStatic(HttpExchange exchange) throws IOException {
        try (exchange) {
            String path = exchange.getRequestURI().getPath();
            if (path.equals("/")) {
                path = "/index.html";
            }
            InputStream is = path.contains("..") ? null : WebServer.class.getResourceAsStream("/public" + path);
            if (is == null || !"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
                sendBytes(exchange, 404, "text/plain; charset=UTF-8", "404 Not Found".getBytes(StandardCharsets.UTF_8));
                return;
            }
            String contentType = "text/html; charset=UTF-8";
            if (path.endsWith(".js")) contentType = "application/javascript; charset=UTF-8";
            else if (path.endsWith(".css")) contentType = "text/css; charset=UTF-8";
            else if (path.endsWith(".svg")) contentType = "image/svg+xml";

            exchange.getResponseHeaders().set("Cache-Control", "no-cache");
            try (is) {
                sendBytes(exchange, 200, contentType, is.readAllBytes());
            }
        }
    }

    // ------------------------------------------------------------------ bills

    private void dashboard(HttpExchange exchange) throws Exception {
        Optional<User> signedIn = currentUser(exchange);
        User user = signedIn.orElse(demoUser);
        List<AuditedBill> ledger = audits.ledger(user.id());
        Insights insights = audits.insights(user.id());

        Map<String, Object> json = new LinkedHashMap<>();
        json.put("guest", signedIn.isEmpty());
        json.put("userName", user.name());
        json.put("totalBills", ledger.size());
        json.put("totalOvercharge", round2(ledger.stream().mapToDouble(a -> a.discrepancy().getOverchargeAmount()).sum()));
        json.put("overchargedBills", ledger.stream().filter(a -> a.discrepancy().hasOvercharge()).count());

        if (!ledger.isEmpty()) {
            UtilityBill latest = ledger.get(ledger.size() - 1).bill();
            json.put("latestUnits", latest.getUnitsConsumed());
            json.put("latestUnit", latest.getUnitLabel());
            json.put("latestMonth", monthLabel(latest.getBillingMonth()));
        }
        if (insights.anomaly() != null) {
            json.put("surgePercent", insights.anomaly().getPercentageSurge());
            json.put("anomalous", insights.anomaly().isAnomalous());
        }
        if (insights.forecast() != null) {
            json.put("forecast", forecastJson(insights));
        }
        json.put("chart", chartJson(insights));

        List<Map<String, Object>> records = new ArrayList<>();
        for (AuditedBill audited : ledger) {
            records.add(recordJson(audited));
        }
        json.put("records", records);
        sendJson(exchange, 200, json);
    }

    private void mlDiagnostics(HttpExchange exchange) throws Exception {
        User user = currentUser(exchange).orElse(demoUser);
        Insights insights = audits.insights(user.id());
        AnomalyReport anomaly = insights.anomaly();

        Map<String, Object> json = new LinkedHashMap<>();
        json.put("billCount", insights.series().size());
        json.put("unit", insights.unitLabel());
        if (anomaly == null) {
            json.put("ready", false);
            json.put("message", "Anomaly detection needs at least 4 bills of the same utility (3 for the baseline plus the latest). "
                    + "You have " + insights.series().size() + ".");
        } else {
            json.put("ready", true);
            json.put("severity", anomaly.getSeverity());
            json.put("anomalous", anomaly.isAnomalous());
            json.put("percentageSurge", anomaly.getPercentageSurge());
            json.put("zScore", anomaly.getZScore());
            json.put("meanUnits", anomaly.getMeanHistoricalUnits());
            json.put("currentUnits", anomaly.getCurrentUnits());
            json.put("suggestions", anomaly.getDiagnosticSuggestions());
        }
        if (insights.forecast() != null) {
            json.put("forecast", forecastJson(insights));
        }
        sendJson(exchange, 200, json);
    }

    private void uploadAudit(HttpExchange exchange) throws Exception {
        byte[] body = readBody(exchange, MAX_UPLOAD_BYTES, "The PDF is larger than 10 MB.");
        // Accept a raw PDF body or a multipart form: either way the document is the bytes
        // from the %PDF header to the last %%EOF marker.
        int start = indexOf(body, "%PDF".getBytes(StandardCharsets.US_ASCII), 0, false);
        int end = indexOf(body, "%%EOF".getBytes(StandardCharsets.US_ASCII), 0, true);
        if (start < 0 || end < start) {
            throw new ApiException(400, "The uploaded file is not a PDF.");
        }

        Path temp = Files.createTempFile("billsnoop-upload-", ".pdf");
        try {
            try (OutputStream out = Files.newOutputStream(temp)) {
                out.write(body, start, end + 5 - start);
            }
            respondWithAudit(exchange, temp.toFile());
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    private void auditSample(HttpExchange exchange) throws Exception {
        respondWithAudit(exchange, sampleBill);
    }

    /** Audits a PDF, saving it when the caller is signed in, and returns the result with its breakdown. */
    private void respondWithAudit(HttpExchange exchange, File pdf) throws Exception {
        Optional<User> user = currentUser(exchange);
        AuditedBill audited = audits.auditPdf(pdf, user.map(User::id).orElse(null));

        Map<String, Object> json = recordJson(audited);
        json.put("saved", user.isPresent());
        List<Map<String, Object>> lines = new ArrayList<>();
        for (ChargeBreakdown.ChargeLine line : audits.breakdown(audited.bill()).lines()) {
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("label", line.label());
            entry.put("detail", line.detail());
            entry.put("amount", line.amount());
            lines.add(entry);
        }
        json.put("breakdown", lines);
        sendJson(exchange, 200, json);
    }

    private void disputePdf(HttpExchange exchange) throws Exception {
        Optional<User> signedIn = currentUser(exchange);
        User user = signedIn.orElse(demoUser);
        int billId = intParam(exchange, "billId");
        AuditedBill audited = audits.find(user.id(), billId)
                .orElseThrow(() -> new ApiException(404, "Bill not found."));
        if (!audited.discrepancy().hasOvercharge()) {
            throw new ApiException(400, "This bill has no overcharge to dispute.");
        }

        byte[] pdf = DisputeReportExporter.exportDisputePdf(user, audited, audits.breakdown(audited.bill()));
        if (signedIn.isPresent()) {
            audits.markDisputed(audited.bill());
        }
        String fileName = "Dispute_Notice_" + audited.bill().getAccountNumber().replaceAll("[^A-Za-z0-9\\-]", "_")
                + "_" + audited.bill().getBillingMonth() + ".pdf";
        exchange.getResponseHeaders().set("Content-Disposition", "inline; filename=\"" + fileName + "\"");
        sendBytes(exchange, 200, "application/pdf", pdf);
    }

    private void deleteBill(HttpExchange exchange) throws Exception {
        User user = requireUser(exchange);
        if (!audits.delete(user.id(), intParam(exchange, "id"))) {
            throw new ApiException(404, "Bill not found.");
        }
        sendJson(exchange, 200, Map.of("success", true));
    }

    // ------------------------------------------------------------------ auth

    private void register(HttpExchange exchange) throws Exception {
        JsonObject body = readJson(exchange);
        User user;
        try {
            user = auth.register(field(body, "name"), field(body, "email"), field(body, "password"), field(body, "address"));
        } catch (IllegalArgumentException e) {
            throw new ApiException(400, e.getMessage());
        }
        sendJson(exchange, 200, sessionJson(user, "Account created."));
    }

    private void login(HttpExchange exchange) throws Exception {
        JsonObject body = readJson(exchange);
        User user = auth.login(field(body, "email"), field(body, "password"))
                .orElseThrow(() -> new ApiException(401, "Invalid email or password."));
        sendJson(exchange, 200, sessionJson(user, "Login successful."));
    }

    private void logout(HttpExchange exchange) throws Exception {
        auth.endSession(bearerToken(exchange));
        sendJson(exchange, 200, Map.of("success", true));
    }

    private void me(HttpExchange exchange) throws Exception {
        User user = requireUser(exchange);
        sendJson(exchange, 200, Map.of("userId", user.id(), "name", user.name(), "email", user.email()));
    }

    private Map<String, Object> sessionJson(User user, String message) throws Exception {
        Map<String, Object> json = new LinkedHashMap<>();
        json.put("success", true);
        json.put("token", auth.createSession(user.id()));
        json.put("userId", user.id());
        json.put("name", user.name());
        json.put("email", user.email());
        json.put("message", message);
        return json;
    }

    private Optional<User> currentUser(HttpExchange exchange) throws Exception {
        String token = bearerToken(exchange);
        if (token == null) {
            return Optional.empty();
        }
        // A token was sent but is no longer valid: say so, rather than silently showing demo data.
        Optional<User> user = auth.resolveSession(token);
        if (user.isEmpty()) {
            throw new ApiException(401, "Your session has expired. Please sign in again.");
        }
        return user;
    }

    private User requireUser(HttpExchange exchange) throws Exception {
        return currentUser(exchange).orElseThrow(() -> new ApiException(401, "Please sign in first."));
    }

    private static String bearerToken(HttpExchange exchange) {
        String header = exchange.getRequestHeaders().getFirst("Authorization");
        if (header == null || !header.regionMatches(true, 0, "Bearer ", 0, 7)) {
            return null;
        }
        String token = header.substring(7).trim();
        return token.isEmpty() ? null : token;
    }

    // ------------------------------------------------------------------ JSON shaping

    private Map<String, Object> recordJson(AuditedBill audited) {
        UtilityBill bill = audited.bill();
        Map<String, Object> json = new LinkedHashMap<>();
        json.put("id", bill.getId());
        json.put("month", monthLabel(bill.getBillingMonth()));
        json.put("account", bill.getAccountNumber());
        json.put("provider", audited.provider().name());
        json.put("utility", bill.getUtilityType());
        json.put("unit", bill.getUnitLabel());
        json.put("units", bill.getUnitsConsumed());
        json.put("billingDays", bill.getBillingDays());
        json.put("billed", bill.getBilledAmount());
        json.put("legal", audited.discrepancy().getExpectedAmount());
        json.put("delta", audited.discrepancy().getOverchargeAmount());
        json.put("severity", audited.discrepancy().getSeverity());
        json.put("reason", audited.discrepancy().getDiscrepancyReason());
        json.put("status", bill.getStatus());
        return json;
    }

    private Map<String, Object> forecastJson(Insights insights) {
        ForecastResult forecast = insights.forecast();
        Map<String, Object> json = new LinkedHashMap<>();
        json.put("month", monthLabel(insights.forecastMonth()));
        json.put("units", forecast.predictedUnits());
        json.put("cost", forecast.predictedCost());
        json.put("rSquared", forecast.rSquaredPercent());
        json.put("slope", forecast.slopeTrendPerMonth());
        json.put("unit", insights.unitLabel());
        return json;
    }

    /** Bar chart series: one bar per bill, the latest marked if anomalous, plus the forecast bar. */
    private Map<String, Object> chartJson(Insights insights) {
        List<String> labels = new ArrayList<>();
        List<Double> values = new ArrayList<>();
        List<String> kinds = new ArrayList<>();
        List<ConsumptionDataPoint> series = insights.series();
        for (int i = 0; i < series.size(); i++) {
            boolean flagged = i == series.size() - 1 && insights.anomaly() != null && insights.anomaly().isAnomalous();
            labels.add(monthLabel(series.get(i).getMonthLabel()));
            values.add(series.get(i).getUnitsConsumed());
            kinds.add(flagged ? "anomaly" : "actual");
        }
        if (insights.forecast() != null) {
            labels.add(monthLabel(insights.forecastMonth()) + " (forecast)");
            values.add(insights.forecast().predictedUnits());
            kinds.add("forecast");
        }
        Map<String, Object> json = new LinkedHashMap<>();
        json.put("unit", insights.unitLabel());
        json.put("labels", labels);
        json.put("values", values);
        json.put("kinds", kinds);
        return json;
    }

    private static String monthLabel(String yearMonth) {
        return YearMonth.parse(yearMonth).format(MONTH_LABEL);
    }

    private static double round2(double value) {
        return Math.round(value * 100.0) / 100.0;
    }

    // ------------------------------------------------------------------ HTTP plumbing

    private JsonObject readJson(HttpExchange exchange) throws Exception {
        byte[] body = readBody(exchange, MAX_JSON_BYTES, "Request body is too large.");
        try {
            JsonObject json = gson.fromJson(new String(body, StandardCharsets.UTF_8), JsonObject.class);
            if (json == null) {
                throw new ApiException(400, "A JSON request body is required.");
            }
            return json;
        } catch (JsonSyntaxException e) {
            throw new ApiException(400, "The request body is not valid JSON.");
        }
    }

    private static String field(JsonObject json, String name) {
        return json.has(name) && json.get(name).isJsonPrimitive() ? json.get(name).getAsString() : "";
    }

    private static byte[] readBody(HttpExchange exchange, int maxBytes, String tooLargeMessage) throws Exception {
        byte[] body = exchange.getRequestBody().readNBytes(maxBytes + 1);
        if (body.length > maxBytes) {
            throw new ApiException(413, tooLargeMessage);
        }
        if (body.length == 0) {
            throw new ApiException(400, "The request body is empty.");
        }
        return body;
    }

    private static int intParam(HttpExchange exchange, String name) throws ApiException {
        String query = exchange.getRequestURI().getQuery();
        if (query != null) {
            for (String pair : query.split("&")) {
                String[] parts = pair.split("=", 2);
                if (parts.length == 2 && parts[0].equals(name)) {
                    try {
                        return Integer.parseInt(parts[1]);
                    } catch (NumberFormatException e) {
                        break;
                    }
                }
            }
        }
        throw new ApiException(400, "A numeric '" + name + "' query parameter is required.");
    }

    /** First (or last) position of needle in haystack at or after from, or -1. */
    private static int indexOf(byte[] haystack, byte[] needle, int from, boolean last) {
        int found = -1;
        outer:
        for (int i = from; i <= haystack.length - needle.length; i++) {
            for (int j = 0; j < needle.length; j++) {
                if (haystack[i + j] != needle[j]) {
                    continue outer;
                }
            }
            found = i;
            if (!last) {
                break;
            }
        }
        return found;
    }

    private void sendJson(HttpExchange exchange, int status, Object payload) throws IOException {
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        sendBytes(exchange, status, "application/json; charset=UTF-8", gson.toJson(payload).getBytes(StandardCharsets.UTF_8));
    }

    private void sendError(HttpExchange exchange, int status, String message) {
        try {
            sendJson(exchange, status, Map.of("error", message));
        } catch (IOException e) {
            logger.debug("Client went away before the error response could be sent", e);
        }
    }

    private static void sendBytes(HttpExchange exchange, int status, String contentType, byte[] bytes) throws IOException {
        exchange.getResponseHeaders().set("Content-Type", contentType);
        exchange.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }
}
