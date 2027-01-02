package com.backhaulx.load.dto;

import com.backhaulx.common.cargo.CargoCategory;
import com.backhaulx.load.entity.LoadStatus;
import java.math.BigDecimal;
import java.time.Instant;

/**
 * Safe shipment response DTO containing no shipper email, phone, or password hash.
 */
public record LoadResponse(
        Long id,
        Long shipperId,
        String title,
        String pickupName,
        String pickupAddress,
        BigDecimal pickupLat,
        BigDecimal pickupLng,
        String dropName,
        String dropAddress,
        BigDecimal dropLat,
        BigDecimal dropLng,
        BigDecimal directDistanceKm,
        CargoCategory productCategory,
        String description,
        BigDecimal weightKg,
        BigDecimal lengthCm,
        BigDecimal widthCm,
        BigDecimal heightCm,
        BigDecimal volumeM3,
        boolean perishable,
        Integer maxTransitHours,
        String specialHandling,
        Instant pickupDeadline,
        Instant deliveryDeadline,
        BigDecimal estimatedDedicatedPriceInr,
        LoadStatus status,
        Long version,
        Instant createdAt,
        Instant updatedAt
) {
}

