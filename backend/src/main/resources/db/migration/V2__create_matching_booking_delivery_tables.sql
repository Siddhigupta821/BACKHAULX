-- BackhaulX V2 Migration: Matching, Booking, Delivery, OTP, Payment, Rating & Route Cache tables
-- Schema matches docs/database-design.md Section 4.4 exactly.
-- Dependency order: match_results, bookings -> booking_items, delivery_events, delivery_otps, payment_records, ratings, route_cache.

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
    id                    BIGINT AUTO_INCREMENT PRIMARY KEY,
    booking_id            BIGINT NOT NULL,
    load_request_id       BIGINT NOT NULL,
    active_load_guard     BIGINT NULL COMMENT 'Set to load_request_id when active; NULL when released/cancelled',
    weight_kg_snapshot    DECIMAL(10,2) NOT NULL,
    volume_m3_snapshot    DECIMAL(8,3) NULL,
    product_category_snap VARCHAR(40) NOT NULL,
    agreed_price_inr      DECIMAL(10,2) NOT NULL,
    price_breakdown_json  JSON NOT NULL,
    detour_km_snapshot    DECIMAL(8,2) NOT NULL DEFAULT 0.00,
    status                ENUM('ACTIVE', 'RELEASED', 'DELIVERED') NOT NULL DEFAULT 'ACTIVE',
    created_at            DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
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

