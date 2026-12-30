package com.backhaulx.delivery.repository;

import com.backhaulx.delivery.entity.DeliveryEvent;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DeliveryEventRepository extends JpaRepository<DeliveryEvent, Long> {

    List<DeliveryEvent> findByBookingIdOrderByCreatedAtAsc(Long bookingId);
}

