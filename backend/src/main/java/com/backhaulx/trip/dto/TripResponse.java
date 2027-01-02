package com.backhaulx.trip.dto;

import com.backhaulx.trip.entity.TripStatus;
import com.backhaulx.truck.entity.VehicleCategory;
import java.math.BigDecimal;
import java.time.Instant;

/**
 * Safe trip response DTO containing no owner PII (no email/phone/address).
 */
public record TripResponse(
        Long id,
        Long truckId,
        VehicleCategory vehicleCategory,
        String originName,
        BigDecimal originLat,
        BigDecimal originLng,
        String destinationName,
        BigDecimal destinationLat,
        BigDecimal destinationLng,
        BigDecimal baseDistanceKm,
        BigDecimal maxDeviationKm,
        BigDecimal cumulativeDetourKm,
        BigDecimal maxWeightKg,
        BigDecimal reservedWeightKg,
        BigDecimal availableWeightKg,
        BigDecimal maxVolumeM3,
        BigDecimal reservedVolumeM3,
        BigDecimal availableVolumeM3,
        Instant departureTime,
        Instant estimatedArrivalTime,
        boolean returnTrip,
        String notes,
        TripStatus status,
        Long version,
        Instant createdAt,
        Instant updatedAt
) {
}

