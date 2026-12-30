package com.backhaulx.delivery.repository;

import com.backhaulx.delivery.entity.DeliveryOtp;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DeliveryOtpRepository extends JpaRepository<DeliveryOtp, Long> {

    Optional<DeliveryOtp> findByBookingId(Long bookingId);
}

