package com.billsnoop.util;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

/**
 * Thread-safe database connection pool manager (HikariCP over embedded SQLite).
 * The database file defaults to billsnoop.db and can be changed with the
 * BILLSNOOP_DB environment variable or the billsnoop.db system property.
 */
public class DatabaseManager {
    private static final Logger logger = LoggerFactory.getLogger(DatabaseManager.class);
    private static HikariDataSource dataSource;

    private DatabaseManager() {
    }

    public static synchronized void initialize() {
        if (dataSource == null) {
            initialize("jdbc:sqlite:" + resolveDatabasePath());
        }
    }

    /** Opens the pool on an explicit JDBC URL (used by tests to point at a temp database). */
    public static synchronized void initialize(String jdbcUrl) {
        if (dataSource != null) {
            return;
        }
        logger.info("Initializing database connection pool for URL: {}", jdbcUrl);
        HikariConfig config = new HikariConfig();
        config.setJdbcUrl(jdbcUrl);
        config.setDriverClassName("org.sqlite.JDBC");
        config.setPoolName("BillSnoopHikariPool");
        config.setMaximumPoolSize(4);
        config.setConnectionTimeout(10000);
        // SQLite ignores foreign keys unless asked, and needs a busy timeout for concurrent writers.
        config.addDataSourceProperty("foreign_keys", "true");
        config.addDataSourceProperty("busy_timeout", "5000");
        config.addDataSourceProperty("journal_mode", "WAL");

        try {
            dataSource = new HikariDataSource(config);
            applySchema();
            seedReferenceData();
        } catch (Exception e) {
            shutdown();
            throw new IllegalStateException("Database initialization failure: " + e.getMessage(), e);
        }
    }

    private static String resolveDatabasePath() {
        String path = System.getProperty("billsnoop.db");
        if (path == null || path.isBlank()) {
            path = System.getenv("BILLSNOOP_DB");
        }
        return (path == null || path.isBlank()) ? "billsnoop.db" : path;
    }

    public static Connection getConnection() throws SQLException {
        if (dataSource == null) {
            initialize();
        }
        return dataSource.getConnection();
    }

    private static void applySchema() throws Exception {
        try (InputStream is = DatabaseManager.class.getResourceAsStream("/db/schema.sql")) {
            if (is == null) {
                throw new IllegalStateException("db/schema.sql not found on the classpath");
            }
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8));
                 Connection conn = dataSource.getConnection();
                 Statement stmt = conn.createStatement()) {

                StringBuilder sql = new StringBuilder();
                String line;
                while ((line = reader.readLine()) != null) {
                    int commentIndex = line.indexOf("--");
                    if (commentIndex != -1) {
                        line = line.substring(0, commentIndex);
                    }
                    line = line.trim();
                    if (line.isEmpty()) {
                        continue;
                    }
                    sql.append(line).append(' ');
                    if (line.endsWith(";")) {
                        stmt.execute(sql.toString());
                        sql.setLength(0);
                    }
                }

                // A database created by the first prototype stored plain-text passwords in a
                // different column. Refuse to run on it instead of failing later with odd errors.
                boolean hasHashColumn = false;
                try (ResultSet rs = stmt.executeQuery("PRAGMA table_info(users)")) {
                    while (rs.next()) {
                        if ("password_hash".equals(rs.getString("name"))) {
                            hasHashColumn = true;
                        }
                    }
                }
                if (!hasHashColumn) {
                    throw new IllegalStateException(
                            "the database file uses an old schema; delete it (or set BILLSNOOP_DB to a new path) and restart");
                }
            }
        }
        logger.info("Database schema verified.");
    }

    /**
     * Seeds providers and tariff slabs on first start. The rates are SAMPLE values in rupees
     * for demonstration, not the tariff order of any real regulator.
     */
    private static void seedReferenceData() throws SQLException {
        try (Connection conn = dataSource.getConnection();
             Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery("SELECT COUNT(*) FROM providers")) {

            if (rs.next() && rs.getInt(1) == 0) {
                logger.info("Seeding sample utility providers and tariff slabs...");
                stmt.executeUpdate("""
                    INSERT INTO providers (id, name, utility_type, customer_care_email, state_jurisdiction)
                    VALUES
                    (1, 'Metro Power & Electric', 'ELECTRICITY', 'billing@metropower.example', 'Sample State Grid'),
                    (2, 'City Clean Water Board', 'WATER', 'support@citywater.example', 'Sample Municipal District')
                    """);

                stmt.executeUpdate("""
                    INSERT INTO tariff_slabs (provider_id, tier_name, min_units, max_units, rate_per_unit, effective_year)
                    VALUES
                    (1, 'Slab 1 (0-100 kWh)', 0.0, 100.0, 4.50, 2026),
                    (1, 'Slab 2 (101-300 kWh)', 101.0, 300.0, 6.50, 2026),
                    (1, 'Slab 3 (above 300 kWh)', 301.0, 999999.0, 8.00, 2026),
                    (2, 'Slab 1 (0-20 kL)', 0.0, 20.0, 8.00, 2026),
                    (2, 'Slab 2 (above 20 kL)', 21.0, 999999.0, 15.00, 2026)
                    """);
            }
        }
    }

    public static synchronized void shutdown() {
        if (dataSource != null) {
            if (!dataSource.isClosed()) {
                dataSource.close();
            }
            dataSource = null;
        }
    }
}
