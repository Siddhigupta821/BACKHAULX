-- BackhaulX V3 Migration: Additional non-redundant performance indexes
-- Supports admin truck verification queues, load corridor discovery, payment reconciliation,
-- and route cache expiry cleanup without modifying already-applied V1 or V2 migrations.

ALTER TABLE trucks
    ADD INDEX idx_trucks_verification (verification_status, availability_status);

ALTER TABLE load_requests
    ADD INDEX idx_loads_route (status, pickup_name, drop_name);

ALTER TABLE payment_records
    ADD INDEX idx_payments_ref (transaction_ref),
    ADD INDEX idx_payments_status (status, created_at);

ALTER TABLE route_cache
    ADD INDEX idx_route_cache_fetched (fetched_at);

