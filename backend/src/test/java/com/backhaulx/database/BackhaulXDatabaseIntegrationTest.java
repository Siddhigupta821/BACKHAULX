package com.backhaulx.database;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.backhaulx.booking.entity.Booking;
import com.backhaulx.booking.entity.BookingItem;
import com.backhaulx.booking.entity.BookingItemStatus;
import com.backhaulx.booking.entity.BookingStatus;
import com.backhaulx.booking.entity.PaymentMethod;
import com.backhaulx.booking.entity.PaymentRecord;
import com.backhaulx.booking.repository.BookingItemRepository;
import com.backhaulx.booking.repository.BookingRepository;
import com.backhaulx.booking.repository.PaymentRecordRepository;
import com.backhaulx.common.cargo.CargoCategory;
import com.backhaulx.delivery.entity.DeliveryEvent;
import com.backhaulx.delivery.entity.DeliveryOtp;
import com.backhaulx.delivery.repository.DeliveryEventRepository;
import com.backhaulx.delivery.repository.DeliveryOtpRepository;
import com.backhaulx.integration.routing.RouteCache;
import com.backhaulx.integration.routing.RouteCacheRepository;
import com.backhaulx.integration.routing.RouteSource;
import com.backhaulx.load.entity.LoadRequest;
import com.backhaulx.load.entity.LoadStatus;
import com.backhaulx.load.repository.LoadRequestRepository;
import com.backhaulx.matching.entity.MatchResult;
import com.backhaulx.matching.repository.MatchResultRepository;
import com.backhaulx.rating.entity.Rating;
import com.backhaulx.rating.repository.RatingRepository;
import com.backhaulx.trip.entity.Trip;
import com.backhaulx.trip.entity.TripStatus;
import com.backhaulx.trip.repository.TripRepository;
import com.backhaulx.truck.entity.Truck;
import com.backhaulx.truck.entity.VehicleCategory;
import com.backhaulx.truck.repository.TruckRepository;
import com.backhaulx.user.entity.User;
import com.backhaulx.user.entity.UserRole;
import com.backhaulx.user.repository.UserRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Full MySQL 8 integration test verifying Flyway migrations (V1–V3), Hibernate
 * {@code ddl-auto: validate}, generated columns, foreign keys, CHECK constraints,
 * active-load guard uniqueness, pessimistic row locking under concurrency, and
 * idempotent pending-booking expiration.
 *
 * <p>Runs ONLY against the dedicated disposable {@code backhaulx_test} database
 * when {@code RUN_MYSQL_TESTS=true} (never against the development {@code backhaulx} DB).
 */
@SpringBootTest
@ActiveProfiles("test")
@EnabledIfEnvironmentVariable(named = "RUN_MYSQL_TESTS", matches = "true")
@TestPropertySource(properties = {
        "spring.flyway.enabled=true",
        "spring.jpa.hibernate.ddl-auto=validate",
        "spring.datasource.url=${TEST_DB_URL:jdbc:mysql://localhost:3306/backhaulx_test?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC}"
})
class BackhaulXDatabaseIntegrationTest {

    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private PlatformTransactionManager transactionManager;
    @Autowired private UserRepository userRepository;
    @Autowired private TruckRepository truckRepository;
    @Autowired private TripRepository tripRepository;
    @Autowired private LoadRequestRepository loadRequestRepository;
    @Autowired private MatchResultRepository matchResultRepository;
    @Autowired private BookingRepository bookingRepository;
    @Autowired private BookingItemRepository bookingItemRepository;
    @Autowired private DeliveryEventRepository deliveryEventRepository;
    @Autowired private DeliveryOtpRepository deliveryOtpRepository;
    @Autowired private PaymentRecordRepository paymentRecordRepository;
    @Autowired private RatingRepository ratingRepository;
    @Autowired private RouteCacheRepository routeCacheRepository;

    @Test
    void flywayAppliedAllThreeMigrationsAndAllTwelveTablesExist() {
        List<String> versions = jdbcTemplate.queryForList(
                "SELECT version FROM flyway_schema_history WHERE success = 1 ORDER BY installed_rank",
                String.class
        );
        assertThat(versions).containsExactly("1", "2", "3");

        List<String> tables = jdbcTemplate.queryForList(
                "SELECT table_name FROM information_schema.TABLES WHERE table_schema = DATABASE() ORDER BY table_name",
                String.class
        );
        assertThat(tables).contains(
                "users", "trucks", "trips", "load_requests",
                "match_results", "bookings", "booking_items",
                "delivery_events", "delivery_otps", "payment_records",
                "ratings", "route_cache", "flyway_schema_history"
        );
    }

    @Test
    void generatedColumnsAndRepositoryMappingsWorkEndToEnd() {
        String tag = uniqueTag();
        TransactionTemplate tx = new TransactionTemplate(transactionManager);

        FixtureIds ids = tx.execute(status -> {
            User owner = createUser("owner-" + tag, UserRole.TRUCK_OWNER);
            User shipper = createUser("shipper-" + tag, UserRole.SHIPPER);
            Truck truck = createTruck(owner, "UP32" + tag.substring(0, 6).toUpperCase());
            Trip trip = createTrip(truck, new BigDecimal("1000.00"), new BigDecimal("12.000"));
            trip.setReservedWeightKg(new BigDecimal("250.00"));
            trip.setReservedVolumeM3(new BigDecimal("3.500"));
            trip = tripRepository.saveAndFlush(trip);

            assertThat(trip.getAvailableWeightKg()).isEqualByComparingTo("750.00");
            assertThat(trip.getAvailableVolumeM3()).isEqualByComparingTo("8.500");

            // Trip with NULL max_volume_m3 must produce NULL available_volume_m3
            Trip noVolTrip = createTrip(truck, new BigDecimal("500.00"), null);
            noVolTrip = tripRepository.saveAndFlush(noVolTrip);
            assertThat(noVolTrip.getAvailableWeightKg()).isEqualByComparingTo("500.00");
            assertThat(noVolTrip.getAvailableVolumeM3()).isNull();

            LoadRequest load = createLoad(shipper, new BigDecimal("200.00"));
            MatchResult match = matchResultRepository.saveAndFlush(new MatchResult(
                    trip, load, true, new BigDecimal("84.00"),
                    "{\"routeDetour\":80.0}", "[\"Low detour\"]"
            ));
            Booking booking = bookingRepository.saveAndFlush(new Booking(
                    "BK-" + tag, trip, shipper, BookingStatus.DELIVERED,
                    new BigDecimal("200.00"), new BigDecimal("738.00")
            ));
            BookingItem item = bookingItemRepository.saveAndFlush(new BookingItem(
                    booking, load, new BigDecimal("200.00"), CargoCategory.VEGETABLES.name(),
                    new BigDecimal("738.00"), "{\"baseFee\":100.00}"
            ));
            DeliveryEvent event = deliveryEventRepository.saveAndFlush(new DeliveryEvent(
                    booking, "DELIVERED", "IN_TRANSIT", "DELIVERED", owner, "OTP verified"
            ));
            DeliveryOtp otp = deliveryOtpRepository.saveAndFlush(new DeliveryOtp(
                    booking, "$2a$10$hashedPlaceholderValueForTestOnly",
                    Instant.now().plus(24, ChronoUnit.HOURS)
            ));
            PaymentRecord payment = new PaymentRecord(booking, new BigDecimal("738.00"), PaymentMethod.UPI_MANUAL);
            payment.setTransactionRef("TXN-" + tag);
            payment = paymentRecordRepository.saveAndFlush(payment);
            Rating rating = ratingRepository.saveAndFlush(new Rating(
                    booking, shipper, owner, (byte) 5, "Great delivery"
            ));
            RouteCache cache = routeCacheRepository.saveAndFlush(new RouteCache(
                    new BigDecimal("26.847"), new BigDecimal("80.946"),
                    new BigDecimal("28.704"), new BigDecimal("77.103"),
                    new BigDecimal("550.25"), 660, RouteSource.OSRM
            ));

            assertThat(match.getId()).isNotNull();
            assertThat(item.getActiveLoadGuard()).isEqualTo(load.getId());
            assertThat(event.getId()).isNotNull();
            assertThat(otp.getId()).isNotNull();
            assertThat(paymentRecordRepository.findByTransactionRef("TXN-" + tag)).isPresent();
            assertThat(ratingRepository.calculateAverageScoreByRateeId(owner.getId())).isPresent();
            assertThat(rating.getScore()).isEqualTo((byte) 5);
            assertThat(cache.getId()).isNotNull();

            return new FixtureIds(owner.getId(), shipper.getId(), truck.getId(),
                    List.of(trip.getId(), noVolTrip.getId()), List.of(load.getId()),
                    List.of(booking.getId()), cache.getId());
        });

        cleanup(ids);
    }

    @Test
    void databaseEnforcesForeignKeysUniqueAndCheckConstraints() {
        String tag = uniqueTag();
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        FixtureIds ids = tx.execute(status -> {
            User owner = createUser("fk-owner-" + tag, UserRole.TRUCK_OWNER);
            User shipper = createUser("fk-shipper-" + tag, UserRole.SHIPPER);
            Truck truck = createTruck(owner, "DL01" + tag.substring(0, 6).toUpperCase());
            Trip trip = createTrip(truck, new BigDecimal("500.00"), new BigDecimal("5.000"));
            LoadRequest load = createLoad(shipper, new BigDecimal("200.00"));
            Booking booking = bookingRepository.saveAndFlush(new Booking(
                    "BKC-" + tag, trip, shipper, BookingStatus.PENDING_APPROVAL,
                    new BigDecimal("200.00"), new BigDecimal("500.00")
            ));
            return new FixtureIds(owner.getId(), shipper.getId(), truck.getId(),
                    List.of(trip.getId()), List.of(load.getId()), List.of(booking.getId()), null);
        });

        try {
            // 1. Unique email violation
            assertThatThrownBy(() -> jdbcTemplate.update(
                    "INSERT INTO users (full_name, email, phone, password_hash, role) VALUES (?, ?, ?, ?, ?)",
                    "Dup", "fk-owner-" + tag + "@example.com", "9" + uniqueDigits(9), "hash", "SHIPPER"
            )).isInstanceOf(DataIntegrityViolationException.class);

            // 2. Foreign key violation (non-existent truck owner)
            assertThatThrownBy(() -> jdbcTemplate.update(
                    "INSERT INTO trucks (owner_id, registration_number, vehicle_category, max_weight_kg, allowed_cargo_categories) VALUES (?, ?, ?, ?, ?)",
                    999999999L, "MH99" + tag.substring(0, 6).toUpperCase(), "LCV", 1000.00, "GRAINS"
            )).isInstanceOf(DataIntegrityViolationException.class);

            // 3. CHECK constraint: reserved_weight_kg > max_weight_kg (MySQL error 3819 -> UncategorizedSQLException)
            Long tripId = ids.tripIds().getFirst();
            assertThatThrownBy(() -> jdbcTemplate.update(
                    "UPDATE trips SET reserved_weight_kg = 500.01 WHERE id = ?", tripId
            )).isInstanceOf(DataAccessException.class).hasMessageContaining("chk_trips_weight_bounds");

            // 4. CHECK constraint: negative reserved_weight_kg
            assertThatThrownBy(() -> jdbcTemplate.update(
                    "UPDATE trips SET reserved_weight_kg = -1.00 WHERE id = ?", tripId
            )).isInstanceOf(DataAccessException.class).hasMessageContaining("chk_trips_weight_bounds");

            // 5. CHECK constraint: delivery_deadline <= pickup_deadline
            assertThatThrownBy(() -> jdbcTemplate.update(
                    """
                    INSERT INTO load_requests (shipper_id, title, pickup_name, pickup_address, pickup_lat, pickup_lng,
                        drop_name, drop_address, drop_lat, drop_lng, direct_distance_km, product_category,
                        weight_kg, pickup_deadline, delivery_deadline)
                    VALUES (?, 'Bad', 'A', 'A', 26.8, 80.9, 'B', 'B', 28.7, 77.1, 500, 'GRAINS', 100,
                        '2027-01-10 10:00:00', '2027-01-10 09:00:00')
                    """, ids.shipperId()
            )).isInstanceOf(DataAccessException.class).hasMessageContaining("chk_loads_deadlines");

            // 6. CHECK constraint: self-rating & invalid score (> 5)
            Long bookingId = ids.bookingIds().getFirst();
            assertThatThrownBy(() -> jdbcTemplate.update(
                    "INSERT INTO ratings (booking_id, rater_user_id, ratee_user_id, score) VALUES (?, ?, ?, ?)",
                    bookingId, ids.shipperId(), ids.shipperId(), 5
            )).isInstanceOf(DataAccessException.class).hasMessageContaining("chk_ratings_no_self");
            assertThatThrownBy(() -> jdbcTemplate.update(
                    "INSERT INTO ratings (booking_id, rater_user_id, ratee_user_id, score) VALUES (?, ?, ?, ?)",
                    bookingId, ids.shipperId(), ids.ownerId(), 6
            )).isInstanceOf(DataAccessException.class).hasMessageContaining("chk_ratings_score");

            // 7. CHECK constraint: OTP attempt_count > max_attempts
            assertThatThrownBy(() -> jdbcTemplate.update(
                    "INSERT INTO delivery_otps (booking_id, otp_hash, attempt_count, max_attempts, expires_at) VALUES (?, 'h', 6, 5, '2027-01-10 10:00:00')",
                    bookingId
            )).isInstanceOf(DataAccessException.class).hasMessageContaining("chk_dotp_attempts");
        } finally {
            cleanup(ids);
        }
    }

    @Test
    void activeLoadGuardBlocksDoubleActiveBookingAndAllowsRebookingAfterRelease() {
        String tag = uniqueTag();
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        FixtureIds ids = tx.execute(status -> {
            User owner = createUser("grd-owner-" + tag, UserRole.TRUCK_OWNER);
            User shipper = createUser("grd-shipper-" + tag, UserRole.SHIPPER);
            Truck truck = createTruck(owner, "HR26" + tag.substring(0, 6).toUpperCase());
            Trip trip = createTrip(truck, new BigDecimal("1000.00"), null);
            LoadRequest load = createLoad(shipper, new BigDecimal("200.00"));
            Booking b1 = bookingRepository.saveAndFlush(new Booking(
                    "BKG1-" + tag, trip, shipper, BookingStatus.PENDING_APPROVAL,
                    new BigDecimal("200.00"), new BigDecimal("600.00")
            ));
            Booking b2 = bookingRepository.saveAndFlush(new Booking(
                    "BKG2-" + tag, trip, shipper, BookingStatus.PENDING_APPROVAL,
                    new BigDecimal("200.00"), new BigDecimal("600.00")
            ));
            bookingItemRepository.saveAndFlush(new BookingItem(
                    b1, load, new BigDecimal("200.00"), CargoCategory.VEGETABLES.name(),
                    new BigDecimal("600.00"), "{}"
            ));
            return new FixtureIds(owner.getId(), shipper.getId(), truck.getId(),
                    List.of(trip.getId()), List.of(load.getId()), List.of(b1.getId(), b2.getId()), null);
        });

        try {
            Long b1Id = ids.bookingIds().get(0);
            Long b2Id = ids.bookingIds().get(1);
            Long loadId = ids.loadIds().getFirst();

            // Second active booking item for the same load must fail
            assertThatThrownBy(() -> jdbcTemplate.update(
                    """
                    INSERT INTO booking_items (booking_id, load_request_id, active_load_guard,
                        weight_kg_snapshot, product_category_snap, agreed_price_inr, price_breakdown_json)
                    VALUES (?, ?, ?, 200.00, 'VEGETABLES', 600.00, '{}')
                    """, b2Id, loadId, loadId
            )).isInstanceOf(DataIntegrityViolationException.class);

            // Release first booking item -> active_load_guard becomes NULL
            jdbcTemplate.update(
                    "UPDATE booking_items SET status = 'RELEASED', active_load_guard = NULL WHERE booking_id = ? AND load_request_id = ?",
                    b1Id, loadId
            );

            // Re-booking in b2 must now succeed!
            int inserted = jdbcTemplate.update(
                    """
                    INSERT INTO booking_items (booking_id, load_request_id, active_load_guard,
                        weight_kg_snapshot, product_category_snap, agreed_price_inr, price_breakdown_json)
                    VALUES (?, ?, ?, 200.00, 'VEGETABLES', 600.00, '{}')
                    """, b2Id, loadId, loadId
            );
            assertThat(inserted).isEqualTo(1);
        } finally {
            cleanup(ids);
        }
    }

    @Test
    void pessimisticWriteLockPreventsOverbookingUnderTenConcurrentThreads() throws Exception {
        String tag = uniqueTag();
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        Long tripId = tx.execute(status -> {
            User owner = createUser("conc-owner-" + tag, UserRole.TRUCK_OWNER);
            Truck truck = createTruck(owner, "RJ14" + tag.substring(0, 6).toUpperCase());
            return createTrip(truck, new BigDecimal("500.00"), null).getId();
        });
        Long ownerId = jdbcTemplate.queryForObject(
                "SELECT owner_id FROM trucks t JOIN trips tr ON tr.truck_id = t.id WHERE tr.id = ?",
                Long.class, tripId
        );
        Long truckId = jdbcTemplate.queryForObject(
                "SELECT truck_id FROM trips WHERE id = ?", Long.class, tripId
        );

        int threadCount = 10;
        BigDecimal requestWeight = new BigDecimal("150.00");
        CountDownLatch ready = new CountDownLatch(threadCount);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger succeeded = new AtomicInteger(0);
        AtomicInteger rejected = new AtomicInteger(0);

        ExecutorService pool = Executors.newFixedThreadPool(threadCount);
        try {
            List<Future<?>> futures = new ArrayList<>();
            for (int i = 0; i < threadCount; i++) {
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    try {
                        start.await();
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        return;
                    }
                    Boolean reserved = tx.execute(status -> {
                        Trip locked = tripRepository.findByIdForUpdate(tripId).orElseThrow();
                        if (locked.getAvailableWeightKg().compareTo(requestWeight) >= 0) {
                            locked.setReservedWeightKg(locked.getReservedWeightKg().add(requestWeight));
                            tripRepository.saveAndFlush(locked);
                            return true;
                        }
                        return false;
                    });
                    if (Boolean.TRUE.equals(reserved)) {
                        succeeded.incrementAndGet();
                    } else {
                        rejected.incrementAndGet();
                    }
                }));
            }
            ready.await();
            start.countDown();
            for (Future<?> f : futures) {
                f.get();
            }
        } finally {
            pool.shutdownNow();
        }

        try {
            // 500 kg capacity / 150 kg each -> EXACTLY 3 succeed (450 kg), 7 rejected!
            assertThat(succeeded.get()).isEqualTo(3);
            assertThat(rejected.get()).isEqualTo(7);

            BigDecimal reserved = jdbcTemplate.queryForObject(
                    "SELECT reserved_weight_kg FROM trips WHERE id = ?", BigDecimal.class, tripId
            );
            BigDecimal available = jdbcTemplate.queryForObject(
                    "SELECT available_weight_kg FROM trips WHERE id = ?", BigDecimal.class, tripId
            );
            assertThat(reserved).isEqualByComparingTo("450.00");
            assertThat(available).isEqualByComparingTo("50.00");
        } finally {
            cleanup(new FixtureIds(ownerId, ownerId, truckId, List.of(tripId), List.of(), List.of(), null));
        }
    }

    @Test
    void expiredPendingBookingReleaseIsIdempotent() {
        String tag = uniqueTag();
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        FixtureIds ids = tx.execute(status -> {
            User owner = createUser("exp-owner-" + tag, UserRole.TRUCK_OWNER);
            User shipper = createUser("exp-shipper-" + tag, UserRole.SHIPPER);
            Truck truck = createTruck(owner, "KA01" + tag.substring(0, 6).toUpperCase());
            Trip trip = createTrip(truck, new BigDecimal("500.00"), null);
            trip.setReservedWeightKg(new BigDecimal("200.00"));
            trip.setStatus(TripStatus.PARTIALLY_BOOKED);
            trip = tripRepository.saveAndFlush(trip);

            LoadRequest load = createLoad(shipper, new BigDecimal("200.00"));
            load.setStatus(LoadStatus.RESERVED);
            load = loadRequestRepository.saveAndFlush(load);

            Booking booking = new Booking(
                    "BKE-" + tag, trip, shipper, BookingStatus.PENDING_APPROVAL,
                    new BigDecimal("200.00"), new BigDecimal("600.00")
            );
            booking.setApprovalExpiresAt(Instant.now().minus(10, ChronoUnit.MINUTES));
            booking = bookingRepository.saveAndFlush(booking);

            bookingItemRepository.saveAndFlush(new BookingItem(
                    booking, load, new BigDecimal("200.00"), CargoCategory.VEGETABLES.name(),
                    new BigDecimal("600.00"), "{}"
            ));
            return new FixtureIds(owner.getId(), shipper.getId(), truck.getId(),
                    List.of(trip.getId()), List.of(load.getId()), List.of(booking.getId()), null);
        });

        try {
            Long bookingId = ids.bookingIds().getFirst();
            Long tripId = ids.tripIds().getFirst();

            // Run 1: finds expired booking and releases capacity
            int expiredRun1 = expirePendingBookingIdempotent(bookingId, tripId);
            // Run 2: idempotent no-op!
            int expiredRun2 = expirePendingBookingIdempotent(bookingId, tripId);

            assertThat(expiredRun1).isEqualTo(1);
            assertThat(expiredRun2).isEqualTo(0);

            assertThat(jdbcTemplate.queryForObject(
                    "SELECT reserved_weight_kg FROM trips WHERE id = ?", BigDecimal.class, tripId
            )).isEqualByComparingTo("0.00");
            assertThat(jdbcTemplate.queryForObject(
                    "SELECT active_load_guard FROM booking_items WHERE booking_id = ?", Long.class, bookingId
            )).isNull();
            assertThat(jdbcTemplate.queryForObject(
                    "SELECT status FROM load_requests WHERE id = ?", String.class, ids.loadIds().getFirst()
            )).isEqualTo("OPEN");
        } finally {
            cleanup(ids);
        }
    }

    private int expirePendingBookingIdempotent(Long bookingId, Long tripId) {
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        return Boolean.TRUE.equals(tx.execute(status -> {
            List<Booking> expired = bookingRepository.findExpiredPendingBookings(
                    BookingStatus.PENDING_APPROVAL, Instant.now()
            );
            if (expired.stream().noneMatch(b -> b.getId().equals(bookingId))) {
                return false;
            }
            Trip trip = tripRepository.findByIdForUpdate(tripId).orElseThrow();
            Booking booking = bookingRepository.findByIdForUpdate(bookingId).orElseThrow();
            if (booking.getStatus() != BookingStatus.PENDING_APPROVAL) {
                return false;
            }
            booking.setStatus(BookingStatus.EXPIRED);
            booking.setCancelledAt(Instant.now());
            trip.setReservedWeightKg(trip.getReservedWeightKg().subtract(booking.getTotalWeightKg()));
            trip.setStatus(TripStatus.SCHEDULED);
            for (BookingItem item : bookingItemRepository.findByBookingId(bookingId)) {
                item.setStatus(BookingItemStatus.RELEASED);
                item.setActiveLoadGuard(null);
                item.getLoadRequest().setStatus(LoadStatus.OPEN);
            }
            return true;
        })) ? 1 : 0;
    }

    private User createUser(String prefix, UserRole role) {
        return userRepository.saveAndFlush(new User(
                prefix, prefix + "@example.com", "8" + uniqueDigits(9), "$2a$10$testHashOnly", role
        ));
    }

    private Truck createTruck(User owner, String regNo) {
        return truckRepository.saveAndFlush(new Truck(
                owner, regNo, VehicleCategory.LCV, new BigDecimal("2000.00"), "VEGETABLES,GRAINS"
        ));
    }

    private Trip createTrip(Truck truck, BigDecimal maxWeightKg, BigDecimal maxVolumeM3) {
        Instant dep = Instant.now().plus(2, ChronoUnit.DAYS);
        Trip trip = new Trip(
                truck, "Lucknow", new BigDecimal("26.846700"), new BigDecimal("80.946200"),
                "Delhi", new BigDecimal("28.704100"), new BigDecimal("77.102500"),
                new BigDecimal("550.00"), new BigDecimal("60.00"), maxWeightKg,
                dep, dep.plus(12, ChronoUnit.HOURS)
        );
        trip.setMaxVolumeM3(maxVolumeM3);
        return tripRepository.saveAndFlush(trip);
    }

    private LoadRequest createLoad(User shipper, BigDecimal weightKg) {
        Instant pickup = Instant.now().plus(1, ChronoUnit.DAYS);
        return loadRequestRepository.saveAndFlush(new LoadRequest(
                shipper, "Potatoes", "Lucknow", "Mandi Rd",
                new BigDecimal("26.846700"), new BigDecimal("80.946200"),
                "Delhi", "Azadpur", new BigDecimal("28.704100"), new BigDecimal("77.102500"),
                new BigDecimal("550.00"), CargoCategory.VEGETABLES, weightKg,
                pickup, pickup.plus(36, ChronoUnit.HOURS)
        ));
    }

    private void cleanup(FixtureIds ids) {
        if (ids == null) {
            return;
        }
        for (Long bId : ids.bookingIds()) {
            jdbcTemplate.update("DELETE FROM ratings WHERE booking_id = ?", bId);
            jdbcTemplate.update("DELETE FROM payment_records WHERE booking_id = ?", bId);
            jdbcTemplate.update("DELETE FROM delivery_otps WHERE booking_id = ?", bId);
            jdbcTemplate.update("DELETE FROM delivery_events WHERE booking_id = ?", bId);
            jdbcTemplate.update("DELETE FROM booking_items WHERE booking_id = ?", bId);
            jdbcTemplate.update("DELETE FROM bookings WHERE id = ?", bId);
        }
        for (Long lId : ids.loadIds()) {
            jdbcTemplate.update("DELETE FROM match_results WHERE load_request_id = ?", lId);
            jdbcTemplate.update("DELETE FROM load_requests WHERE id = ?", lId);
        }
        for (Long tId : ids.tripIds()) {
            jdbcTemplate.update("DELETE FROM match_results WHERE trip_id = ?", tId);
            jdbcTemplate.update("DELETE FROM trips WHERE id = ?", tId);
        }
        if (ids.routeCacheId() != null) {
            jdbcTemplate.update("DELETE FROM route_cache WHERE id = ?", ids.routeCacheId());
        }
        jdbcTemplate.update("DELETE FROM trucks WHERE id = ?", ids.truckId());
        if (!ids.shipperId().equals(ids.ownerId())) {
            jdbcTemplate.update("DELETE FROM users WHERE id = ?", ids.shipperId());
        }
        jdbcTemplate.update("DELETE FROM users WHERE id = ?", ids.ownerId());
    }

    private static String uniqueTag() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 10);
    }

    private static String uniqueDigits(int count) {
        String digits = String.valueOf(Math.abs(UUID.randomUUID().getMostSignificantBits()));
        while (digits.length() < count) {
            digits = digits + "7";
        }
        return digits.substring(0, count);
    }

    private record FixtureIds(
            Long ownerId,
            Long shipperId,
            Long truckId,
            List<Long> tripIds,
            List<Long> loadIds,
            List<Long> bookingIds,
            Long routeCacheId
    ) {
    }
}

