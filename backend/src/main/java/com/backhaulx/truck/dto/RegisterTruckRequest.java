package com.backhaulx.truck.dto;

import com.backhaulx.truck.entity.VehicleCategory;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

/**
 * Payload for {@code POST /api/v1/trucks}.
 * Never accepts {@code ownerId} or {@code verificationStatus} from clients.
 */
public record RegisterTruckRequest(
        @NotBlank(message = "Registration number is required.")
        @Size(max = 32, message = "Registration number must not exceed 32 characters.")
        String registrationNumber,

        @NotNull(message = "Vehicle category is required.")
        VehicleCategory vehicleCategory,

        @NotNull(message = "Maximum weight capacity is required.")
        @DecimalMin(value = "0.01", message = "Maximum weight capacity must be greater than 0.")
        @Digits(integer = 8, fraction = 2, message = "Maximum weight capacity supports up to 8 digits and 2 decimals.")
        BigDecimal maxWeightKg,

        @DecimalMin(value = "0.001", message = "Maximum volume capacity must be greater than 0.")
        @Digits(integer = 5, fraction = 3, message = "Maximum volume capacity supports up to 5 digits and 3 decimals.")
        BigDecimal maxVolumeM3,

        @NotBlank(message = "Allowed cargo categories are required.")
        @Size(max = 300, message = "Allowed cargo categories must not exceed 300 characters.")
        String allowedCargoCategories
) {
}

