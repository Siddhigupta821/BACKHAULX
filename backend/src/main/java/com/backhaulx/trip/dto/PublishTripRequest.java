package com.backhaulx.trip.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;

/**
 * Payload for {@code POST /api/v1/trips}.
 * Never accepts {@code reservedWeightKg}, {@code reservedVolumeM3}, {@code availableWeightKg},
 * {@code availableVolumeM3}, {@code status}, or client-supplied {@code baseDistanceKm}.
 */
public record PublishTripRequest(
        @NotNull(message = "Truck ID is required.")
        Long truckId,

        @NotBlank(message = "Origin name is required.")
        @Size(max = 120)
        String originName,

        @NotNull(message = "Origin latitude is required.")
        @DecimalMin(value = "-90.0")
        @DecimalMax(value = "90.0")
        @Digits(integer = 3, fraction = 6)
        BigDecimal originLat,

        @NotNull(message = "Origin longitude is required.")
        @DecimalMin(value = "-180.0")
        @DecimalMax(value = "180.0")
        @Digits(integer = 3, fraction = 6)
        BigDecimal originLng,

        @NotBlank(message = "Destination name is required.")
        @Size(max = 120)
        String destinationName,

        @NotNull(message = "Destination latitude is required.")
        @DecimalMin(value = "-90.0")
        @DecimalMax(value = "90.0")
        @Digits(integer = 3, fraction = 6)
        BigDecimal destinationLat,

        @NotNull(message = "Destination longitude is required.")
        @DecimalMin(value = "-180.0")
        @DecimalMax(value = "180.0")
        @Digits(integer = 3, fraction = 6)
        BigDecimal destinationLng,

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
        String notes
) {
}

