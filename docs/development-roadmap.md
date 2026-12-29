# 10. Development Roadmap (14 Phases)

> **Discipline Rule:** Complete phases **in order**. Do not skip ahead or implement future features silently. Each phase ends with a reviewable milestone, tests, a Git commit, interview Q&A, and one small task you implement yourself!

---

## Phase Overview

```mermaid
flowchart TD
    P1["P1: Requirements & Design"] --> P2["P2: DB Schema & Flyway"]
    P2 --> P3["P3: Spring Boot Setup"]
    P3 --> P4["P4: Auth & Users (JWT/RBAC)"]
    P4 --> P5["P5: Trucks & Trips"]
    P5 --> P6["P6: Load Requests"]
    P6 --> P7["P7: Matching Engine"]
    P7 --> P8["P8: Capacity Allocation"]
    P8 --> P9["P9: Pricing Engine"]
    P9 --> P10["P10: Booking, Delivery & Ratings"]
    P10 --> P11["P11: React Frontend"]
    P11 --> P12["P12: OSRM & Gemini Integrations"]
    P12 --> P13["P13: Testing & Optimization"]
    P13 --> P14["P14: Deployment & Portfolio Polish"]
```

---

## Detailed Phase Plan

### Phase 1 — Requirements & System Design *(Current Phase — Docs Ready for Review)*
- **Deliverables:** `README.md` + 10 design documents in `docs/`.
- **Learning Focus:** Translating vague product ideas into concrete invariants, state machines, edge cases, and ADRs.
- **Interview Topic:** Monolith vs Microservices; why start with requirements & data modeling before coding.
- **Your Task:** Review all 16 proposed defaults (`GAP-01`–`GAP-16` in `business-requirements.md`) and mark which ones you accept or want changed.

### Phase 2 — Database Design & Schema Migration
- **Deliverables:** MySQL 8 database setup, `V1__init_schema.sql` (Flyway), `V2__seed_sample_data.sql` (cities, sample users, trucks, trips, loads).
- **Learning Focus:** 3NF normalization, foreign keys, `CHECK` constraints, generated columns, composite indexes, `DECIMAL` vs `DOUBLE`, `EXPLAIN`.
- **Interview Topic:** Indexing leftmost prefix rule, normalization vs intentional snapshotting, `active_load_guard` unique trick.
- **Your Task:** Write 3 raw SQL queries (`available trips by weight`, `top utilization truck`, `shipper bookings timeline`) and inspect `EXPLAIN` output.

### Phase 3 — Spring Boot 3 Project Setup
- **Deliverables:** `backend/` Maven project (Java 21, Spring Boot 3), `application.yml` profiles (`dev`, `test`), `GlobalExceptionHandler`, `ApiErrorResponse`, `ClockConfig`, Swagger/OpenAPI UI, `/actuator/health`, `HaversineCalculator`, `CargoCompatibilityMatrix`.
- **Learning Focus:** Spring Boot auto-configuration, Dependency Injection (constructor injection!), `@ConfigurationProperties`, Bean Validation, turning off OSIV.
- **Interview Topic:** IoC/DI, constructor vs field injection, why `record` DTOs, checked vs unchecked exceptions.
- **Your Task:** Add one unit test for a new cargo rule in `CargoCompatibilityMatrix`.

### Phase 4 — Authentication & User Management
- **Deliverables:** `User` entity/repo, BCrypt hashing, `JwtService`, `JwtAuthenticationFilter`, `SecurityConfig`, register/login/profile/admin-suspend APIs + security MockMvc tests.
- **Learning Focus:** Spring Security filter chain, stateless JWT vs sessions, RBAC, password salting.
- **Interview Topic:** Authentication vs Authorization, how JWT signature verification works, why passwords use BCrypt instead of SHA-256.
- **Your Task:** Add a validation rule preventing weak passwords (min 8 chars, digit + letter) and write a MockMvc test verifying `400`.

### Phase 5 — Truck & Trip Management
- **Deliverables:** `Truck` & `Trip` CRUD/lifecycle APIs, capacity snapshot rule (`trip.maxWeightKg <= truck.maxWeightKg`), city-level search with pagination, ownership checks, admin truck verification.
- **Learning Focus:** `@ManyToOne` lazy loading, preventing N+1 queries, Spring Data `Pageable`, DTO mappers.
- **Interview Topic:** `FetchType.LAZY` vs `EAGER`, N+1 problem & solutions, pagination performance.
- **Your Task:** Add a query filter `isReturnTripOnly=true` on `GET /api/v1/trips`.

### Phase 6 — Load Request Management
- **Deliverables:** `LoadRequest` CRUD/cancel APIs, automatic volume computation (`L×W×H / 1,000,000`), direct distance calculation (Haversine initially), PII masking on public discovery endpoints.
- **Learning Focus:** Derived vs persisted fields, validation across multiple fields (`deliveryDeadline > pickupDeadline`), IDOR prevention.
- **Interview Topic:** How to enforce cross-field validation cleanly in Spring; horizontal privilege escalation (IDOR).
- **Your Task:** Write unit tests covering invalid dimensions, past deadlines, and another shipper attempting to edit your load.

### Phase 7 — Intelligent Matching Engine
- **Deliverables:** Pure-Java `MatchEligibilityFilter` (H1–H9) + `MatchScorer` (6 configurable normalized factors), `MatchingProperties`, `MatchResult` persistence, shipper & owner matching endpoints, extensive unit tests.
- **Learning Focus:** Strategy/pipeline design, configuration validation at startup, algorithmic complexity ($O(N \log K)$ top-K), deterministic tie-breaking.
- **Interview Topic:** Walk through your matching algorithm, weights, explainability, and time complexity!
- **Your Task:** Add a configurable minimum score threshold (`minMatchScore`, e.g., `40.0`) to filter low-quality matches from the ranked list.

### Phase 8 — Capacity Allocation Engine *(Core SDE Highlight!)*
- **Deliverables:** `CapacityAllocationService` using `PESSIMISTIC_WRITE` (`SELECT ... FOR UPDATE`), deadlock-safe lock ordering, atomic reserve/release, `BookingExpirationScheduler` (`@Scheduled`), **multi-threaded concurrency test (10 threads competing for 500 kg)**.
- **Learning Focus:** ACID properties, isolation levels, lost-update race condition, pessimistic vs optimistic locking, `@Transactional` rollback rules.
- **Interview Topic:** Explain exactly how you prevented overbooking under concurrent requests!
- **Your Task:** Write a second concurrency test verifying concurrent *cancel + book* operations keep `reserved_weight_kg` exact.

### Phase 9 — Pricing Engine
- **Deliverables:** Pure-Java `PriceCalculator` (`BigDecimal`), `PricingProperties`, `HistoricalPricingService` (SQL aggregations), `POST /api/v1/pricing/estimate`, unit tests.
- **Learning Focus:** Why `BigDecimal` matters for money, rounding modes, SQL `GROUP BY`/`AVG` projections, price-tampering defense.
- **Interview Topic:** Floating-point precision bugs in finance; how to guarantee historical quote immutability.
- **Your Task:** Add a configurable weekend/festival multiplier hook (default `1.00`) with a unit test.

### Phase 10 — Booking, Delivery, OTP, Ratings & Analytics
- **Deliverables:** Full booking lifecycle (`create`, `accept`, `reject`, `cancel`, `pickup`, `in-transit`, `verify-delivery`, `dispute`, `admin resolve`), hashed `DeliveryOtp` with `noRollbackFor` attempt tracking, append-only `DeliveryEvent`, `PaymentRecord`, `Rating` + user rating recalculation, Analytics summary APIs.
- **Learning Focus:** State machine enforcement, cryptographic `SecureRandom` + HMAC/BCrypt, audit trails, transaction rollback traps.
- **Interview Topic:** State pattern / guard methods, OTP brute-force protection & the `@Transactional` rollback trap, updating aggregate ratings safely.
- **Your Task:** Implement the `GET /api/v1/analytics/admin/top-corridors` endpoint returning top 5 origin→destination pairs by completed trip count.

### Phase 11 — React Frontend Integration
- **Deliverables:** `frontend/` Vite + React app, clean responsive dashboard UI for Shipper, Truck Owner, and Admin, JWT auth context, Axios interceptor, Trip/Load creation forms, interactive Match Score breakdown bars, Pricing breakdown card, Booking timeline & OTP verification modal, basic Analytics cards.
- **Learning Focus:** Consuming REST APIs cleanly, protected routes, handling 401/403/409 UX gracefully, UTC → IST display conversion.
- **Interview Topic:** CORS, storing tokens carefully, frontend validation vs backend authority.
- **Your Task:** Build a filterable status badge component and empty-state card for one dashboard view.

### Phase 12 — External Integrations (OSRM & Optional Gemini)
- **Deliverables:** `RoutingPort` + `OsrmRoutingAdapter` (with timeout, `route_cache` DB table, `HaversineFallbackAdapter`), optional `AiAssistantPort` + `GeminiAssistantAdapter` (match explanation rephrasing & free-text load drafting behind feature flag).
- **Learning Focus:** Hexagonal "Ports & Adapters" pattern, resilience (timeouts + graceful fallback), never calling external HTTP inside a DB lock, safe LLM boundaries.
- **Interview Topic:** How you handle flaky third-party APIs without breaking core transactions; how you keep AI strictly non-authoritative.
- **Your Task:** Write a fallback test where `OsrmRoutingAdapter` throws a timeout exception and verify `route_cache` stores `HAVERSINE_FALLBACK`.

### Phase 13 — Testing, Performance & Hardening
- **Deliverables:** Code coverage review (core engines & services well-covered), query count / N+1 audit via Hibernate SQL stats, `EXPLAIN` check on key queries, Postman end-to-end collection verified, security checklist walkthrough.
- **Learning Focus:** Profiling SQL queries, avoiding premature optimization, diagnosing real bottlenecks.
- **Interview Topic:** How you debugged/optimized a slow query or race condition in your project.
- **Your Task:** Run `EXPLAIN` on the trip search and historical pricing queries and record findings in `docs/performance-notes.md`.

### Phase 14 — Deployment & Portfolio Documentation
- **Deliverables:** Clean `Dockerfile` / `docker-compose.yml` (optional local reproducible setup for MySQL + Backend + Frontend), GitHub README with architecture screenshots & demo flow, interview story sheet (STAR format), sample API walkthrough.
- **Learning Focus:** Environment-based config, reproducible builds, presenting architecture decisions clearly to interviewers.
- **Interview Topic:** End-to-end 3-minute project pitch + deep-dive whiteboard explanation!

---

## Estimated Realistic Timeline (Part-Time B.Tech Student)

| Block | Phases | Rough Effort |
|---|---|---|
| Foundations & Data | P1–P3 | ~1.5 weeks |
| Core Entities & Auth | P4–P6 | ~2 weeks |
| Core Engines (Showcase!) | P7–P9 | ~2.5 weeks |
| Lifecycle & Analytics | P10 | ~1.5 weeks |
| React UI | P11 | ~2 weeks |
| Integrations, Polish & Docs | P12–P14 | ~2 weeks |
| **Total** | **14 Phases** | **~11–12 weeks** *(paced for deep learning, not rushing!)* |

> **Remember:** Going slower and actually understanding *every* annotation, SQL lock, and design trade-off beats copying a giant AI-generated app in 2 days that falls apart on the first interview question.

