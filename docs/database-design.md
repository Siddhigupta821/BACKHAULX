# 4. Database Design (MySQL 8)

## 4.1 Design Principles Used

1. **Third Normal Form (3NF):** Avoid repeating truck registration numbers, user names, or emails across `bookings` and `trips`. Foreign keys point to authoritative rows.
2. **Intentional Snapshotting (Controlled Denormalization):** Historical financial and agreement records *should* snapshot values that change over time — e.g., `bookings.total_price_inr`, `booking_items.agreed_price_inr`, `trips.max_weight_kg` (at trip creation), and `match_results` factor scores. That is **not** bad normalization; it preserves historical truth!
3. **Database-Enforced Integrity:** Application validation can have bugs; MySQL `FOREIGN KEY`, `UNIQUE`, `NOT NULL`, and `CHECK` constraints act as the **last line of defense**.
4. **Generated Column for Available Capacity:** Instead of storing both `reserved_weight_kg` *and* a manually updated `available_weight_kg` (which could drift out of sync!), MySQL 8 supports `STORED` generated columns:
   ```sql
   available_weight_kg DECIMAL(10,2)
     GENERATED ALWAYS AS (max_weight_kg - reserved_weight_kg) STORED
   ```
   This guarantees `max - reserved == available` **mathematically at the database level**, while still allowing fast `WHERE available_weight_kg >= ?` queries and indexes!
5. **Exact Types:** `DECIMAL` for weights, volumes, distances, and currency (never `FLOAT`/`DOUBLE`). `DECIMAL(9,6)` for latitude/longitude. `DATETIME(6)` stored in UTC. `BIGINT AUTO_INCREMENT` primary keys (simple, fast B-tree clustering in InnoDB).

---

## 4.2 Entity-Relationship (ER) Diagram

```mermaid
erDiagram
    USERS ||--o{ TRUCKS : "owns (TRUCK_OWNER)"
    USERS ||--o{ LOAD_REQUESTS : "posts (SHIPPER)"
    USERS ||--o{ BOOKINGS : "requests (SHIPPER)"
    USERS ||--o{ DELIVERY_EVENTS : "triggers (actor)"
    USERS ||--o{ RATINGS : "gives (rater)"
    USERS ||--o{ RATINGS : "receives (ratee)"

    TRUCKS ||--o{ TRIPS : "executes"

    TRIPS ||--o{ MATCH_RESULTS : "evaluated in"
    LOAD_REQUESTS ||--o{ MATCH_RESULTS : "evaluated in"

    TRIPS ||--o{ BOOKINGS : "carries"
    BOOKINGS ||--|{ BOOKING_ITEMS : "contains"
    LOAD_REQUESTS ||--o{ BOOKING_ITEMS : "assigned via (max 1 active)"

    BOOKINGS ||--o{ DELIVERY_EVENTS : "logs"
    BOOKINGS ||--o| DELIVERY_OTPS : "verified by"
    BOOKINGS ||--o{ PAYMENT_RECORDS : "settled by"
    BOOKINGS ||--o{ RATINGS : "reviewed via"

    USERS {
        bigint id PK
        varchar full_name
        varchar email UK
        varchar phone UK
        varchar password_hash
        varchar role "SHIPPER | TRUCK_OWNER | ADMIN"
        varchar shipper_type "FARMER | BUSINESS | SHOPKEEPER"
        varchar status "ACTIVE | SUSPENDED"
        varchar city
        decimal avg_rating
        datetime created_at
    }

    TRUCKS {
        bigint id PK
        bigint owner_id FK
        varchar registration_number UK
        varchar vehicle_category
        decimal max_weight_kg
        decimal max_volume_m3
        varchar allowed_cargo_categories
        varchar verification_status
        varchar availability_status
        datetime created_at
    }

    TRIPS {
        bigint id PK
        bigint truck_id FK
        varchar origin_name
        decimal origin_lat
        decimal origin_lng
        varchar destination_name
        decimal destination_lat
        decimal destination_lng
        decimal base_distance_km
        decimal max_deviation_km
        decimal cumulative_detour_km
        decimal max_weight_kg
        decimal reserved_weight_kg
        decimal available_weight_kg "GENERATED"
        decimal max_volume_m3
        decimal reserved_volume_m3
        decimal available_volume_m3 "GENERATED"
        datetime departure_time
        datetime estimated_arrival_time
        boolean is_return_trip
        varchar status
        bigint version "Optimistic lock"
    }

    LOAD_REQUESTS {
        bigint id PK
        bigint shipper_id FK
        varchar pickup_name
        decimal pickup_lat
        decimal pickup_lng
        varchar drop_name
        decimal drop_lat
        decimal drop_lng
        varchar product_category
        decimal weight_kg
        decimal volume_m3
        boolean is_perishable
        int max_transit_hours
        varchar special_handling
        datetime pickup_deadline
        datetime delivery_deadline
        decimal estimated_dedicated_price_inr
        varchar status
        bigint version
    }

    MATCH_RESULTS {
        bigint id PK
        bigint trip_id FK
        bigint load_request_id FK
        boolean eligible
        decimal total_score
        json factor_scores_json
        json reasons_json
        decimal estimated_detour_km
        decimal estimated_price_inr
        datetime evaluated_at
    }

    BOOKINGS {
        bigint id PK
        varchar booking_code UK
        bigint trip_id FK
        bigint shipper_id FK
        varchar status
        decimal total_weight_kg
        decimal total_volume_m3
        decimal total_price_inr
        decimal total_estimated_savings_inr
        datetime approval_expires_at
        datetime confirmed_at
        datetime cancelled_at
        varchar cancellation_reason
        bigint version
    }

    BOOKING_ITEMS {
        bigint id PK
        bigint booking_id FK
        bigint load_request_id FK
        bigint active_load_guard "UK when active, NULL otherwise"
        decimal weight_kg_snapshot
        decimal volume_m3_snapshot
        decimal agreed_price_inr
        json price_breakdown_json
        decimal detour_km_snapshot
        varchar status
    }

    DELIVERY_EVENTS {
        bigint id PK
        bigint booking_id FK
        varchar event_type
        varchar from_status
        varchar to_status
        bigint actor_user_id FK
        decimal event_lat
        decimal event_lng
        varchar remarks
        datetime created_at
    }

    DELIVERY_OTPS {
        bigint id PK
        bigint booking_id FK, UK
        varchar otp_hash
        int attempt_count
        int max_attempts
        int resend_count
        datetime last_sent_at
        datetime expires_at
        datetime verified_at
    }

    PAYMENT_RECORDS {
        bigint id PK
        bigint booking_id FK
        decimal amount_inr
        varchar payment_method
        varchar status
        varchar transaction_ref
        varchar notes
        datetime paid_at
        datetime created_at
    }

    RATINGS {
        bigint id PK
        bigint booking_id FK
        bigint rater_user_id FK
        bigint ratee_user_id FK
        tinyint score
        varchar comment
        datetime created_at
    }
```

> **Note on `ROUTE_CACHE`:** An auxiliary table (not shown in the core domain diagram above) caches OSRM distances keyed by rounded `(from_lat, from_lng, to_lat, to_lng)` so repeated matching queries avoid external API calls.

---

## 4.3 Relationship Explanations (For Interviews!)

| Relationship | Cardinality | Explanation |
|---|---|---|
| `users → trucks` | `1 : N` | One truck owner can manage a fleet of multiple trucks. Each truck has exactly one owner. |
| `trucks → trips` | `1 : N` | One truck executes many trips over time (e.g., Delhi→Lucknow on Mon, Lucknow→Delhi on Tue). |
| `users → load_requests` | `1 : N` | One shipper (farmer/shopkeeper) can post multiple shipment requests. |
| `trips ↔ load_requests` via `match_results` | `M : N` | A trip can be evaluated against many loads, and a load against many trips. `match_results` stores the score snapshot and explanation. |
| `trips → bookings` | `1 : N` | **Shared truck!** One trip holds multiple independent bookings from different (or the same) shippers. |
| `users → bookings` | `1 : N` | One shipper can place multiple bookings across trips. |
| `bookings → booking_items` | `1 : N` | **Multi-item booking!** One booking bundles 1 or more `LoadRequest`s from that shipper onto that trip. |
| `load_requests → booking_items` | `1 : 0..1` active (history `1 : N`) | If Booking #1 is cancelled/rejected, the same `LoadRequest` can be re-booked in Booking #2. The `active_load_guard` unique column (equal to `load_request_id` while active, `NULL` once cancelled/rejected) guarantees in MySQL that **two active bookings can never claim the same load!** *(MySQL `UNIQUE` allows multiple `NULL`s!)* |
| `bookings → delivery_events` | `1 : N` | Append-only audit log of every state change (created, confirmed, picked up, delivered, cancelled, disputed). |
| `bookings → delivery_otps` | `1 : 0..1` | Active OTP record for delivery verification, created when the booking is picked up. |
| `bookings → payment_records` | `1 : N` | Supports a booking having an initial payment plus potential refund or adjustment records without overwriting history. |
| `bookings → ratings` | `1 : 0..2` | At most 1 rating from shipper→owner and 1 from owner→shipper, enforced by `UNIQUE(booking_id, rater_user_id)`. |

### Why Capacity Distinguishes 3 Numbers
On the `trips` table:
1. **`max_weight_kg`** — Total cargo capacity offered on this trip (snapshot `<= trucks.max_weight_kg`). Never changes once bookings exist.
2. **`reserved_weight_kg`** — Sum of weights of all active (`PENDING_APPROVAL`, `CONFIRMED`, `PICKED_UP`, `IN_TRANSIT`, `DISPUTED`) `booking_items` on this trip. Incremented on reservation, decremented on release.
3. **`available_weight_kg`** — Generated column `max_weight_kg - reserved_weight_kg`. Always exact, never drifts!

And on `trucks`, `trucks.max_weight_kg` is the **physical rated capacity** of the vehicle, whereas `trips.max_weight_kg` is the **available capacity offered for that specific journey** (handles the case where the truck is partially loaded offline before listing its return trip!).

---

## 4.4 Draft MySQL 8 DDL (Reference Schema — Not Applied Yet)

```sql
CREATE TABLE users (
    id              BIGINT AUTO_INCREMENT PRIMARY KEY,
    full_name       VARCHAR(120) NOT NULL,
    email           VARCHAR(160) NOT NULL,
    phone           VARCHAR(20)  NOT NULL,
    password_hash   VARCHAR(255) NOT NULL,
    role            ENUM('SHIPPER', 'TRUCK_OWNER', 'ADMIN') NOT NULL,
    shipper_type    ENUM('FARMER', 'BUSINESS', 'SHOPKEEPER') NULL,
    business_name   VARCHAR(160) NULL,
    city            VARCHAR(100) NULL,
    address         VARCHAR(300) NULL,
    status          ENUM('ACTIVE', 'SUSPENDED') NOT NULL DEFAULT 'ACTIVE',
    avg_rating      DECIMAL(3,2) NOT NULL DEFAULT 0.00,
    rating_count    INT NOT NULL DEFAULT 0,
    created_at      DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at      DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    UNIQUE KEY uk_users_email (email),
    UNIQUE KEY uk_users_phone (phone),
    CONSTRAINT chk_users_rating CHECK (avg_rating >= 0.00 AND avg_rating <= 5.00)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE trucks (
    id                       BIGINT AUTO_INCREMENT PRIMARY KEY,
    owner_id                 BIGINT NOT NULL,
    registration_number      VARCHAR(32) NOT NULL,
    vehicle_category         ENUM('MINI_TRUCK', 'LCV', 'OPEN_BODY', 'CLOSED_CONTAINER', 'REFRIGERATED') NOT NULL,
    max_weight_kg            DECIMAL(10,2) NOT NULL,
    max_volume_m3            DECIMAL(8,3) NULL,
    allowed_cargo_categories VARCHAR(300) NOT NULL COMMENT 'Comma-separated CargoCategory values',
    verification_status      ENUM('PENDING', 'VERIFIED', 'REJECTED') NOT NULL DEFAULT 'PENDING',
    availability_status      ENUM('AVAILABLE', 'IN_MAINTENANCE', 'INACTIVE') NOT NULL DEFAULT 'AVAILABLE',
    created_at               DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at               DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    UNIQUE KEY uk_trucks_reg_no (registration_number),
    KEY idx_trucks_owner (owner_id),
    CONSTRAINT fk_trucks_owner FOREIGN KEY (owner_id) REFERENCES users(id),
    CONSTRAINT chk_trucks_max_weight CHECK (max_weight_kg > 0),
    CONSTRAINT chk_trucks_max_volume CHECK (max_volume_m3 IS NULL OR max_volume_m3 > 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE trips (
    id                      BIGINT AUTO_INCREMENT PRIMARY KEY,
    truck_id                BIGINT NOT NULL,
    origin_name             VARCHAR(120) NOT NULL,
    origin_lat              DECIMAL(9,6) NOT NULL,
    origin_lng              DECIMAL(9,6) NOT NULL,
    destination_name        VARCHAR(120) NOT NULL,
    destination_lat         DECIMAL(9,6) NOT NULL,
    destination_lng         DECIMAL(9,6) NOT NULL,
    base_distance_km        DECIMAL(8,2) NOT NULL,
    max_deviation_km        DECIMAL(8,2) NOT NULL,
    cumulative_detour_km    DECIMAL(8,2) NOT NULL DEFAULT 0.00,
    max_weight_kg           DECIMAL(10,2) NOT NULL,
    reserved_weight_kg      DECIMAL(10,2) NOT NULL DEFAULT 0.00,
    available_weight_kg     DECIMAL(10,2) GENERATED ALWAYS AS (max_weight_kg - reserved_weight_kg) STORED,
    max_volume_m3           DECIMAL(8,3) NULL,
    reserved_volume_m3      DECIMAL(8,3) NOT NULL DEFAULT 0.000,
    available_volume_m3     DECIMAL(8,3) GENERATED ALWAYS AS (
                                CASE WHEN max_volume_m3 IS NULL THEN NULL ELSE max_volume_m3 - reserved_volume_m3 END
                            ) STORED,
    departure_time          DATETIME(6) NOT NULL,
    estimated_arrival_time  DATETIME(6) NOT NULL,
    is_return_trip          BOOLEAN NOT NULL DEFAULT TRUE,
    notes                   VARCHAR(500) NULL,
    status                  ENUM('SCHEDULED', 'PARTIALLY_BOOKED', 'FULLY_BOOKED', 'IN_PROGRESS', 'COMPLETED', 'CANCELLED') NOT NULL DEFAULT 'SCHEDULED',
    version                 BIGINT NOT NULL DEFAULT 0,
    created_at              DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at              DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    KEY idx_trips_truck (truck_id),
    KEY idx_trips_search (status, departure_time, available_weight_kg),
    KEY idx_trips_origin_dest (origin_name, destination_name),
    CONSTRAINT fk_trips_truck FOREIGN KEY (truck_id) REFERENCES trucks(id),
    CONSTRAINT chk_trips_weight_bounds CHECK (max_weight_kg > 0 AND reserved_weight_kg >= 0 AND reserved_weight_kg <= max_weight_kg),
    CONSTRAINT chk_trips_volume_bounds CHECK (max_volume_m3 IS NULL OR (reserved_volume_m3 >= 0 AND reserved_volume_m3 <= max_volume_m3)),
    CONSTRAINT chk_trips_times CHECK (estimated_arrival_time > departure_time),
    CONSTRAINT chk_trips_distances CHECK (base_distance_km > 0 AND max_deviation_km >= 0 AND cumulative_detour_km >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE load_requests (
    id                            BIGINT AUTO_INCREMENT PRIMARY KEY,
    shipper_id                    BIGINT NOT NULL,
    title                         VARCHAR(160) NOT NULL,
    pickup_name                   VARCHAR(120) NOT NULL,
    pickup_address                VARCHAR(300) NOT NULL,
    pickup_lat                    DECIMAL(9,6) NOT NULL,
    pickup_lng                    DECIMAL(9,6) NOT NULL,
    drop_name                     VARCHAR(120) NOT NULL,
    drop_address                  VARCHAR(300) NOT NULL,
    drop_lat                      DECIMAL(9,6) NOT NULL,
    drop_lng                      DECIMAL(9,6) NOT NULL,
    direct_distance_km            DECIMAL(8,2) NOT NULL,
    product_category              ENUM('GRAINS', 'VEGETABLES', 'FRUITS', 'DAIRY', 'PACKAGED_FOOD', 'TEXTILES', 'ELECTRONICS', 'FURNITURE', 'HARDWARE', 'CHEMICALS', 'OTHER') NOT NULL,
    description                   VARCHAR(500) NULL,
    weight_kg                     DECIMAL(10,2) NOT NULL,
    length_cm                     DECIMAL(8,2) NULL,
    width_cm                      DECIMAL(8,2) NULL,
    height_cm                     DECIMAL(8,2) NULL,
    volume_m3                     DECIMAL(8,3) NULL,
    is_perishable                 BOOLEAN NOT NULL DEFAULT FALSE,
    max_transit_hours             INT NULL,
    special_handling              VARCHAR(150) NULL COMMENT 'e.g. COLD_CHAIN,FRAGILE,KEEP_DRY',
    pickup_deadline               DATETIME(6) NOT NULL,
    delivery_deadline             DATETIME(6) NOT NULL,
    estimated_dedicated_price_inr DECIMAL(10,2) NULL,
    status                        ENUM('OPEN', 'RESERVED', 'ASSIGNED', 'IN_TRANSIT', 'DELIVERED', 'CANCELLED', 'EXPIRED') NOT NULL DEFAULT 'OPEN',
    version                       BIGINT NOT NULL DEFAULT 0,
    created_at                    DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at                    DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    KEY idx_loads_shipper (shipper_id, status),
    KEY idx_loads_match (status, pickup_deadline, weight_kg),
    KEY idx_loads_perishable (status, is_perishable, delivery_deadline),
    CONSTRAINT fk_loads_shipper FOREIGN KEY (shipper_id) REFERENCES users(id),
    CONSTRAINT chk_loads_weight CHECK (weight_kg > 0),
    CONSTRAINT chk_loads_volume CHECK (volume_m3 IS NULL OR volume_m3 > 0),
    CONSTRAINT chk_loads_deadlines CHECK (delivery_deadline > pickup_deadline),
    CONSTRAINT chk_loads_transit CHECK (max_transit_hours IS NULL OR max_transit_hours > 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE match_results (
    id                  BIGINT AUTO_INCREMENT PRIMARY KEY,
    trip_id             BIGINT NOT NULL,
    load_request_id     BIGINT NOT NULL,
    eligible            BOOLEAN NOT NULL,
    total_score         DECIMAL(5,2) NOT NULL,
    factor_scores_json  JSON NOT NULL,
    reasons_json        JSON NOT NULL,
    estimated_detour_km DECIMAL(8,2) NULL,
    estimated_price_inr DECIMAL(10,2) NULL,
    algorithm_version   VARCHAR(20) NOT NULL DEFAULT 'v1.0',
    evaluated_at        DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    UNIQUE KEY uk_match_trip_load (trip_id, load_request_id),
    KEY idx_match_trip_score (trip_id, eligible, total_score DESC),
    KEY idx_match_load_score (load_request_id, eligible, total_score DESC),
    CONSTRAINT fk_match_trip FOREIGN KEY (trip_id) REFERENCES trips(id),
    CONSTRAINT fk_match_load FOREIGN KEY (load_request_id) REFERENCES load_requests(id),
    CONSTRAINT chk_match_score CHECK (total_score >= 0.00 AND total_score <= 100.00)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE bookings (
    id                          BIGINT AUTO_INCREMENT PRIMARY KEY,
    booking_code                VARCHAR(32) NOT NULL,
    trip_id                     BIGINT NOT NULL,
    shipper_id                  BIGINT NOT NULL,
    status                      ENUM('PENDING_APPROVAL', 'CONFIRMED', 'REJECTED', 'EXPIRED', 'PICKED_UP', 'IN_TRANSIT', 'DELIVERED', 'CANCELLED', 'DISPUTED') NOT NULL,
    total_weight_kg             DECIMAL(10,2) NOT NULL,
    total_volume_m3             DECIMAL(8,3) NOT NULL DEFAULT 0.000,
    total_price_inr             DECIMAL(10,2) NOT NULL,
    total_estimated_savings_inr DECIMAL(10,2) NOT NULL DEFAULT 0.00,
    late_cancellation           BOOLEAN NOT NULL DEFAULT FALSE,
    cancellation_reason         VARCHAR(400) NULL,
    approval_expires_at         DATETIME(6) NULL,
    confirmed_at                DATETIME(6) NULL,
    picked_up_at                DATETIME(6) NULL,
    delivered_at                DATETIME(6) NULL,
    cancelled_at                DATETIME(6) NULL,
    version                     BIGINT NOT NULL DEFAULT 0,
    created_at                  DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at                  DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    UNIQUE KEY uk_bookings_code (booking_code),
    KEY idx_bookings_trip_status (trip_id, status),
    KEY idx_bookings_shipper_status (shipper_id, status),
    KEY idx_bookings_expiry (status, approval_expires_at),
    CONSTRAINT fk_bookings_trip FOREIGN KEY (trip_id) REFERENCES trips(id),
    CONSTRAINT fk_bookings_shipper FOREIGN KEY (shipper_id) REFERENCES users(id),
    CONSTRAINT chk_bookings_weight CHECK (total_weight_kg > 0),
    CONSTRAINT chk_bookings_price CHECK (total_price_inr >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE booking_items (
    id                   BIGINT AUTO_INCREMENT PRIMARY KEY,
    booking_id           BIGINT NOT NULL,
    load_request_id      BIGINT NOT NULL,
    active_load_guard    BIGINT NULL COMMENT 'Set to load_request_id when active; NULL when released/cancelled',
    weight_kg_snapshot   DECIMAL(10,2) NOT NULL,
    volume_m3_snapshot   DECIMAL(8,3) NULL,
    product_category_snap VARCHAR(40) NOT NULL,
    agreed_price_inr     DECIMAL(10,2) NOT NULL,
    price_breakdown_json JSON NOT NULL,
    detour_km_snapshot   DECIMAL(8,2) NOT NULL DEFAULT 0.00,
    status               ENUM('ACTIVE', 'RELEASED', 'DELIVERED') NOT NULL DEFAULT 'ACTIVE',
    created_at           DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    UNIQUE KEY uk_booking_item_pair (booking_id, load_request_id),
    UNIQUE KEY uk_booking_item_active_load (active_load_guard),
    KEY idx_booking_items_load (load_request_id),
    CONSTRAINT fk_bitem_booking FOREIGN KEY (booking_id) REFERENCES bookings(id),
    CONSTRAINT fk_bitem_load FOREIGN KEY (load_request_id) REFERENCES load_requests(id),
    CONSTRAINT chk_bitem_weight CHECK (weight_kg_snapshot > 0),
    CONSTRAINT chk_bitem_price CHECK (agreed_price_inr >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE delivery_events (
    id            BIGINT AUTO_INCREMENT PRIMARY KEY,
    booking_id    BIGINT NOT NULL,
    event_type    VARCHAR(50) NOT NULL,
    from_status   VARCHAR(30) NULL,
    to_status     VARCHAR(30) NOT NULL,
    actor_user_id BIGINT NULL COMMENT 'NULL for system scheduler events',
    event_lat     DECIMAL(9,6) NULL,
    event_lng     DECIMAL(9,6) NULL,
    remarks       VARCHAR(500) NULL,
    created_at    DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    KEY idx_delivery_events_booking (booking_id, created_at),
    CONSTRAINT fk_devents_booking FOREIGN KEY (booking_id) REFERENCES bookings(id),
    CONSTRAINT fk_devents_actor FOREIGN KEY (actor_user_id) REFERENCES users(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE delivery_otps (
    id            BIGINT AUTO_INCREMENT PRIMARY KEY,
    booking_id    BIGINT NOT NULL,
    otp_hash      VARCHAR(255) NOT NULL,
    attempt_count INT NOT NULL DEFAULT 0,
    max_attempts  INT NOT NULL DEFAULT 5,
    resend_count  INT NOT NULL DEFAULT 0,
    last_sent_at  DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    expires_at    DATETIME(6) NOT NULL,
    verified_at   DATETIME(6) NULL,
    UNIQUE KEY uk_delivery_otp_booking (booking_id),
    CONSTRAINT fk_dotp_booking FOREIGN KEY (booking_id) REFERENCES bookings(id),
    CONSTRAINT chk_dotp_attempts CHECK (attempt_count >= 0 AND attempt_count <= max_attempts)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE payment_records (
    id              BIGINT AUTO_INCREMENT PRIMARY KEY,
    booking_id      BIGINT NOT NULL,
    amount_inr      DECIMAL(10,2) NOT NULL,
    payment_method  ENUM('UPI_MANUAL', 'CASH', 'BANK_TRANSFER', 'MOCK_GATEWAY') NOT NULL,
    status          ENUM('PENDING', 'PAID', 'REFUNDED', 'FAILED') NOT NULL DEFAULT 'PENDING',
    transaction_ref VARCHAR(100) NULL,
    notes           VARCHAR(300) NULL,
    paid_at         DATETIME(6) NULL,
    created_at      DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    KEY idx_payments_booking (booking_id),
    CONSTRAINT fk_payments_booking FOREIGN KEY (booking_id) REFERENCES bookings(id),
    CONSTRAINT chk_payments_amount CHECK (amount_inr >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE ratings (
    id            BIGINT AUTO_INCREMENT PRIMARY KEY,
    booking_id    BIGINT NOT NULL,
    rater_user_id BIGINT NOT NULL,
    ratee_user_id BIGINT NOT NULL,
    score         TINYINT NOT NULL,
    comment       VARCHAR(500) NULL,
    created_at    DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    UNIQUE KEY uk_rating_booking_rater (booking_id, rater_user_id),
    KEY idx_ratings_ratee (ratee_user_id),
    CONSTRAINT fk_ratings_booking FOREIGN KEY (booking_id) REFERENCES bookings(id),
    CONSTRAINT fk_ratings_rater FOREIGN KEY (rater_user_id) REFERENCES users(id),
    CONSTRAINT fk_ratings_ratee FOREIGN KEY (ratee_user_id) REFERENCES users(id),
    CONSTRAINT chk_ratings_score CHECK (score BETWEEN 1 AND 5),
    CONSTRAINT chk_ratings_no_self CHECK (rater_user_id <> ratee_user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE route_cache (
    id            BIGINT AUTO_INCREMENT PRIMARY KEY,
    from_lat_r    DECIMAL(6,3) NOT NULL,
    from_lng_r    DECIMAL(6,3) NOT NULL,
    to_lat_r      DECIMAL(6,3) NOT NULL,
    to_lng_r      DECIMAL(6,3) NOT NULL,
    distance_km   DECIMAL(8,2) NOT NULL,
    duration_min  INT NOT NULL,
    source        ENUM('OSRM', 'HAVERSINE_FALLBACK') NOT NULL,
    fetched_at    DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    UNIQUE KEY uk_route_cache_coords (from_lat_r, from_lng_r, to_lat_r, to_lng_r)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
```

## 4.5 Indexing Strategy Explained

- **Composite index column order matters!** (Leftmost prefix rule in MySQL B-tree indexes.)
  - `idx_trips_search (status, departure_time, available_weight_kg)` speeds up queries like *"Find `SCHEDULED`/`PARTIALLY_BOOKED` trips departing between T1 and T2 with at least 200 kg free."* Putting equality (`status`) first, then range columns follows the B-tree sweet spot.
  - `idx_bookings_expiry (status, approval_expires_at)` makes the 5-minute expiration scheduler scan *only* expired `PENDING_APPROVAL` rows instead of doing a full table scan.
  - `idx_delivery_events_booking (booking_id, created_at)` retrieves a booking's timeline already sorted chronologically.
- **Additional Indexes Added in `V3__add_performance_indexes.sql`:**
  - `idx_trucks_verification (verification_status, availability_status)` on `trucks` — speeds up admin verification and available-fleet queries.
  - `idx_loads_route (status, pickup_name, drop_name)` on `load_requests` — speeds up corridor discovery for open loads.
  - `idx_payments_ref (transaction_ref)` on `payment_records` — fast payment reference lookup/reconciliation.
  - `idx_payments_status (status, created_at)` on `payment_records` — pending settlement queue scans sorted oldest-first.
  - `idx_route_cache_fetched (fetched_at)` on `route_cache` — efficient expiry cleanup for stale cached routes.
- **Don't over-index:** Every extra index slows down `INSERT`/`UPDATE` slightly. Add more indexes only after checking `EXPLAIN` output on real queries.

## 4.6 Concurrency & Transaction Example (SQL View)

When Farmer A requests to book 200 kg on Trip #42:
```sql
START TRANSACTION;
-- 1. Lock the trip row exclusively (other bookings for Trip #42 wait here)
SELECT id, max_weight_kg, reserved_weight_kg, available_weight_kg, status
FROM trips WHERE id = 42 FOR UPDATE;

-- 2. Lock the load_request row(s) sorted by ascending ID
SELECT id, weight_kg, status FROM load_requests WHERE id IN (101) ORDER BY id FOR UPDATE;

-- 3. App validates: status, cargo compatibility with existing booking_items, deadlines, detour, capacity

-- 4. Update capacity, load status, insert booking + booking_items + delivery_event
UPDATE trips SET reserved_weight_kg = reserved_weight_kg + 200.00, status = 'PARTIALLY_BOOKED' WHERE id = 42;
UPDATE load_requests SET status = 'RESERVED' WHERE id = 101;
INSERT INTO bookings (...) VALUES (...);
INSERT INTO booking_items (..., active_load_guard) VALUES (..., 101);
INSERT INTO delivery_events (...) VALUES (...);
COMMIT;
```
> **Note:** On cancellation/rejection, step 4 sets `active_load_guard = NULL`, `booking_items.status = 'RELEASED'`, decrements `reserved_weight_kg`, recalculates trip status, and resets `load_requests.status = 'OPEN'` — all in one atomic commit!

