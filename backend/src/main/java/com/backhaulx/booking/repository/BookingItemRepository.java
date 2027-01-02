package com.backhaulx.booking.repository;

import com.backhaulx.booking.entity.BookingItem;
import com.backhaulx.booking.entity.BookingItemStatus;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface BookingItemRepository extends JpaRepository<BookingItem, Long> {

    List<BookingItem> findByBookingId(Long bookingId);

    List<BookingItem> findByLoadRequestId(Long loadRequestId);

    Optional<BookingItem> findByActiveLoadGuard(Long loadRequestId);

    boolean existsByActiveLoadGuard(Long loadRequestId);

    @Query("""
            SELECT bi FROM BookingItem bi
            JOIN FETCH bi.booking b
            WHERE b.trip.id = :tripId
              AND bi.status = :status
            """)
    List<BookingItem> findItemsByTripIdAndStatus(
            @Param("tripId") Long tripId,
            @Param("status") BookingItemStatus status
    );
}

