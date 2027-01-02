package com.backhaulx.load.mapper;

import com.backhaulx.load.dto.LoadResponse;
import com.backhaulx.load.entity.LoadRequest;

public final class LoadMapper {

    private LoadMapper() {
    }

    public static LoadResponse toResponse(LoadRequest load) {
        return new LoadResponse(
                load.getId(),
                load.getShipper().getId(),
                load.getTitle(),
                load.getPickupName(),
                load.getPickupAddress(),
                load.getPickupLat(),
                load.getPickupLng(),
                load.getDropName(),
                load.getDropAddress(),
                load.getDropLat(),
                load.getDropLng(),
                load.getDirectDistanceKm(),
                load.getProductCategory(),
                load.getDescription(),
                load.getWeightKg(),
                load.getLengthCm(),
                load.getWidthCm(),
                load.getHeightCm(),
                load.getVolumeM3(),
                load.isPerishable(),
                load.getMaxTransitHours(),
                load.getSpecialHandling(),
                load.getPickupDeadline(),
                load.getDeliveryDeadline(),
                load.getEstimatedDedicatedPriceInr(),
                load.getStatus(),
                load.getVersion(),
                load.getCreatedAt(),
                load.getUpdatedAt()
        );
    }
}

