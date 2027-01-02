package com.backhaulx.truck.repository;

import com.backhaulx.truck.entity.Truck;
import com.backhaulx.truck.entity.TruckAvailabilityStatus;
import com.backhaulx.truck.entity.VerificationStatus;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TruckRepository extends JpaRepository<Truck, Long> {

    List<Truck> findByOwnerId(Long ownerId);

    Page<Truck> findByOwnerId(Long ownerId, Pageable pageable);

    Page<Truck> findByVerificationStatus(VerificationStatus verificationStatus, Pageable pageable);

    Optional<Truck> findByRegistrationNumber(String registrationNumber);

    boolean existsByRegistrationNumber(String registrationNumber);

    List<Truck> findByVerificationStatusAndAvailabilityStatus(
            VerificationStatus verificationStatus,
            TruckAvailabilityStatus availabilityStatus
    );
}

