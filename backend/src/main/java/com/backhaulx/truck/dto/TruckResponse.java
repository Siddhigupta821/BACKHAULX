package com.backhaulx.truck.dto;

import com.backhaulx.truck.entity.TruckAvailabilityStatus;
import com.backhaulx.truck.entity.VehicleCategory;
import com.backhaulx.truck.entity.VerificationStatus;
import java.math.BigDecimal;
import java.time.Instant;

public record TruckResponse(
        Long id,
        Long ownerId,
        String registrationNumber,
        VehicleCategory vehicleCategory,
        BigDecimal maxWeightKg,
        BigDecimal maxVolumeM3,
        String allowedCargoCategories,
        VerificationStatus verificationStatus,
        TruckAvailabilityStatus availabilityStatus,
        Instant createdAt,
        Instant updatedAt
) {
}

