# 3. System Architecture

## 3.1 Architectural Style: Modular Monolith (Layered)

### What is a Modular Monolith?
A **Modular Monolith** is a **single deployable Spring Boot application** whose code is strictly organized into **independent business modules** (like `user`, `trip`, `matching`, `booking`), each with clean internal layers (`controller` → `service` → `repository`).

### Why NOT Microservices?
| Concern | Modular Monolith (Chosen) | Microservices (Rejected for V1) |
|---|---|---|
| Transactions | Single ACID DB transaction (`@Transactional`) for booking + capacity + load + event! | Needs Saga / Outbox / eventual consistency — huge complexity. |
| Development speed | Ideal for 1 student developer; easy refactoring and debugging. | High boilerplate (API gateways, Docker orchestration, tracing). |
| Network latency | In-memory Java method calls (nanoseconds). | HTTP/gRPC hops between services (milliseconds + partial failures). |
| Interview value | Clean SOLID, domain boundaries, real locking, testable design. | Over-engineered microservices without real scale is a red flag in interviews! |
| Future path | Modules can be extracted into services later if traffic justifies it. | Premature commitment. |

## 3.2 High-Level Context Diagram

```mermaid
flowchart TB
    subgraph Clients["Client Layer"]
        WEB["React Responsive Dashboard\n(Shipper / Truck Owner / Admin)"]
        POST["Postman / Swagger UI\n(Testing & Docs)"]
    end

    subgraph Backend["BackhaulX Spring Boot 3 Modular Monolith (Java 21)"]
        SEC["Spring Security + JWT Filter Chain"]
        MODS["Domain Modules\n(User, Truck, Trip, Load, Matching,\nPricing, Booking, Delivery, Rating, Analytics)"]
        INT["External Integration Adapters\n(RoutingPort, AiAssistantPort)"]
    end

    subgraph Data["Persistence Layer"]
        MYSQL[("MySQL 8\n(ACID, Row Locks, Check Constraints)")]
    end

    subgraph External["Optional External Services"]
        OSRM["OSRM / OpenStreetMap API\n(Road Distance & Route)"]
        GEMINI["Gemini API\n(Optional Text Helper Only)"]
    end

    WEB -->|HTTPS / REST + JSON| SEC
    POST -->|REST + JSON| SEC
    SEC --> MODS
    MODS --> MYSQL
    MODS --> INT
    INT -.->|Timeout + Haversine Fallback| OSRM
    INT -.->|Timeout + Non-authoritative| GEMINI
```

## 3.3 Internal Module Dependency Map

Good modular monoliths avoid circular dependencies (`A → B → A`). Here is our **acyclic** dependency direction:

```mermaid
flowchart TD
    COMMON["common / config / security"]
    USER["user"]
    TRUCK["truck"]
    TRIP["trip"]
    LOAD["load"]
    ROUTING["integration.routing"]
    PRICING["pricing"]
    MATCHING["matching"]
    BOOKING["booking"]
    DELIVERY["delivery"]
    RATING["rating"]
    ANALYTICS["analytics"]
    AI["integration.ai (optional)"]

    TRUCK --> USER
    TRIP --> TRUCK
    TRIP --> ROUTING
    LOAD --> USER
    LOAD --> ROUTING
    PRICING --> ROUTING
    PRICING --> TRIP
    PRICING --> LOAD
    MATCHING --> TRIP
    MATCHING --> LOAD
    MATCHING --> ROUTING
    MATCHING --> PRICING
    BOOKING --> TRIP
    BOOKING --> LOAD
    BOOKING --> PRICING
    DELIVERY --> BOOKING
    RATING --> BOOKING
    ANALYTICS --> TRIP
    ANALYTICS --> BOOKING
    AI --> MATCHING
    AI --> PRICING

    USER -.-> COMMON
    TRUCK -.-> COMMON
    TRIP -.-> COMMON
    LOAD -.-> COMMON
    BOOKING -.-> COMMON
```

> **Key Rule:** `matching` and `pricing` **never** modify `trips` or `loads` capacity. Only `booking` (specifically its `CapacityAllocationService`) mutates `reserved_weight_kg` and `reserved_volume_m3`. And `ai` is strictly read-only on top of `matching` and `pricing`.

## 3.4 Layered Request Lifecycle (Inside a Module)

```mermaid
sequenceDiagram
    participant C as Client (React)
    participant F as JwtAuthFilter
    participant CT as Controller
    participant S as Service (@Transactional)
    participant R as Repository (JPA)
    participant DB as MySQL 8

    C->>F: POST /api/v1/bookings (Bearer JWT)
    F->>F: Validate signature & expiry, set SecurityContext
    F->>CT: Forward authenticated request
    CT->>CT: @Valid DTO validation (400 if invalid)
    CT->>S: createBooking(userId, requestDto)
    S->>R: findByIdForUpdate(tripId) [PESSIMISTIC_WRITE]
    R->>DB: SELECT * FROM trips WHERE id = ? FOR UPDATE
    DB-->>R: Locked Trip row
    S->>S: Check ownership, rules, cargo compatibility, weight/volume
    S->>DB: Update Trip reserved capacity + Insert Booking/Items/Event
    S-->>CT: BookingResponseDto (never Entity!)
    CT-->>C: 201 Created + JSON
```

### Responsibilities of Each Layer
| Layer | Does | Does NOT Do |
|---|---|---|
| **Controller** | Maps HTTP routes, validates input (`@Valid`), extracts authenticated user, returns `ResponseEntity<DTO>`. | No business rules, no repository calls, no JPA entities in request/response. |
| **Service** | Enforces business rules, state transitions, ownership checks, orchestrates `@Transactional` workflows. | No HTTP status codes or `HttpServletRequest` handling. |
| **Repository** | Spring Data JPA queries, custom JPQL/native queries, lock annotations. | No business logic or formatting. |
| **Domain / Engine** (e.g., `matching`, `pricing`) | Pure, deterministic Java logic (easy to unit-test with zero Spring context!). | No side effects or DB writes inside pure calculators. |
| **DTO & Mapper** | Clean request/response contracts (Java 21 `record`s) preventing mass-assignment and lazy-loading bugs. | No business decisions. |

## 3.5 Planned Java Package Structure

```text
backend/src/main/java/com/backhaulx/
├── BackhaulXApplication.java
├── config/                  # SecurityConfig, OpenApiConfig, CorsConfig, ClockConfig, SchedulingConfig
├── common/
│   ├── dto/                 # ApiErrorResponse, PageResponse
│   ├── exception/           # GlobalExceptionHandler, BusinessRuleException, ResourceNotFoundException, ConflictException
│   ├── geo/                 # HaversineCalculator, GeoPoint record
│   └── cargo/               # CargoCategory enum, CargoCompatibilityMatrix
├── security/                # JwtService, JwtAuthenticationFilter, CustomUserDetailsService, SecurityUtils
├── user/                    # controller, service, repository, entity, dto
├── truck/                   # controller, service, repository, entity, dto
├── trip/                    # controller, service, repository, entity, dto
├── load/                    # controller, service, repository, entity, dto
├── pricing/
│   ├── controller/
│   ├── service/             # PricingService, HistoricalPricingService
│   ├── engine/              # PriceCalculator (pure Java), PricingProperties (@ConfigurationProperties)
│   └── dto/
├── matching/
│   ├── controller/
│   ├── service/             # MatchingService
│   ├── engine/              # MatchEligibilityFilter, MatchScorer, ScoringProperties
│   ├── repository/          # MatchResultRepository
│   ├── entity/              # MatchResult
│   └── dto/
├── booking/
│   ├── controller/
│   ├── service/             # BookingService, CapacityAllocationService, BookingExpirationScheduler
│   ├── repository/          # BookingRepository, BookingItemRepository, PaymentRecordRepository
│   ├── entity/              # Booking, BookingItem, PaymentRecord
│   └── dto/
├── delivery/
│   ├── controller/
│   ├── service/             # DeliveryService, OtpService
│   ├── repository/          # DeliveryEventRepository
│   ├── entity/              # DeliveryEvent, DeliveryOtp
│   └── dto/
├── rating/                  # controller, service, repository, entity, dto
├── analytics/               # controller, service, repository (read-only JPQL), dto
└── integration/
    ├── routing/             # RoutingPort (interface), OsrmRoutingAdapter, HaversineFallbackAdapter, RouteCacheEntity
    └── ai/                  # AiAssistantPort (interface), GeminiAssistantAdapter (optional, Phase 12)
```

> **Why Java 21 `record`s for DTOs?** Immutable by default, concise, auto-generated `equals`/`hashCode`/`toString`, and impossible for a controller to accidentally mutate mid-flight.

## 3.6 Key Architectural Decisions & Trade-offs

### Decision 1: Pessimistic Locking for Capacity Allocation
- **Problem:** Trip has 200 kg left. Farmer A (150 kg) and Farmer B (120 kg) hit `POST /bookings` simultaneously. Without locking, both read `available = 200`, both pass validation, and total reserved becomes 270 kg — **overbooking!**
- **Options:**
  1. *No lock:* Broken under concurrency.
  2. *Optimistic locking (`@Version`):* Great when conflicts are rare. Throws `OptimisticLockException` and requires retry logic. Works, but under a flash rush of bookings on a popular Delhi–Lucknow truck, retries add latency or user-visible 409 errors.
  3. **Pessimistic write lock (`SELECT ... FOR UPDATE`):** Chosen for V1. The database holds an exclusive row lock on *only that single `trips` row* for a few milliseconds inside `@Transactional`. The second transaction waits cleanly, sees the updated `reserved_weight_kg = 150`, sees only `50 kg` left, and rejects the 120 kg request deterministically with `409 Conflict`!
- **Deadlock Prevention Rule:** If a transaction ever locks multiple rows (e.g., `trips` and `load_requests`), **always acquire locks in a consistent order**: (1) `trips` row first, then (2) `load_requests` rows sorted by ascending `id`.
- **Bonus:** Keep `@Version` on `trips` and `bookings` too, so ordinary edits (like updating trip notes) cannot silently overwrite concurrent status changes.

### Decision 2: External Routing with DB Caching + Deterministic Fallback (No Redis)
- Calling OSRM over HTTP for every candidate during matching could take seconds and fail if OSRM is down or rate-limited.
- **Design:**
  - Create a `RoutingPort` interface (`RouteEstimate calculateRoute(GeoPoint from, GeoPoint to)`).
  - Cache results in a MySQL `route_cache` table keyed by rounded coordinates (e.g., 3 decimal places ≈ 111 m precision).
  - **Two-stage matching:** Stage 1 uses fast in-memory **Haversine** great-circle distance to pre-filter candidates; Stage 2 uses cached/OSRM road distance only for shortlisted candidates (or uses `Haversine × 1.28` road-circuity fallback if OSRM times out after 2–3 seconds!).
  - Result: **Fast, resilient, free, zero Redis needed.**

### Decision 3: Strict AI Containment Boundary (Gemini API)
- Gemini is great for **natural-language tasks**: explaining a match rejection in simple Hindi/English, summarizing a trip's utilization, or drafting a load description from messy text ("200 kilo aloo bhejna hai Lucknow se Delhi").
- Gemini is **bad and unsafe** for deterministic arithmetic, capacity enforcement, or authorization.
- Therefore: `GeminiAssistantAdapter` only formats/assists using structured outputs produced by our Java services. If Gemini is disabled, slow, or missing an API key, **100% of core BackhaulX works identically.**

### Decision 4: Scheduled Expiry Without Kafka/Job Queues
- For expiring stale `PENDING_APPROVAL` bookings (releasing reserved capacity after e.g. 2 hours), Spring's built-in `@Scheduled` task runs every 5 minutes, queries expired bookings in small batches, and delegates each one to `BookingService.expireBooking(id)` inside its own `@Transactional` method. Zero extra infrastructure needed.

### Decision 5: Avoiding Open-Session-in-View (`OSIV`)
- Set `spring.jpa.open-in-view=false` in `application.properties`.
- **Why?** OSIV keeps DB connections open during JSON serialization, hiding N+1 query bugs and exhausting the connection pool under load. Turning it off early teaches proper DTO projection and `JOIN FETCH` habits!

### Decision 6: Database Schema Migrations (Flyway — Recommended)
- Avoid `spring.jpa.hibernate.ddl-auto=update` for anything serious; it silently skips constraints and cannot safely evolve schemas.
- Recommend adding **Flyway** (`V1__init_schema.sql`, `V2__seed_data.sql`) so the exact MySQL DDL (including `CHECK` constraints and generated columns) is version-controlled in Git and reproducible everywhere.

## 3.7 Technical Risks & Mitigations

| Risk | Severity | Likelihood | Mitigation |
|---|---|---|---|
| **Capacity overbooking under concurrency** | Critical | High (if naive) | Pessimistic row lock (`FOR UPDATE`) on `trips` + MySQL `CHECK` constraint + automated multi-threaded integration test. |
| **Stale `Match` used at booking time** | High | Medium | Booking service always re-validates live trip capacity, cargo compatibility, and deadlines. |
| **OSRM public demo server rate-limits / downtime** | Medium | High | `route_cache` table in MySQL, 2.5s HTTP timeout, automatic `Haversine × 1.28` fallback, configurable base URL for self-hosted OSRM later. |
| **N+1 query problem on dashboards/matching** | Medium | Medium | Disable OSIV, use targeted `JOIN FETCH` / `@EntityGraph` / DTO projections, inspect Hibernate SQL logs in tests. |
| **Deadlocks when cancelling trips/bookings concurrently** | Medium | Low-Medium | Lock in fixed order: `trips` → `bookings` (asc id) → `load_requests` (asc id). Keep transactions short (no external HTTP calls inside DB locks!). |
| **External HTTP call inside `@Transactional`** | High | Medium | **Never call OSRM or Gemini inside a locked DB transaction.** Pre-compute route distances *before* opening the write transaction. |
| **Floating-point rounding drift** | Medium | High (if `double`) | Use `BigDecimal` consistently for kg, m³, km, and INR. |
| **OTP brute-force or leakage** | High | Low-Medium | Hashed OTP (`BCrypt` or HMAC-SHA256), `SecureRandom`, attempt limit (5), TTL, excluded from logs and owner responses. |
| **IDOR (User A reads User B's booking)** | Critical | High (if unchecked) | Verify `currentUserId` matches resource owner or `ADMIN` on every endpoint; never rely on hiding IDs in the UI. |
| **Scope creep / giant codebase** | High | High | Stick strictly to the 14 phases; finish V1 backend core before React polishing or Gemini extras. |

## 3.8 Configuration Externalization

All tunable parameters live in `application.yml` via `@ConfigurationProperties` (no magic numbers buried in Java code!):
- `backhaulx.jwt.secret`, `backhaulx.jwt.expiration-minutes`
- `backhaulx.booking.pending-approval-timeout-minutes=120`
- `backhaulx.booking.late-cancellation-hours=12`
- `backhaulx.matching.weights.*` (validated at startup to sum to `1.00`)
- `backhaulx.matching.global-max-deviation-km=100`
- `backhaulx.pricing.*` (base rate, per-kg-km rate, detour surcharge, etc.)
- `backhaulx.otp.length=6`, `ttl-hours=24`, `max-attempts=5`, `resend-cooldown-seconds=60`
- `backhaulx.routing.osrm-enabled=true`, `osrm-base-url`, `timeout-ms=2500`, `circuity-factor=1.28`
- `backhaulx.ai.gemini-enabled=false` (opt-in once API key is configured)

