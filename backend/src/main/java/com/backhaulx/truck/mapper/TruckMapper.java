package com.backhaulx.truck.mapper;

import com.backhaulx.truck.dto.TruckResponse;
import com.backhaulx.truck.entity.Truck;

public final class TruckMapper {

    private TruckMapper() {
    }

    public static TruckResponse toResponse(Truck truck) {
        return new TruckResponse(
                truck.getId(),
                truck.getOwner().getId(),
                truck.getRegistrationNumber(),
                truck.getVehicleCategory(),
                truck.getMaxWeightKg(),
                truck.getMaxVolumeM3(),
                truck.getAllowedCargoCategories(),
                truck.getVerificationStatus(),
                truck.getAvailabilityStatus(),
                truck.getCreatedAt(),
                truck.getUpdatedAt()
        );
    }
}

