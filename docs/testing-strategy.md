# 9. Testing Strategy

## 9.1 Testing Philosophy (The Test Pyramid)

```text
          /  E2E / Postman  \       Few: happy-path & core journeys
        /  Integration Tests  \     Moderate: real Spring + MySQL/locks/security
      /       Unit Tests        \   Many: fast, isolated pure Java & Mockito
```

1. **Unit tests are fast & cheap** — test every math formula, state transition, cargo rule, and edge case here.
2. **Integration tests prove wiring & SQL** — especially MySQL `CHECK` constraints, generated columns, Flyway migrations, Spring Security filters, and **real concurrent booking locking**!
3. **Never fabricate test results:** Every test suite is run via Maven (`mvn test` / `mvn verify`) and inspected honestly.

---

## 9.2 Tooling Stack

| Tool | Role |
|---|---|
| **JUnit 5** | Test runner, parameterized tests (`@ParameterizedTest`), assertions, lifecycle hooks. |
| **Mockito** | Mocking repositories/external ports (`RoutingPort`, `Clock`) in fast unit tests. |
| **AssertJ** | Readable fluent assertions (`assertThat(score).isBetween(...)`). |
| **Spring Boot Test + MockMvc** | Testing controllers, JSON serialization, `@Valid` errors, and JWT/RBAC security rules. |
| **MySQL 8 test database** *(or Testcontainers if Docker is installed)* | Proving real InnoDB row-level locking (`FOR UPDATE`), `CHECK` constraints, and generated columns — **important:** H2 in-memory DB behaves differently from MySQL on locking & JSON columns! |

---

## 9.3 Critical Test Cases by Module

### Pure Unit Tests (Zero Spring Context — < 1 sec!)
1. **Geo & Cargo (`common`):**
   - `HaversineCalculator`: Lucknow↔Delhi ≈ 415–425 km straight-line; same point = 0 km; antipodal/edge coords safe.
   - `CargoCompatibilityMatrix`: `VEGETABLES` + `CHEMICALS` = false; `VEGETABLES` + `FRUITS` = true; `COLD_CHAIN` on `OPEN_BODY` = false.
2. **Matching Engine (`matching.engine`):**
   - Every hard filter H1–H9 passes individually when valid and fails with a clear reason when violated.
   - Opposite-direction load (Delhi→Lucknow on Lucknow→Delhi trip) rejected by detour/direction rule.
   - Score stays strictly within `[0.00, 100.00]`.
   - Configured weights validation fails fast if sum ≠ `1.00`.
   - Deterministic tie-breaking: perishable beats non-perishable; lower detour wins ties.
   - New user with 0 ratings gets neutral cold-start score (`3.5/5`).
3. **Pricing Engine (`pricing.engine`):**
   - Worked example reproduces exact expected `BigDecimal` amounts (`ROUND_HALF_UP`).
   - Tiny load hits `minimumChargeInr` (`₹ 150.00`).
   - Zero detour adds `₹ 0.00`.
   - Multiple handling flags cap at max multiplier.
   - `minSuggested <= recommended <= maxSuggested`.
   - `estimatedSavings` never negative even if shared price ≥ dedicated benchmark.
4. **State Machines & OTP:**
   - Reject illegal transitions (`CANCELLED → CONFIRMED`, `DELIVERED → CANCELLED`, `PENDING_APPROVAL → PICKED_UP`).
   - OTP verification rejects expired OTP, wrong OTP, locked OTP after 5 attempts; accepts exact valid OTP.

### Service Unit Tests (Mockito)
- `BookingService.cancelBooking`: cancels once, releases exact weight/volume, sets `active_load_guard = NULL`, resets load to `OPEN`; calling cancel a *second* time throws `ConflictException` and does **not** double-release capacity!
- `BookingService.createBooking`: ignores any stale match and re-checks live capacity; rejects client's own trip.
- `RatingService`: blocks self-rating, duplicate rating, and rating before `DELIVERED`.

### Integration Tests (`@SpringBootTest`)
1. **Security / MockMvc:**
   - Unauthenticated request to `/api/v1/trips` → `401`.
   - `SHIPPER` calling `POST /api/v1/trucks` → `403`.
   - Shipper A calling `GET /api/v1/bookings/{shipperBBookingId}` → `403` (IDOR test!).
   - Truck owner calling `GET /api/v1/bookings/{id}/otp` → `403`!
   - Suspended user with previously issued JWT → `401`/`403`.
2. **Database Integrity:**
   - Direct SQL attempt setting `reserved_weight_kg > max_weight_kg` rejected by MySQL `CHECK` constraint.
   - Direct SQL attempt inserting two active `booking_items` for the same `load_request_id` rejected by `uk_booking_item_active_load`.
   - `available_weight_kg` automatically equals `max_weight_kg - reserved_weight_kg`.
   - Re-booking a `LoadRequest` *after* its first booking was cancelled succeeds.
3. **Concurrency Test (Flagship Interview Showcase!):**
   - Seed a trip with `max_weight_kg = 500`, `reserved_weight_kg = 0`.
   - Launch **10 concurrent threads** (`ExecutorService` + `CountDownLatch`) each trying to book **150 kg** at the exact same instant.
   - **Assert:**
     - Exactly **3** bookings succeed (`3 × 150 = 450 kg`).
     - Exactly **7** bookings fail cleanly with `409 Conflict` (`INSUFFICIENT_CAPACITY`).
     - Final DB state: `reserved_weight_kg == 450.00`, `available_weight_kg == 50.00`, zero deadlocks, zero 500 errors!
4. **OTP Attempt Rollback Test:**
   - Submit 5 wrong OTPs sequentially through the full service/controller; verify `attempt_count == 5` persisted in DB (not rolled back!), and the 6th attempt (even with the *correct* OTP!) is rejected as locked!
5. **External Routing Fallback Test:**
   - Simulate OSRM timeout/500 → verify `RoutingPort` seamlessly returns `HAVERSINE_FALLBACK` without failing matching or pricing!

---

## 9.4 Debugging Playbook (How You'll Diagnose Failures)

- **Enable SQL logging in `dev`/`test` profile only:** `spring.jpa.show-sql=false` + `logging.level.org.hibernate.SQL=DEBUG` + `org.hibernate.orm.jdbc.bind=TRACE` to inspect exact queries, parameter values, and catch N+1 queries immediately.
- **Inspect locks in MySQL:** When testing concurrency, `SHOW ENGINE INNODB STATUS` and `SELECT * FROM performance_schema.data_locks` show exact row locks.
- **Use fixed `Clock` injection:** Inject `java.time.Clock` into services instead of calling `Instant.now()` directly — makes testing deadline cutoffs, 12h late cancellations, and 24h OTP expiry 100% deterministic (zero `Thread.sleep()`!).
- **IDE Breakpoints:** Step through `JwtAuthenticationFilter` → Controller → Service → Repository to truly understand Spring's request flow and proxy-based `@Transactional` boundaries.

