# Database Setup & Operations Guide (MySQL 8 + Flyway)

This guide covers setting up, migrating, verifying, testing, and troubleshooting the **BackhaulX** database layer.

---

## 1. Prerequisites

- **Java 21** (Eclipse Temurin 21 or equivalent)
- **Apache Maven 3.9+** (verified with 3.10.3)
- **MySQL 8.0+** running locally on port `3306`

---

## 2. Create Databases

Connect to MySQL Workbench or the `mysql` CLI and create two separate schemas (never run destructive tests against your development database):

```sql
CREATE DATABASE IF NOT EXISTS backhaulx
    CHARACTER SET utf8mb4
    COLLATE utf8mb4_unicode_ci;

CREATE DATABASE IF NOT EXISTS backhaulx_test
    CHARACTER SET utf8mb4
    COLLATE utf8mb4_unicode_ci;
```

---

## 3. Environment Variables

Spring Boot does **not** automatically read `.env` files. Set variables in your shell session or IDE Run Configuration (use `backend/.env.example` as a reference template; keep real secrets only in untracked `backend/.env` or your OS/IDE environment):

```powershell
$env:SPRING_PROFILES_ACTIVE = "dev"
$env:SERVER_PORT = "8081"   # Use 8081 if port 8080 is occupied (e.g., by Oracle TNSLSNR)
$env:DB_URL = "jdbc:mysql://localhost:3306/backhaulx?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC"
$env:DB_USERNAME = "root"
$env:DB_PASSWORD = "<your-local-mysql-password>"
```

**Security rules:**
- Never commit `backend/.env` (ignored via `backend/.gitignore`).
- Keep `backend/.env.example` containing placeholders only.
- Never hardcode database credentials or API keys in `application.yml`.

---

## 4. Flyway Migration Inventory

Flyway owns all schema creation and evolution (`spring.jpa.hibernate.ddl-auto: validate`).

| Version | File | Purpose |
|---|---|---|
| `V1` | `V1__create_core_tables.sql` | `users`, `trucks`, `trips` (with generated capacity columns), `load_requests` |
| `V2` | `V2__create_matching_booking_delivery_tables.sql` | `match_results`, `bookings`, `booking_items` (with `active_load_guard`), `delivery_events`, `delivery_otps`, `payment_records`, `ratings`, `route_cache` |
| `V3` | `V3__add_performance_indexes.sql` | Non-redundant indexes: `idx_trucks_verification`, `idx_loads_route`, `idx_payments_ref`, `idx_payments_status`, `idx_route_cache_fetched` |

> **Rule:** Never edit a migration file after it has been applied. Create a new sequential migration (`V4__...sql`) for future changes.

### Running Migrations
Flyway runs automatically when the Spring Boot application starts:

```powershell
mvn -f backend/pom.xml -o spring-boot:run
```

---

## 5. Verifying the Schema in MySQL

```sql
USE backhaulx;

-- Check migration status (all rows should have success = 1)
SELECT installed_rank, version, description, script, execution_time, success
FROM flyway_schema_history
ORDER BY installed_rank;

-- List all tables (12 domain tables + flyway_schema_history)
SHOW FULL TABLES;

-- Inspect generated columns on trips
SELECT COLUMN_NAME, COLUMN_TYPE, EXTRA, GENERATION_EXPRESSION
FROM information_schema.COLUMNS
WHERE TABLE_SCHEMA = 'backhaulx' AND TABLE_NAME = 'trips' AND GENERATION_EXPRESSION <> '';
```

Health endpoints (assuming `SERVER_PORT=8081`):
- `GET http://localhost:8081/api/v1/health` — app metadata (DB-independent)
- `GET http://localhost:8081/actuator/health` — full app + MySQL connectivity check

---

## 6. Running Database Tests

### Fast Unit & Metadata Tests (No MySQL Required)
```powershell
mvn -f backend/pom.xml -o test
```

### Full MySQL 8 Integration & Concurrency Tests (Uses `backhaulx_test`)
```powershell
$env:RUN_MYSQL_TESTS = "true"
$env:DB_PASSWORD = "<your-local-mysql-password>"
$env:TEST_DB_URL = "jdbc:mysql://localhost:3306/backhaulx_test?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC"
mvn -f backend/pom.xml -o test -Dtest=BackhaulXDatabaseIntegrationTest
```

These tests verify Flyway V1–V3, Hibernate `ddl-auto: validate`, generated columns, foreign keys, `CHECK` constraints, `active_load_guard` uniqueness, 10-thread pessimistic-locking capacity allocation, and idempotent booking expiry — cleaning up only the rows they create.

---

## 7. Common Troubleshooting

| Issue | Cause | Fix |
|---|---|---|
| `Port 8080 was already in use` | Another service (e.g., Oracle `TNSLSNR`) holds `8080` | Set `$env:SERVER_PORT = "8081"` |
| `Failed to delete ...\target\classes\...` on `mvn clean` | OneDrive sync or IDE indexer locking `target/` | Run `mvn -f backend/pom.xml -o test` (skip `clean`) or exclude `target/` from OneDrive sync |
| `PKIX path building failed` on Maven download | Antivirus HTTPS scanning (e.g., AVG Web Shield) re-signing Maven Central | Run Maven with `"-Djavax.net.ssl.trustStoreType=Windows-ROOT"` (keeps TLS verification ON) or add a Web Shield exception for `repo.maven.apache.org` |
| `Access denied for user` / missing `DB_PASSWORD` | Env var not exported into the running shell (Spring Boot ignores `.env`) | Export `$env:DB_PASSWORD` in the same PowerShell session or IDE Run Config |
| `Schema-validation: wrong column type` | JPA entity mapping differs from Flyway SQL | Fix the Java entity annotation (`columnDefinition`, `precision`, `scale`) — never switch `ddl-auto` to `update` |
| `Migration checksum mismatch` | An already-applied `V*__*.sql` file was edited | Restore the original migration file; place schema changes in a new `V(n+1)__*.sql` migration |

