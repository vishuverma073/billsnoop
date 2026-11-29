# BillSnoop

Household utility bill auditor in plain Java 21. Upload an electricity or water bill PDF and BillSnoop reads it, recomputes the charge from tiered tariff slabs, flags any overcharge, checks the latest month for abnormal usage, forecasts the next bill, and generates a printable dispute notice.

## Features

- **PDF audit**: Apache PDFBox extracts the account number, billing month, units and amount due. The tariff engine recalculates the bill slab by slab, with surcharges and tax, and shows the full breakdown.
- **Accounts**: register and sign in. Passwords are stored as salted PBKDF2 hashes; sessions are bearer tokens of which only a SHA-256 hash is stored.
- **Audit ledger**: every audited bill is saved per user in SQLite. Re-uploading the same statement replaces it.
- **Usage analysis**: Z-score anomaly detection on the latest month against earlier bills, with a seasonal temperature check, and an OLS linear-regression forecast of next month priced through the tariff engine.
- **Dispute notice**: a PDF letter to the provider with the recalculation and the credit requested.
- **Demo mode**: signed-out visitors see a read-only demo household. Its six bills are generated as PDFs and loaded through the same parse and audit pipeline on first start.

## Run

Requires JDK 21 or newer and Maven.

```
mvn package
java -jar target/billsnoop.jar
```

Open http://localhost:8080. During development, `mvn compile exec:java` also works, or run `BillSnoopApp` from IntelliJ IDEA / VS Code.

Sample bills to upload are written to `sample_bills/` on start (six electricity bills, the latest one overcharged, and one water bill).

| Setting | Default | How to change |
| --- | --- | --- |
| Port | 8080 | `PORT` environment variable |
| Database file | `billsnoop.db` | `BILLSNOOP_DB` environment variable or `-Dbillsnoop.db=` |

## Test

```
mvn test
```

41 tests: the tariff engine, anomaly detector, forecaster, password hashing, PDF parser, session serialization, and an integration suite that drives the real HTTP server (register, login, upload, ledger, dispute PDF, delete, logout) against a temporary database.

## Layout

```
src/main/java/com/billsnoop/
  BillSnoopApp.java      entry point
  service/               WebServer (REST + static files), BillAuditService, AuthService,
                         TariffReconciliationService, DemoDataSeeder
  parser/                PdfBillParser (PDFBox + regex)
  ml/                    AnomalyDetector, ConsumptionForecaster, SeasonalTemperatureProfile
  dao/                   GenericDao, BillDao, TariffSlabDao, UserDao, SessionDao, ProviderDao
  model/                 UtilityBill hierarchy, TariffSlab, AuditDiscrepancy, ChargeBreakdown, exceptions
  util/                  DatabaseManager (HikariCP), PasswordHasher, DisputeReportExporter,
                         SampleBillPdfGenerator, AuditSessionSerializer
src/main/resources/
  db/schema.sql          users, sessions, providers, tariff_slabs, bills, audit_discrepancies
  public/                index.html, style.css, app.js
```

## API

Send `Authorization: Bearer <token>` to act as a signed-in user. Without it, read endpoints return the demo household and uploads are audited but not saved.

| Endpoint | Purpose |
| --- | --- |
| `POST /api/auth/register`, `POST /api/auth/login` | Create an account or sign in; returns a session token |
| `POST /api/auth/logout`, `GET /api/auth/me` | End or inspect the session |
| `GET /api/dashboard` | Totals, chart series, forecast and the audit ledger |
| `POST /api/upload-audit` | Audit a PDF sent as the request body (raw or multipart) |
| `POST /api/audit-sample` | Audit the bundled overcharged sample bill |
| `GET /api/ml-diagnostics` | Anomaly report and forecast |
| `GET /api/dispute-pdf?billId=` | Dispute notice PDF for an overcharged bill |
| `DELETE /api/bills?id=` | Remove a bill from your ledger |

## Limitations

- The tariff slabs, surcharges and 8% tax are sample values seeded in `DatabaseManager`, not the tariff order of any real regulator. Edit the `tariff_slabs` table to use real rates.
- The parser reads text-based PDFs with labelled fields (billing month, units, amount due). Scanned images and unusual layouts are rejected with an error.
- The seasonal check uses approximate climate normals for the North Indian plains, not live weather.
- The server speaks plain HTTP and is meant to run locally. Put it behind HTTPS before exposing it.
