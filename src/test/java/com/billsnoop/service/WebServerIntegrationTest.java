package com.billsnoop.service;

import com.billsnoop.util.DatabaseManager;
import com.billsnoop.util.SampleBillPdfGenerator;
import com.google.gson.Gson;
import com.google.gson.JsonObject;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.YearMonth;

import static org.junit.jupiter.api.Assertions.*;

/** Drives the real server over HTTP against a temporary SQLite database. */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class WebServerIntegrationTest {
    @TempDir
    static Path tempDir;

    private static final HttpClient http = HttpClient.newHttpClient();
    private static final Gson gson = new Gson();
    private static WebServer server;
    private static String base;
    private static String token;
    private static int billId;

    @BeforeAll
    static void startServer() throws Exception {
        DatabaseManager.shutdown();
        DatabaseManager.initialize("jdbc:sqlite:" + tempDir.resolve("test.db"));
        server = new WebServer(0, tempDir.resolve("samples").toFile());
        server.start();
        base = "http://localhost:" + server.getPort();
    }

    @AfterAll
    static void stopServer() {
        server.stop();
        DatabaseManager.shutdown();
    }

    private static HttpResponse<String> send(String method, String path, HttpRequest.BodyPublisher body, String bearer) throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(base + path)).method(method, body);
        if (bearer != null) {
            request.header("Authorization", "Bearer " + bearer);
        }
        return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private static HttpResponse<String> get(String path, String bearer) throws Exception {
        return send("GET", path, HttpRequest.BodyPublishers.noBody(), bearer);
    }

    private static HttpResponse<String> postJson(String path, String json, String bearer) throws Exception {
        return send("POST", path, HttpRequest.BodyPublishers.ofString(json), bearer);
    }

    private static JsonObject json(HttpResponse<String> response) {
        return gson.fromJson(response.body(), JsonObject.class);
    }

    @Test
    @Order(1)
    void guestSeesDemoAccountBuiltFromRealAudits() throws Exception {
        HttpResponse<String> response = get("/api/dashboard", null);
        assertEquals(200, response.statusCode());
        JsonObject data = json(response);
        assertTrue(data.get("guest").getAsBoolean());
        assertEquals(6, data.get("totalBills").getAsInt());
        assertEquals(1, data.get("overchargedBills").getAsInt());
        // latest demo bill: 412 kWh, correct total 3000.67, billed round(3000.67 * 1.18) = 3541
        assertEquals(540.33, data.get("totalOvercharge").getAsDouble(), 0.001);
        assertTrue(data.get("anomalous").getAsBoolean());
        assertEquals(7, data.getAsJsonObject("chart").getAsJsonArray("values").size());
        // forecast of 408 kWh priced by the tariff: (450 + 1300 + 864 + 50 + 81.60) * 1.08
        assertEquals(2965.25, data.getAsJsonObject("forecast").get("cost").getAsDouble(), 0.001);
    }

    @Test
    @Order(2)
    void registrationValidatesInput() throws Exception {
        assertEquals(400, postJson("/api/auth/register",
                "{\"name\":\"A\",\"email\":\"a@b.co\",\"password\":\"secret1\"}", null).statusCode());
        assertEquals(400, postJson("/api/auth/register",
                "{\"name\":\"Asha Rao\",\"email\":\"not-an-email\",\"password\":\"secret1\"}", null).statusCode());
        assertEquals(400, postJson("/api/auth/register",
                "{\"name\":\"Asha Rao\",\"email\":\"asha@example.com\",\"password\":\"123\"}", null).statusCode());
        assertEquals(400, postJson("/api/auth/register", "not json", null).statusCode());
    }

    @Test
    @Order(3)
    void registerStoresOnlyAPasswordHash() throws Exception {
        HttpResponse<String> response = postJson("/api/auth/register",
                "{\"name\":\"Asha Rao\",\"email\":\"Asha@Example.com\",\"password\":\"secret-pw-1\",\"address\":\"12 MG Road\"}", null);
        assertEquals(200, response.statusCode());
        assertFalse(json(response).get("token").getAsString().isEmpty());

        try (Connection conn = DatabaseManager.getConnection();
             Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery("SELECT password_hash FROM users WHERE email = 'asha@example.com'")) {
            assertTrue(rs.next());
            assertTrue(rs.getString(1).startsWith("pbkdf2$"));
            assertFalse(rs.getString(1).contains("secret-pw-1"));
        }

        assertEquals(400, postJson("/api/auth/register",
                "{\"name\":\"Asha Rao\",\"email\":\"asha@example.com\",\"password\":\"secret-pw-1\"}", null).statusCode());
    }

    @Test
    @Order(4)
    void loginRejectsWrongPasswordAndDemoAccount() throws Exception {
        assertEquals(401, postJson("/api/auth/login",
                "{\"email\":\"asha@example.com\",\"password\":\"wrong-pw\"}", null).statusCode());
        assertEquals(401, postJson("/api/auth/login",
                "{\"email\":\"demo@billsnoop.local\",\"password\":\"!\"}", null).statusCode());

        HttpResponse<String> ok = postJson("/api/auth/login",
                "{\"email\":\"asha@example.com\",\"password\":\"secret-pw-1\"}", null);
        assertEquals(200, ok.statusCode());
        token = json(ok).get("token").getAsString();
        assertEquals("Asha Rao", json(get("/api/auth/me", token)).get("name").getAsString());
    }

    @Test
    @Order(5)
    void newUserStartsWithAnEmptyLedger() throws Exception {
        JsonObject data = json(get("/api/dashboard", token));
        assertFalse(data.get("guest").getAsBoolean());
        assertEquals(0, data.get("totalBills").getAsInt());
        assertFalse(json(get("/api/ml-diagnostics", token)).get("ready").getAsBoolean());
    }

    @Test
    @Order(6)
    void uploadedBillIsAuditedAndSaved() throws Exception {
        File pdf = SampleBillPdfGenerator.createBillPdf(tempDir.resolve("upload.pdf").toFile(),
                "METRO POWER & ELECTRIC CORP", "ELECTRICITY BILL", "ACC-777", YearMonth.of(2026, 3), 30, 300, "kWh", 2500.00);
        byte[] bytes = Files.readAllBytes(pdf.toPath());

        HttpResponse<String> response = send("POST", "/api/upload-audit", HttpRequest.BodyPublishers.ofByteArray(bytes), token);
        assertEquals(200, response.statusCode());
        JsonObject result = json(response);
        assertTrue(result.get("saved").getAsBoolean());
        assertEquals("ACC-777", result.get("account").getAsString());
        assertEquals("Mar 2026", result.get("month").getAsString());
        assertEquals(2008.80, result.get("legal").getAsDouble(), 0.001);   // see TariffReconciliationServiceTest
        assertEquals(491.20, result.get("delta").getAsDouble(), 0.001);
        assertEquals("CRITICAL", result.get("severity").getAsString());
        assertEquals(5, result.getAsJsonArray("breakdown").size());
        billId = result.get("id").getAsInt();

        // Uploading the same statement again replaces it instead of duplicating it.
        send("POST", "/api/upload-audit", HttpRequest.BodyPublishers.ofByteArray(bytes), token);
        JsonObject dashboard = json(get("/api/dashboard", token));
        assertEquals(1, dashboard.get("totalBills").getAsInt());
        assertEquals(491.20, dashboard.get("totalOvercharge").getAsDouble(), 0.001);
        billId = dashboard.getAsJsonArray("records").get(0).getAsJsonObject().get("id").getAsInt();
    }

    @Test
    @Order(7)
    void multipartUploadAndGuestUploadWork() throws Exception {
        File pdf = SampleBillPdfGenerator.createBillPdf(tempDir.resolve("guest.pdf").toFile(),
                "METRO POWER & ELECTRIC CORP", "ELECTRICITY BILL", "ACC-888", YearMonth.of(2026, 4), 30, 80, "kWh", 460.08);
        byte[] bytes = Files.readAllBytes(pdf.toPath());
        byte[] head = ("--XYZ\r\nContent-Disposition: form-data; name=\"file\"; filename=\"b.pdf\"\r\n"
                + "Content-Type: application/pdf\r\n\r\n").getBytes(StandardCharsets.US_ASCII);
        byte[] tail = "\r\n--XYZ--\r\n".getBytes(StandardCharsets.US_ASCII);
        byte[] multipart = new byte[head.length + bytes.length + tail.length];
        System.arraycopy(head, 0, multipart, 0, head.length);
        System.arraycopy(bytes, 0, multipart, head.length, bytes.length);
        System.arraycopy(tail, 0, multipart, head.length + bytes.length, tail.length);

        HttpResponse<String> response = send("POST", "/api/upload-audit", HttpRequest.BodyPublishers.ofByteArray(multipart), null);
        assertEquals(200, response.statusCode());
        JsonObject result = json(response);
        assertFalse(result.get("saved").getAsBoolean());
        assertEquals(0.0, result.get("delta").getAsDouble(), 0.001);
        // a guest audit must not land in the demo ledger
        assertEquals(6, json(get("/api/dashboard", null)).get("totalBills").getAsInt());
    }

    @Test
    @Order(8)
    void badUploadsGetClientErrors() throws Exception {
        assertEquals(400, send("POST", "/api/upload-audit",
                HttpRequest.BodyPublishers.ofString("definitely not a pdf"), token).statusCode());
        HttpResponse<String> broken = send("POST", "/api/upload-audit",
                HttpRequest.BodyPublishers.ofString("%PDF-1.4 garbage %%EOF"), token);
        assertEquals(422, broken.statusCode());
        assertFalse(broken.body().contains("billsnoop-upload"), "server temp path must not leak");
        assertEquals(404, get("/api/upload-audit", token).statusCode());   // wrong HTTP method
    }

    @Test
    @Order(9)
    void disputePdfIsGeneratedOnlyForOwnOverchargedBill() throws Exception {
        HttpResponse<byte[]> pdf = http.send(HttpRequest.newBuilder(URI.create(base + "/api/dispute-pdf?billId=" + billId))
                .header("Authorization", "Bearer " + token).build(), HttpResponse.BodyHandlers.ofByteArray());
        assertEquals(200, pdf.statusCode());
        assertEquals("%PDF", new String(pdf.body(), 0, 4, StandardCharsets.US_ASCII));
        assertEquals("DISPUTED", json(get("/api/dashboard", token)).getAsJsonArray("records")
                .get(0).getAsJsonObject().get("status").getAsString());

        // a guest (demo account) cannot reach another user's bill
        assertEquals(404, get("/api/dispute-pdf?billId=" + billId, null).statusCode());
        assertEquals(400, get("/api/dispute-pdf", token).statusCode());
    }

    @Test
    @Order(10)
    void deletingRequiresLoginAndOwnership() throws Exception {
        assertEquals(401, send("DELETE", "/api/bills?id=" + billId, HttpRequest.BodyPublishers.noBody(), null).statusCode());
        assertEquals(404, send("DELETE", "/api/bills?id=1", HttpRequest.BodyPublishers.noBody(), token).statusCode());
        assertEquals(200, send("DELETE", "/api/bills?id=" + billId, HttpRequest.BodyPublishers.noBody(), token).statusCode());
        assertEquals(0, json(get("/api/dashboard", token)).get("totalBills").getAsInt());
        assertEquals(6, json(get("/api/dashboard", null)).get("totalBills").getAsInt());
    }

    @Test
    @Order(11)
    void logoutInvalidatesTheToken() throws Exception {
        assertEquals(200, postJson("/api/auth/logout", "{}", token).statusCode());
        assertEquals(401, get("/api/dashboard", token).statusCode());
        assertEquals(401, get("/api/auth/me", token).statusCode());
    }

    @Test
    @Order(12)
    void staticFilesAreServedAndTraversalIsBlocked() throws Exception {
        HttpResponse<String> index = get("/", null);
        assertEquals(200, index.statusCode());
        assertTrue(index.body().contains("BillSnoop"));
        assertEquals(200, get("/app.js", null).statusCode());
        assertEquals(404, get("/../db/schema.sql", null).statusCode());
        assertEquals(404, get("/missing.html", null).statusCode());
    }
}
