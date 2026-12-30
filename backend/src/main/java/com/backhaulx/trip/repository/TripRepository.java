package com.backhaulx.trip.repository;

import com.backhaulx.trip.entity.Trip;
import com.backhaulx.trip.entity.TripStatus;
import jakarta.persistence.LockModeType;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TripRepository extends JpaRepository<Trip, Long> {

    /**
     * Acquires an exclusive row lock ({@code SELECT ... FOR UPDATE}) on the trip row.
     * Must always be called inside a {@code @Transactional} boundary and BEFORE locking
     * load_requests to prevent deadlocks and capacity overbooking.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT t FROM Trip t WHERE t.id = :id")
    Optional<Trip> findByIdForUpdate(@Param("id") Long id);

    List<Trip> findByTruckId(Long truckId);

    /**
     * Leverages {@code idx_trips_search (status, departure_time, available_weight_kg)}.
     */
    @Query("""
            SELECT t FROM Trip t
            WHERE t.status IN :statuses
              AND t.departureTime >= :departureFrom
              AND t.availableWeightKg >= :minWeightKg
            ORDER BY t.departureTime ASC
            """)
    List<Trip> findAvailableTrips(
            @Param("statuses") Collection<TripStatus> statuses,
            @Param("departureFrom") Instant departureFrom,
            @Param("minWeightKg") BigDecimal minWeightKg
    );
}

