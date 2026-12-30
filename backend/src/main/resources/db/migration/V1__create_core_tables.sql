
CREATE TABLE users (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    full_name VARCHAR(120) NOT NULL,
    email VARCHAR(160) NOT NULL,
    phone VARCHAR(20) NOT NULL,
    password_hash VARCHAR(255) NOT NULL,

    role ENUM('SHIPPER', 'TRUCK_OWNER', 'ADMIN') NOT NULL,
    shipper_type ENUM('FARMER', 'BUSINESS', 'SHOPKEEPER') NULL,

    business_name VARCHAR(160) NULL,
    city VARCHAR(100) NULL,
    address VARCHAR(300) NULL,

    status ENUM('ACTIVE', 'SUSPENDED')
        NOT NULL DEFAULT 'ACTIVE',

    avg_rating DECIMAL(3,2) NOT NULL DEFAULT 0.00,
    rating_count INT NOT NULL DEFAULT 0,

    created_at DATETIME(6)
        NOT NULL DEFAULT CURRENT_TIMESTAMP(6),

    updated_at DATETIME(6)
        NOT NULL DEFAULT CURRENT_TIMESTAMP(6)
        ON UPDATE CURRENT_TIMESTAMP(6),

    UNIQUE KEY uk_users_email (email),
    UNIQUE KEY uk_users_phone (phone),

    CONSTRAINT chk_users_rating
        CHECK (avg_rating >= 0.00 AND avg_rating <= 5.00)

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
