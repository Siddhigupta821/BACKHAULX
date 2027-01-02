package com.backhaulx.trip.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;

/**
 * Payload for {@code PUT /api/v1/trips/{id}}.
 * Excludes immutable origin/destination/distance, {@code reserved_*}, and generated columns.
 * Optional {@code version} enables client-side optimistic concurrency detection.
 */
public record UpdateTripRequest(
        @NotNull(message = "Maximum route deviation is required.")
        @DecimalMin(value = "0.00", message = "Maximum deviation must be 0 or greater.")
        @Digits(integer = 6, fraction = 2)
        BigDecimal maxDeviationKm,

        @DecimalMin(value = "0.01", message = "Maximum weight capacity must be greater than 0.")
        @Digits(integer = 8, fraction = 2)
        BigDecimal maxWeightKg,

        @DecimalMin(value = "0.001", message = "Maximum volume capacity must be greater than 0.")
        @Digits(integer = 5, fraction = 3)
        BigDecimal maxVolumeM3,

        @NotNull(message = "Departure time is required.")
        Instant departureTime,

        @NotNull(message = "Estimated arrival time is required.")
        Instant estimatedArrivalTime,

        Boolean returnTrip,

        @Size(max = 500)
        String notes,

        Long version
) {
}

