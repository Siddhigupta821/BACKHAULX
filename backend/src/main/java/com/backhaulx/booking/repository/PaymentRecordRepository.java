package com.backhaulx.booking.repository;

import com.backhaulx.booking.entity.PaymentRecord;
import com.backhaulx.booking.entity.PaymentStatus;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PaymentRecordRepository extends JpaRepository<PaymentRecord, Long> {

    List<PaymentRecord> findByBookingId(Long bookingId);

    Optional<PaymentRecord> findByTransactionRef(String transactionRef);

    List<PaymentRecord> findByStatus(PaymentStatus status);
}

