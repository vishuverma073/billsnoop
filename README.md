# BillSnoop

Household utility bill auditor in plain Java 21. Upload an electricity or water bill PDF, and BillSnoop recomputes the charge from tiered tariff slabs, flags overcharges, runs a z-score anomaly check and a linear-regression forecast on usage, and generates a printable dispute notice PDF.

## Stack

- Java 21, Maven
- JDK built-in `com.sun.net.httpserver.HttpServer` (no Spring) on port 8080
- SQLite via JDBC + HikariCP
- Apache PDFBox 3 (PDF parsing and generation)
- Apache Commons Math 3 (z-score, OLS regression)
- Frontend: static HTML/CSS/JS with Tailwind CDN and Chart.js

## Layout

```
src/main/java/com/billsnoop/
  BillSnoopApp.java      entry point
  service/               WebServer (REST + static files), TariffReconciliationService
  parser/                PdfBillParser (PDFBox + regex)
  ml/                    AnomalyDetector, ConsumptionForecaster
  dao/                   GenericDao, TariffSlabDao
  model/                 UtilityBill hierarchy, TariffSlab, AuditDiscrepancy, exceptions
  util/                  DatabaseManager, DisputeReportExporter, SampleBillPdfGenerator
src/main/resources/
  db/schema.sql          users, providers, tariff_slabs, bills, audit_discrepancies
  public/                index.html, style.css, app.js
```

## Run

```
mvn compile exec:java -Dexec.mainClass=com.billsnoop.BillSnoopApp
```

Or open the folder in IntelliJ IDEA / VS Code and run `BillSnoopApp`. Then open http://localhost:8080.

## API

| Endpoint | Purpose |
| --- | --- |
| `/api/dashboard` | Overview numbers and chart data |
| `/api/audit-sample` | Audit the bundled sample bill |
| `/api/upload-audit` | Upload a PDF bill and audit it |
| `/api/ml-diagnostics` | Anomaly report and next-month forecast |
| `/api/dispute-pdf` | Download a dispute notice PDF |
| `/api/auth/register`, `/api/auth/login` | Account creation and login |

## Known limitations

- Dashboard and ML endpoints use hardcoded sample history, not the database.
- Passwords are stored in plain text and there are no sessions. Demo use only.
- Tariff slabs are seeded sample values, not real regulator tariffs.
- No tests yet.
