package com.backhaulx.load.dto;

import com.backhaulx.common.cargo.CargoCategory;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;

/**
 * Editable payload for {@code PUT /api/v1/loads/{id}}.
 * Excludes {@code id}, {@code shipperId}, {@code status}, and system-managed fields.
 * Optional {@code version} enables client-side optimistic concurrency checks.
 */
public record UpdateLoadRequest(
        @NotBlank(message = "Title is required.")
        @Size(max = 160)
        String title,

        @NotBlank(message = "Pickup location name is required.")
        @Size(max = 120)
        String pickupName,

        @NotBlank(message = "Pickup address is required.")
        @Size(max = 300)
        String pickupAddress,

        @NotNull(message = "Pickup latitude is required.")
        @DecimalMin(value = "-90.0")
        @DecimalMax(value = "90.0")
        @Digits(integer = 3, fraction = 6)
        BigDecimal pickupLat,

        @NotNull(message = "Pickup longitude is required.")
        @DecimalMin(value = "-180.0")
        @DecimalMax(value = "180.0")
        @Digits(integer = 3, fraction = 6)
        BigDecimal pickupLng,

        @NotBlank(message = "Drop location name is required.")
        @Size(max = 120)
        String dropName,

        @NotBlank(message = "Drop address is required.")
        @Size(max = 300)
        String dropAddress,

        @NotNull(message = "Drop latitude is required.")
        @DecimalMin(value = "-90.0")
        @DecimalMax(value = "90.0")
        @Digits(integer = 3, fraction = 6)
        BigDecimal dropLat,

        @NotNull(message = "Drop longitude is required.")
        @DecimalMin(value = "-180.0")
        @DecimalMax(value = "180.0")
        @Digits(integer = 3, fraction = 6)
        BigDecimal dropLng,

        @NotNull(message = "Product category is required.")
        CargoCategory productCategory,

        @Size(max = 500)
        String description,

        @NotNull(message = "Weight is required.")
        @DecimalMin(value = "0.01", message = "Weight must be greater than 0.")
        @Digits(integer = 8, fraction = 2)
        BigDecimal weightKg,

        @DecimalMin(value = "0.01")
        @Digits(integer = 6, fraction = 2)
        BigDecimal lengthCm,

        @DecimalMin(value = "0.01")
        @Digits(integer = 6, fraction = 2)
        BigDecimal widthCm,

        @DecimalMin(value = "0.01")
        @Digits(integer = 6, fraction = 2)
        BigDecimal heightCm,

        @DecimalMin(value = "0.001")
        @Digits(integer = 5, fraction = 3)
        BigDecimal volumeM3,

        Boolean perishable,

        @Positive
        Integer maxTransitHours,

        @Size(max = 150)
        String specialHandling,

        @NotNull(message = "Pickup deadline is required.")
        Instant pickupDeadline,

        @NotNull(message = "Delivery deadline is required.")
        Instant deliveryDeadline,

        Long version
) {
}

