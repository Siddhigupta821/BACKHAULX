package com.backhaulx.booking.repository;

import com.backhaulx.booking.entity.Booking;
import com.backhaulx.booking.entity.BookingStatus;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface BookingRepository extends JpaRepository<Booking, Long> {

    Optional<Booking> findByBookingCode(String bookingCode);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT b FROM Booking b WHERE b.id = :id")
    Optional<Booking> findByIdForUpdate(@Param("id") Long id);

    List<Booking> findByTripIdAndStatus(Long tripId, BookingStatus status);

    boolean existsByTripIdAndStatusIn(Long tripId, Collection<BookingStatus> statuses);

    @Query("""
            SELECT COUNT(b) > 0 FROM Booking b
            JOIN b.trip t
            WHERE t.truck.id = :truckId
              AND b.status IN :statuses
            """)
    boolean existsByTruckIdAndStatusIn(
            @Param("truckId") Long truckId,
            @Param("statuses") Collection<BookingStatus> statuses
    );

    List<Booking> findByShipperIdAndStatus(Long shipperId, BookingStatus status);

    /**
     * Leverages {@code idx_bookings_expiry (status, approval_expires_at)} for idempotent
     * pending-approval expiration scans.
     */
    @Query("""
            SELECT b FROM Booking b
            WHERE b.status = :status
              AND b.approvalExpiresAt IS NOT NULL
              AND b.approvalExpiresAt <= :cutoff
            ORDER BY b.approvalExpiresAt ASC
            """)
    List<Booking> findExpiredPendingBookings(
            @Param("status") BookingStatus status,
            @Param("cutoff") Instant cutoff
    );
}

