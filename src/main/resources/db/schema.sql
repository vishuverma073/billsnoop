-- ==========================================================
-- BillSnoop Database Schema
-- Compatible with SQLite and MySQL
-- ==========================================================

CREATE TABLE IF NOT EXISTS users (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    name TEXT NOT NULL,
    email TEXT UNIQUE NOT NULL,
    password TEXT NOT NULL DEFAULT 'password123',
    address TEXT,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS providers (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    name TEXT NOT NULL,
    utility_type TEXT NOT NULL, -- ELECTRICITY, WATER, GAS, INTERNET
    customer_care_email TEXT,
    state_jurisdiction TEXT
);

CREATE TABLE IF NOT EXISTS tariff_slabs (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    provider_id INTEGER NOT NULL,
    tier_name TEXT NOT NULL,         -- e.g., "Tier 1 (Base)", "Tier 2 (Normal)"
    min_units REAL NOT NULL,         -- e.g., 0.0
    max_units REAL NOT NULL,         -- e.g., 100.0 (or 999999 for uncapped)
    rate_per_unit REAL NOT NULL,     -- e.g., 0.10
    effective_year INTEGER NOT NULL, -- e.g., 2026
    FOREIGN KEY (provider_id) REFERENCES providers (id) ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS bills (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    user_id INTEGER NOT NULL,
    provider_id INTEGER NOT NULL,
    account_number TEXT NOT NULL,
    billing_month TEXT NOT NULL,      -- e.g., "2026-09"
    billing_days INTEGER DEFAULT 30,  -- Detects artificial cycle extension
    units_consumed REAL NOT NULL,
    billed_amount REAL NOT NULL,
    status TEXT DEFAULT 'AUDITED',    -- PENDING, AUDITED, DISPUTED
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    FOREIGN KEY (provider_id) REFERENCES providers (id) ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS audit_discrepancies (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    bill_id INTEGER NOT NULL,
    expected_amount REAL NOT NULL,
    billed_amount REAL NOT NULL,
    overcharge_amount REAL NOT NULL,
    discrepancy_reason TEXT NOT NULL,
    severity TEXT NOT NULL,            -- CRITICAL, WARNING, INFO
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (bill_id) REFERENCES bills (id) ON DELETE CASCADE
);
