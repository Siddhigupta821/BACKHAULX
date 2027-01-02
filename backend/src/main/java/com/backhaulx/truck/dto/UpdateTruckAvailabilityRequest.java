package com.backhaulx.truck.dto;

import com.backhaulx.truck.entity.TruckAvailabilityStatus;
import jakarta.validation.constraints.NotNull;

public record UpdateTruckAvailabilityRequest(
        @NotNull(message = "Availability status is required.")
        TruckAvailabilityStatus availabilityStatus
) {
}

