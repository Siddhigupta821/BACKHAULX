package com.backhaulx.trip.repository;

import com.backhaulx.trip.entity.Trip;
import com.backhaulx.trip.entity.TripStatus;
import com.backhaulx.truck.entity.VehicleCategory;
import jakarta.persistence.LockModeType;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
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

    boolean existsByTruckIdAndStatusIn(Long truckId, Collection<TripStatus> statuses);

    @Query("""
            SELECT t FROM Trip t
            JOIN t.truck tr
            WHERE tr.owner.id = :ownerId
              AND (:status IS NULL OR t.status = :status)
            """)
    Page<Trip> findByOwnerIdAndOptionalStatus(
            @Param("ownerId") Long ownerId,
            @Param("status") TripStatus status,
            Pageable pageable
    );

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

    /**
     * Database-side paginated search for available trips. Never loads all trips into memory.
     */
    @Query(
            value = """
                    SELECT t FROM Trip t
                    JOIN FETCH t.truck tr
                    WHERE t.status IN :statuses
                      AND (:origin IS NULL OR LOWER(t.originName) LIKE LOWER(CONCAT('%', :origin, '%')))
                      AND (:destination IS NULL OR LOWER(t.destinationName) LIKE LOWER(CONCAT('%', :destination, '%')))
                      AND (:departureFrom IS NULL OR t.departureTime >= :departureFrom)
                      AND (:departureTo IS NULL OR t.departureTime < :departureTo)
                      AND (:vehicleCategory IS NULL OR tr.vehicleCategory = :vehicleCategory)
                      AND (:minAvailableWeight IS NULL OR t.availableWeightKg >= :minAvailableWeight)
                      AND (:minAvailableVolume IS NULL OR (t.availableVolumeM3 IS NOT NULL AND t.availableVolumeM3 >= :minAvailableVolume))
                    """,
            countQuery = """
                    SELECT COUNT(t) FROM Trip t
                    JOIN t.truck tr
                    WHERE t.status IN :statuses
                      AND (:origin IS NULL OR LOWER(t.originName) LIKE LOWER(CONCAT('%', :origin, '%')))
                      AND (:destination IS NULL OR LOWER(t.destinationName) LIKE LOWER(CONCAT('%', :destination, '%')))
                      AND (:departureFrom IS NULL OR t.departureTime >= :departureFrom)
                      AND (:departureTo IS NULL OR t.departureTime < :departureTo)
                      AND (:vehicleCategory IS NULL OR tr.vehicleCategory = :vehicleCategory)
                      AND (:minAvailableWeight IS NULL OR t.availableWeightKg >= :minAvailableWeight)
                      AND (:minAvailableVolume IS NULL OR (t.availableVolumeM3 IS NOT NULL AND t.availableVolumeM3 >= :minAvailableVolume))
                    """
    )
    Page<Trip> searchAvailableTrips(
            @Param("statuses") Collection<TripStatus> statuses,
            @Param("origin") String origin,
            @Param("destination") String destination,
            @Param("departureFrom") Instant departureFrom,
            @Param("departureTo") Instant departureTo,
            @Param("vehicleCategory") VehicleCategory vehicleCategory,
            @Param("minAvailableWeight") BigDecimal minAvailableWeight,
            @Param("minAvailableVolume") BigDecimal minAvailableVolume,
            Pageable pageable
    );
}

