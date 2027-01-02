package com.backhaulx.trip.mapper;

import com.backhaulx.trip.dto.TripResponse;
import com.backhaulx.trip.entity.Trip;

public final class TripMapper {

    private TripMapper() {
    }

    public static TripResponse toResponse(Trip trip) {
        return new TripResponse(
                trip.getId(),
                trip.getTruck().getId(),
                trip.getTruck().getVehicleCategory(),
                trip.getOriginName(),
                trip.getOriginLat(),
                trip.getOriginLng(),
                trip.getDestinationName(),
                trip.getDestinationLat(),
                trip.getDestinationLng(),
                trip.getBaseDistanceKm(),
                trip.getMaxDeviationKm(),
                trip.getCumulativeDetourKm(),
                trip.getMaxWeightKg(),
                trip.getReservedWeightKg(),
                trip.getAvailableWeightKg(),
                trip.getMaxVolumeM3(),
                trip.getReservedVolumeM3(),
                trip.getAvailableVolumeM3(),
                trip.getDepartureTime(),
                trip.getEstimatedArrivalTime(),
                trip.isReturnTrip(),
                trip.getNotes(),
                trip.getStatus(),
                trip.getVersion(),
                trip.getCreatedAt(),
                trip.getUpdatedAt()
        );
    }
}

