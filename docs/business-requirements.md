# 2. Business Requirements

## 2.1 How to Read This Document

- **FR-xx** = Functional Requirement (what the system must do).
- **BR-xx** = Business Rule / Invariant (must *never* be violated).
- **SM-xx** = State Machine (allowed lifecycle transitions).
- **GAP-xx** = Missing/ambiguous rules discovered during analysis that we explicitly resolve for V1.

---

## 2.2 Functional Requirements by Module

### Module A — User Management
- **FR-A1:** Users can register as `SHIPPER` or `TRUCK_OWNER`. (`ADMIN` accounts cannot self-register; they are seeded or created by an existing admin.)
- **FR-A2:** Users authenticate with email/phone + password and receive a signed JWT access token.
- **FR-A3:** Users can view and update their own profile (name, phone, address, city, business/farm name).
- **FR-A4:** Admins can view users, verify truck owners, and suspend/reactivate accounts.

### Module B — Truck Management
- **FR-B1:** Truck owners can register one or more trucks with unique registration number, vehicle category (e.g., `MINI_TRUCK`, `LCV`, `OPEN_BODY`, `CLOSED_CONTAINER`, `REFRIGERATED`), max weight capacity (kg), optional max volume capacity (m³), allowed cargo categories, and availability status.
- **FR-B2:** Truck owners can edit truck details or deactivate a truck *only if* it has no active/in-progress trips with confirmed bookings.
- **FR-B3:** Admin can mark a truck as verified (optional gating rule — see GAP-01).

### Module C — Trip Management
- **FR-C1:** Truck owners can publish a trip for one of their `AVAILABLE` trucks with origin (name + lat/lng), destination (name + lat/lng), planned departure time, estimated arrival time, optional intermediate corridor waypoints, max allowed route deviation (km), and `is_return_trip` flag.
- **FR-C2:** At trip creation, `max_weight_kg` is **snapshotted** from the truck's current `max_weight_kg` (optionally reduced by the owner if the truck is already partially loaded from another channel!).
- **FR-C3:** The trip tracks `max_weight_kg`, `reserved_weight_kg`, and `available_weight_kg` (`max - reserved`).
- **FR-C4:** Owners can cancel a trip only if no bookings are `PICKED_UP` or `IN_TRANSIT`; cancelling a trip with `PENDING_APPROVAL` or `CONFIRMED` bookings must cancel those bookings, release capacity, and record cancellation events/reasons.

### Module D — Load Management *(Implemented in Phase 6)*
- **FR-D1:** Shippers (`SHIPPER`) can create load requests via `POST /api/v1/loads` with pickup & drop locations (name, address, lat/lng), product category (`CargoCategory`), description, weight (kg), optional dimensions (L × W × H in cm → computed volume m³; partial dimensions rejected) or explicit volume (m³), pickup deadline (future UTC), delivery deadline (`> pickup_deadline`), perishable flag, `max_transit_hours` (allowed only when perishable), and validated `special_handling` flags (`COLD_CHAIN`, `FRAGILE`, `KEEP_DRY`, `UPRIGHT`, `TEMPERATURE_SENSITIVE`, `HAZMAT_SEALED`).
- **FR-D2:** Shippers can edit (`PUT /api/v1/loads/{id}`) or cancel (`PATCH /api/v1/loads/{id}/cancel`, preserving row history) a `LoadRequest` only while it is in `OPEN` status with no active booking guard (`active_load_guard`). `ADMIN` can inspect and cancel eligible `OPEN` loads.
- **FR-D3:** `direct_distance_km` is computed server-side via `RoutingPort` (`HAVERSINE_FALLBACK` until Phase 12 OSRM). `estimated_dedicated_price` will be populated by the Pricing Engine in Phase 9.

### Module E — Intelligent Matching Engine
- **FR-E1:** Given a `LoadRequest`, find and rank compatible `Trip`s (shipper view).
- **FR-E2:** Given a `Trip`, find and rank compatible `LoadRequest`s (truck owner view).
- **FR-E3:** Every evaluation runs hard eligibility filters first, then deterministic weighted scoring (0–100 scale).
- **FR-E4:** Return overall score, individual factor scores, eligibility boolean, `MATCHED` / `REJECTED` status, and human-readable reasons for both acceptance and rejection.
- **FR-E5:** Persist match evaluations for auditability and fast dashboard retrieval, marking them with a timestamp and version/snapshot so stale matches can be refreshed.

### Module F — Capacity Allocation Engine
- **FR-F1:** Allow multiple independent bookings (and multiple `BookingItem`s per booking) on the same `Trip`.
- **FR-F2:** Reserve capacity atomically when a booking is requested or accepted (see GAP-02 for the exact reservation timing decision!).
- **FR-F3:** Release reserved capacity automatically when a booking is rejected, expired, or cancelled before pickup.
- **FR-F4:** Prevent negative capacity or exceeding `max_weight_kg` (and `max_volume_m3` when provided) under concurrent requests.

### Module G — Pricing Engine
- **FR-G1:** Calculate an explainable price estimate for any `(Trip, LoadRequest)` pair before booking.
- **FR-G2:** Break down base/distance charge, weight charge, detour surcharge, urgency factor, handling/perishable factor, and suggested min/recommended/max price range.
- **FR-G3:** Compare against historical completed bookings with similar distance band and product category (when sufficient data exists).
- **FR-G4:** Snapshot the agreed price and itemized breakdown onto the `Booking` / `BookingItem` at creation so future formula updates never alter past invoices/records.

### Module H — Booking & Delivery
- **FR-H1:** Shipper requests a booking on a compatible `Trip` with one or more of their `OPEN` `LoadRequest`s.
- **FR-H2:** Truck owner can **Accept** or **Reject** a `PENDING_APPROVAL` booking (with optional rejection reason).
- **FR-H3:** Truck owner marks each booking / item as **Picked Up** (`PICKED_UP`) and **In Transit** (`IN_TRANSIT`).
- **FR-H4:** At delivery, the system generates a **6-digit Delivery OTP** visible only to the shipper (or simulated SMS notification). The truck owner enters the OTP to verify delivery; only on valid OTP does status transition to `DELIVERED`.
- **FR-H5:** Every status change writes an immutable `DeliveryEvent` record (who, when, from/to status, optional remarks & location).
- **FR-H6:** Support cancellation with clear actor permissions and cutoff rules.
- **FR-H7:** Create a `PaymentRecord` linked to each confirmed booking (tracking `PENDING`, `PAID`, `REFUNDED`, `FAILED`).

### Module I — Ratings & Analytics
- **FR-I1:** After a booking reaches `DELIVERED`, the shipper can rate the truck owner and the truck owner can rate the shipper (1–5 stars + optional comment), once per direction per booking.
- **FR-I2:** Dashboards show completed trip history, average rating, truck weight utilization %, total kg transported, and estimated shipper cost savings.

---

## 2.3 Core Business Rules (Non-Negotiable Invariants)

| ID | Rule | Enforced Where |
|---|---|---|
| **BR-01** | `reserved_weight_kg >= 0` and `reserved_weight_kg <= max_weight_kg` at all times. | Service transaction + pessimistic lock + MySQL `CHECK` constraint. |
| **BR-02** | If volume is tracked, `reserved_volume_m3 >= 0` and `reserved_volume_m3 <= max_volume_m3`. | Service transaction + MySQL `CHECK` constraint. |
| **BR-03** | Incompatible cargo (e.g., `CHEMICALS`/`HAZARDOUS` with `FOOD`/`PRODUCE`, or `COLD_CHAIN` on non-refrigerated truck) must never share a trip or be matched. | Cargo Compatibility Matrix in Matching & Booking validation. |
| **BR-04** | Time feasibility: `trip.departure_time <= load.pickup_deadline`, `pickup_time <= delivery_deadline`, and estimated drop-off time `<= load.delivery_deadline`. | Matching & Booking validation. |
| **BR-05** | Total extra detour distance added by a load must not exceed `trip.max_deviation_km` (nor platform global cap). | Matching & Booking validation. |
| **BR-06** | Every booking creation, acceptance, rejection, and cancellation executes inside a database transaction (`@Transactional`). | Service layer. |
| **BR-07** | Concurrent booking requests for the same trip are serialized via row-level locking so over-allocation is impossible. | Repository (`PESSIMISTIC_WRITE`). |
| **BR-08** | Cancelling/rejecting a booking before pickup must release the exact reserved weight/volume **exactly once** (idempotent state guard). | Booking state machine + transaction. |
| **BR-09** | One `LoadRequest` cannot belong to more than one active (non-cancelled, non-rejected) `BookingItem`. | Service check + nullable unique/active-guard design (see DB doc). |
| **BR-10** | Gemini AI must **never** calculate match scores, compute authoritative prices, override constraints, or approve bookings. | Architecture boundary. |
| **BR-11** | Pricing estimates must always return an itemized factor breakdown and human-readable explanation. | Pricing Engine DTO contract. |
| **BR-12** | Users may only read/mutate resources they own (except `ADMIN` and intentionally public discovery fields like open trips). | Spring Security + Service ownership checks. |
| **BR-13** | Delivery OTPs are generated with `SecureRandom`, stored hashed (never plaintext), expire after a configurable TTL, and lock after max failed attempts. | Delivery OTP service. |
| **BR-14** | Users cannot rate themselves, cannot rate a booking that isn't `DELIVERED`, and cannot submit duplicate ratings for the same booking direction. | Rating service + DB unique constraint. |
| **BR-15** | Suspended users or inactive trucks cannot create new trips, loads, or bookings. | Auth & service validation. |

---

## 2.4 Missing Business Rules Found During Analysis (Proposed V1 Resolutions)

> **Mentor Note:** Spotting ambiguities *before* writing code is one of the highest-value habits of a senior engineer. These are the rules the initial prompt left implicit — please review and confirm whether you agree with the proposed defaults.

| ID | Unspecified Question / Gap | Why It Matters | Proposed V1 Default |
|---|---|---|---|
| **GAP-01** | Can an unverified truck or owner publish trips? | Prevents spam/fake trucks in production, but slows demo testing. | **Updated in Phase 5:** Default `backhaulx.truck.require-verified-for-trip=true` (blocks `PENDING`/`REJECTED` trucks from publishing trips until `ADMIN` verifies them; configurable via `REQUIRE_VERIFIED_TRUCK` env var). |
| **GAP-02** | **When is capacity reserved?** At booking *request* (`PENDING_APPROVAL`) or at owner *acceptance* (`CONFIRMED`)? | **Huge concurrency trade-off!** Reserving on *acceptance* lets 2 shippers request the same last 200 kg, and the owner picks one (better UX for owners, risk of disappointment). Reserving on *request* prevents over-subscribing, but a slow/idle owner locks capacity indefinitely. | **Reserve on `REQUEST` (`PENDING_APPROVAL`) with an expiration window (e.g., 2 hours)** — plus an owner can reject to release immediately. Guarantees every pending booking actually fits and teaches atomic reservation + expiration handling! (We'll note the alternative in interviews.) |
| **GAP-03** | Can one `LoadRequest` be **split** across two trucks (e.g., 1,500 kg → 1,000 kg + 500 kg)? | Splitting dramatically complicates matching, partial OTP delivery, and partial pricing. | **No in V1:** each `LoadRequest` is atomic (all-or-nothing on one trip). Document splitting as a V2 enhancement. |
| **GAP-04** | Can a truck owner already have cargo on the return trip before publishing on BackhaulX? | Real-world trucks might return 40% full from an offline client. | **Yes:** `Trip.max_weight_kg` represents the *platform-offered capacity* (`<= Truck.max_weight_kg`), not always 100% of the truck. |
| **GAP-05** | What is the **detour calculation** when a trip already has *multiple* existing pickups/drops? | Checking each load only against raw `(origin → dest)` ignores cumulative detour! | **V1:** Check load detour against `(trip origin → dest)` **AND** enforce a configurable per-trip max cumulative detour cap (sum of extra km of confirmed stops ≤ `max_deviation_km × 1.5`). Document full Vehicle Routing Problem (VRP) as future work. |
| **GAP-06** | **Cargo compatibility on shared trips** — what if Load A is `FERTILIZER`/`CHEMICALS` and Load B is `POTATOES`? | Checking only `Load ↔ Truck` misses `Load ↔ Load` contamination! | Check compatibility against **both** the truck's allowed categories **and** all existing active `BookingItem` categories already booked on that trip. |
| **GAP-07** | **Perishable shelf-life** — what if the truck arrives within deadline but transit takes 30 hours for produce lasting 18 hours? | Spoilage causes disputes and losses. | If `is_perishable = true`, require `estimated_transit_hours <= max_transit_hours` (when supplied) AND give higher urgency/scoring priority. |
| **GAP-08** | **Cancellation cutoff & penalty policy** | Shipper cancelling 5 min before departure wastes the owner's chance to re-sell capacity. | Allow free cancellation while `PENDING_APPROVAL` or > 12h before departure. Between 12h and pickup, allow cancellation flagged as `LATE_CANCELLATION` (records penalty note on `PaymentRecord`/analytics). **No self-service cancellation after `PICKED_UP`** — must contact `ADMIN`. |
| **GAP-09** | **No-show / Dispute / Truck breakdown** | Real-world logistics goes wrong. | Add `DISPUTED` / `FAILED_DELIVERY` statuses and allow `ADMIN` to transition stuck bookings with a mandatory audit remark. |
| **GAP-10** | **OTP abuse / lost OTP** | Brute-forcing a 6-digit OTP (1M possibilities) or locking out a genuine driver. | Max **5 attempts** per OTP, **24-hour** TTL from pickup/arrival-ready trigger, shipper can regenerate OTP (max 3 times, 60s cooldown), invalidating the previous hash. |
| **GAP-11** | **Location precision & privacy** | Showing a farmer's exact home address to unauthenticated or unrelated users leaks PII. | Public/discovery search returns **city / rounded coordinates** only. Full street address & contact phone are revealed only after booking is `CONFIRMED`. |
| **GAP-12** | **Time zones** | India uses `IST` (`UTC+05:30`), servers often run in `UTC`. Bugs happen on DST/date cutoffs. | Store all timestamps in **UTC** (`Instant` in Java, `DATETIME(6)` in MySQL), return ISO-8601 UTC strings, and convert to user's timezone (`Asia/Kolkata`) on the React frontend. |
| **GAP-13** | **Units & rounding** | Floating-point `double` causes rounding errors (`0.1 + 0.2 != 0.3`) in weight and money! | Use **`BigDecimal`** everywhere for money (INR, scale 2), weight (kg, scale 2), volume (m³, scale 3), and distances (km, scale 2). Never use `float`/`double` for currency or capacity! |
| **GAP-14** | **Stale matches & booking validation** | A shipper runs matching at 10:00 AM (500 kg free), waits until 10:30 AM (now 100 kg free), and clicks "Book" using an old `matchId`. | **Never trust a stored `Match` row blindly!** Always re-validate capacity, compatibility, deadlines, and trip status inside the booking transaction. |
| **GAP-15** | **Partial acceptance of a multi-item booking** | What if a booking has 2 items and the owner wants only 1? | **V1:** Accept/reject is **all-or-nothing per `Booking`**. If the owner wants only one item, they reject with a reason and the shipper re-requests that item. (Simple, atomic, zero ambiguity.) |
| **GAP-16** | **Payment lifecycle in V1** | No real gateway exists in a student project, yet `PaymentRecord` is in the schema. | Mark payments as `PENDING` upon `CONFIRMED` booking; allow shipper/owner/admin (clearly flagged as simulated/manual method like `UPI_MANUAL`, `CASH`, `MOCK`) to record settlement after `DELIVERED`. |

---

## 2.5 Entity State Machines

Clear state machines prevent impossible states (like delivering a cancelled booking).

### Trip Lifecycle
```mermaid
stateDiagram-v2
    [*] --> SCHEDULED
    SCHEDULED --> PARTIALLY_BOOKED: first booking reserved
    PARTIALLY_BOOKED --> FULLY_BOOKED: available_weight == 0
    FULLY_BOOKED --> PARTIALLY_BOOKED: booking cancelled/rejected
    PARTIALLY_BOOKED --> SCHEDULED: last booking cancelled/rejected
    SCHEDULED --> IN_PROGRESS: departure (no cargo - rare)
    PARTIALLY_BOOKED --> IN_PROGRESS: departure
    FULLY_BOOKED --> IN_PROGRESS: departure
    IN_PROGRESS --> COMPLETED: all active bookings delivered/closed
    SCHEDULED --> CANCELLED: owner/admin cancels
    PARTIALLY_BOOKED --> CANCELLED: owner/admin cancels (cascades bookings)
    FULLY_BOOKED --> CANCELLED: owner/admin cancels (cascades bookings)
```

### LoadRequest Lifecycle
```mermaid
stateDiagram-v2
    [*] --> OPEN
    OPEN --> RESERVED: included in active Booking
    RESERVED --> OPEN: booking rejected/expired/cancelled
    RESERVED --> ASSIGNED: booking CONFIRMED
    ASSIGNED --> OPEN: booking cancelled before pickup
    ASSIGNED --> IN_TRANSIT: booking PICKED_UP
    IN_TRANSIT --> DELIVERED: OTP verified
    OPEN --> CANCELLED: shipper cancels
    OPEN --> EXPIRED: pickup deadline passed
```

### Booking Lifecycle
```mermaid
stateDiagram-v2
    [*] --> PENDING_APPROVAL: shipper requests (capacity reserved!)
    PENDING_APPROVAL --> CONFIRMED: owner accepts
    PENDING_APPROVAL --> REJECTED: owner rejects (capacity released)
    PENDING_APPROVAL --> EXPIRED: timeout (capacity released)
    PENDING_APPROVAL --> CANCELLED: shipper cancels (capacity released)
    CONFIRMED --> PICKED_UP: owner confirms pickup (OTP generated)
    CONFIRMED --> CANCELLED: shipper/owner/admin cancels before pickup (capacity released)
    PICKED_UP --> IN_TRANSIT: journey underway
    IN_TRANSIT --> DELIVERED: valid OTP entered
    PICKED_UP --> DISPUTED: issue reported
    IN_TRANSIT --> DISPUTED: issue reported
    DISPUTED --> DELIVERED: admin resolves
    DISPUTED --> CANCELLED: admin cancels (no auto-release unless not loaded)
```

> **Note on `CANCELLED` from `DISPUTED`:** Capacity release is only safe if the goods are no longer physically on the truck, so `ADMIN` must explicitly decide.

