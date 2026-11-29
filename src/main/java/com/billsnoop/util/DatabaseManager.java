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
import java.sql.SQLException;
import java.sql.Statement;

/**
 * Thread-safe Database Connection Pool Manager using HikariCP.
 * Supports SQLite (local embedded) and MySQL.
 */
public class DatabaseManager {
    private static final Logger logger = LoggerFactory.getLogger(DatabaseManager.class);
    private static HikariDataSource dataSource;

    // Default to portable embedded SQLite database stored in application folder
    private static final String DB_URL = "jdbc:sqlite:billsnoop.db";

    private DatabaseManager() {
        // Private constructor to prevent direct instantiation
    }

    public static synchronized void initialize() {
        if (dataSource != null) {
            return;
        }

        try {
            logger.info("Initializing HikariCP database connection pool for URL: {}", DB_URL);
            HikariConfig config = new HikariConfig();
            config.setJdbcUrl(DB_URL);
            config.setDriverClassName("org.sqlite.JDBC"); // Explicit driver registration for SQLite + HikariCP
            config.setPoolName("BillSnoopHikariPool");
            config.setMaximumPoolSize(10);
            config.setMinimumIdle(2);
            config.setIdleTimeout(30000);
            config.setConnectionTimeout(10000);

            dataSource = new HikariDataSource(config);
            logger.info("Database connection pool initialized successfully.");

            // Execute schema migrations on startup
            applySchema();
            seedDefaultData();
        } catch (Exception e) {
            logger.error("Failed to initialize database connection pool", e);
            throw new RuntimeException("Database initialization failure", e);
        }
    }

    public static Connection getConnection() throws SQLException {
        if (dataSource == null) {
            initialize();
        }
        return dataSource.getConnection();
    }

    private static void applySchema() {
        logger.info("Verifying and applying database schema from schema.sql...");
        try (InputStream is = DatabaseManager.class.getResourceAsStream("/db/schema.sql")) {
            if (is == null) {
                logger.warn("schema.sql not found in classpath. Skipping migration.");
                return;
            }

            try (BufferedReader reader = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8));
                 Connection conn = getConnection();
                 Statement stmt = conn.createStatement()) {

                StringBuilder sql = new StringBuilder();
                String line;
                while ((line = reader.readLine()) != null) {
                    line = line.trim();
                    if (line.isEmpty() || line.startsWith("--")) {
                        continue;
                    }
                    // Strip inline comments if present
                    int commentIndex = line.indexOf("--");
                    if (commentIndex != -1) {
                        line = line.substring(0, commentIndex).trim();
                    }
                    sql.append(line).append(" ");
                    if (line.endsWith(";")) {
                        stmt.execute(sql.toString());
                        sql.setLength(0);
                    }
                }
                logger.info("Database schema applied successfully.");
            }
        } catch (Exception e) {
            logger.error("Error executing schema.sql migration", e);
        }
    }

    private static void seedDefaultData() {
        // Seed default sample providers and tariff slabs if table is empty
        String checkSql = "SELECT COUNT(*) FROM providers";
        try (Connection conn = getConnection();
             Statement stmt = conn.createStatement();
             var rs = stmt.executeQuery(checkSql)) {

            if (rs.next() && rs.getInt(1) == 0) {
                logger.info("Seeding initial utility providers and tariff slabs...");
                stmt.executeUpdate("""
                    INSERT INTO providers (name, utility_type, customer_care_email, state_jurisdiction)
                    VALUES 
                    ('Metro Power & Electric', 'ELECTRICITY', 'billing@metropower.com', 'State Grid A'),
                    ('City Clean Water', 'WATER', 'support@citywater.gov', 'Municipal District 1'),
                    ('National Gas Co', 'GAS', 'care@nationalgas.com', 'Regional Zone 4');
                """);

                stmt.executeUpdate("""
                    INSERT INTO tariff_slabs (provider_id, tier_name, min_units, max_units, rate_per_unit, effective_year)
                    VALUES 
                    (1, 'Tier 1 (Base Lifeline)', 0.0, 100.0, 0.10, 2026),
                    (1, 'Tier 2 (Standard Usage)', 101.0, 300.0, 0.18, 2026),
                    (1, 'Tier 3 (High Consumption)', 301.0, 999999.0, 0.30, 2026),
                    (2, 'Tier 1 (Base Clean Water)', 0.0, 5000.0, 0.006, 2026),
                    (2, 'Tier 2 (Excessive Water)', 5001.0, 999999.0, 0.012, 2026);
                """);

                stmt.executeUpdate("""
                    INSERT INTO users (name, email, password, address)
                    VALUES ('John Doe', 'john.doe@example.com', 'password123', '742 Evergreen Terrace');
                """);
                logger.info("Default seed data inserted successfully.");
            }
        } catch (Exception e) {
            logger.warn("Seed data insertion skipped or already exists: {}", e.getMessage());
        }

        // Auto-migrate users table if password column is missing in existing sqlite DB
        try (Connection conn = getConnection();
             Statement stmt = conn.createStatement()) {
            stmt.executeUpdate("ALTER TABLE users ADD COLUMN password TEXT NOT NULL DEFAULT 'password123';");
        } catch (Exception ignored) {
            // Column already exists
        }
    }

    public static synchronized void shutdown() {
        if (dataSource != null && !dataSource.isClosed()) {
            logger.info("Closing HikariCP database pool...");
            dataSource.close();
            dataSource = null;
        }
    }
}
