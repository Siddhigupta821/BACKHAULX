package com.backhaulx.trip.service;

import com.backhaulx.booking.entity.BookingStatus;
import com.backhaulx.booking.repository.BookingRepository;
import com.backhaulx.common.dto.PageResponse;
import com.backhaulx.common.exception.BusinessRuleException;
import com.backhaulx.common.exception.ConflictException;
import com.backhaulx.common.exception.ForbiddenException;
import com.backhaulx.common.exception.ResourceNotFoundException;
import com.backhaulx.common.geo.GeoPoint;
import com.backhaulx.integration.routing.RouteEstimate;
import com.backhaulx.integration.routing.RoutingPort;
import com.backhaulx.trip.dto.PublishTripRequest;
import com.backhaulx.trip.dto.TripResponse;
import com.backhaulx.trip.dto.UpdateTripRequest;
import com.backhaulx.trip.entity.Trip;
import com.backhaulx.trip.entity.TripStatus;
import com.backhaulx.trip.mapper.TripMapper;
import com.backhaulx.trip.repository.TripRepository;
import com.backhaulx.truck.entity.Truck;
import com.backhaulx.truck.entity.TruckAvailabilityStatus;
import com.backhaulx.truck.entity.VehicleCategory;
import com.backhaulx.truck.entity.VerificationStatus;
import com.backhaulx.truck.repository.TruckRepository;
import com.backhaulx.user.entity.UserRole;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Trip publishing, DB-side availability search, optimistic-locked updates,
 * and safe cancellation lifecycle rules.
 */
@Service
public class TripService {

    private static final int MAX_PAGE_SIZE = 100;
    private static final Set<String> ALLOWED_SORT_FIELDS = Set.of(
            "id", "departureTime", "estimatedArrivalTime", "availableWeightKg", "baseDistanceKm", "createdAt"
    );
    private static final List<TripStatus> BOOKABLE_STATUSES = List.of(
            TripStatus.SCHEDULED,
            TripStatus.PARTIALLY_BOOKED
    );
    private static final List<BookingStatus> ACTIVE_BOOKING_STATUSES = List.of(
            BookingStatus.PENDING_APPROVAL,
            BookingStatus.CONFIRMED,
            BookingStatus.PICKED_UP,
            BookingStatus.IN_TRANSIT,
            BookingStatus.DISPUTED
    );

    private final TripRepository tripRepository;
    private final TruckRepository truckRepository;
    private final BookingRepository bookingRepository;
    private final RoutingPort routingPort;
    private final Clock clock;
    private final boolean requireVerifiedTruck;

    public TripService(
            TripRepository tripRepository,
            TruckRepository truckRepository,
            BookingRepository bookingRepository,
            RoutingPort routingPort,
            Clock clock,
            @Value("${backhaulx.truck.require-verified-for-trip:true}") boolean requireVerifiedTruck
    ) {
        this.tripRepository = tripRepository;
        this.truckRepository = truckRepository;
        this.bookingRepository = bookingRepository;
        this.routingPort = routingPort;
        this.clock = clock;
        this.requireVerifiedTruck = requireVerifiedTruck;
    }

    @Transactional
    public TripResponse publishTrip(Long ownerId, PublishTripRequest request) {
        Truck truck = truckRepository.findById(request.truckId())
                .orElseThrow(() -> new ResourceNotFoundException("TRUCK_NOT_FOUND", "Truck not found."));

        if (!truck.getOwner().getId().equals(ownerId)) {
            throw new ForbiddenException("TRUCK_ACCESS_DENIED", "You can only publish trips using your own trucks.");
        }
        if (truck.getAvailabilityStatus() != TruckAvailabilityStatus.AVAILABLE) {
            throw new BusinessRuleException(
                    "TRUCK_NOT_AVAILABLE",
                    "Truck must be AVAILABLE to publish a trip (current status: " + truck.getAvailabilityStatus() + ")."
            );
        }
        if (requireVerifiedTruck && truck.getVerificationStatus() != VerificationStatus.VERIFIED) {
            throw new BusinessRuleException(
                    "TRUCK_NOT_VERIFIED",
                    "Truck must be VERIFIED by an administrator before publishing trips."
            );
        }

        validateSchedule(request.departureTime(), request.estimatedArrivalTime(), true);

        BigDecimal tripMaxWeight = request.maxWeightKg() != null ? request.maxWeightKg() : truck.getMaxWeightKg();
        validateWeightWithinTruck(tripMaxWeight, truck.getMaxWeightKg());

        BigDecimal tripMaxVolume = request.maxVolumeM3() != null ? request.maxVolumeM3() : truck.getMaxVolumeM3();
        validateVolumeWithinTruck(tripMaxVolume, truck.getMaxVolumeM3());

        // Compute distance server-side via RoutingPort (Phase 5 uses DB-cached Haversine fallback;
        // Phase 12 will move live OSRM HTTP calls outside database write transactions).
        RouteEstimate routeEstimate = routingPort.estimateRoute(
                new GeoPoint(request.originLat(), request.originLng()),
                new GeoPoint(request.destinationLat(), request.destinationLng())
        );

        Trip trip = new Trip(
                truck,
                request.originName().trim(),
                request.originLat(),
                request.originLng(),
                request.destinationName().trim(),
                request.destinationLat(),
                request.destinationLng(),
                routeEstimate.distanceKm(),
                request.maxDeviationKm(),
                tripMaxWeight,
                request.departureTime(),
                request.estimatedArrivalTime()
        );
        trip.setMaxVolumeM3(tripMaxVolume);
        trip.setReturnTrip(request.returnTrip() == null || request.returnTrip());
        trip.setNotes(trimToNull(request.notes()));
        trip.setReservedWeightKg(new BigDecimal("0.00"));
        trip.setReservedVolumeM3(new BigDecimal("0.000"));
        trip.setCumulativeDetourKm(new BigDecimal("0.00"));
        trip.setStatus(TripStatus.SCHEDULED);

        return TripMapper.toResponse(tripRepository.saveAndFlush(trip));
    }

    @Transactional(readOnly = true)
    public PageResponse<TripResponse> getMyTrips(
            Long ownerId,
            TripStatus status,
            int page,
            int size,
            String sortBy,
            String sortDir
    ) {
        Pageable pageable = buildPageable(page, size, sortBy, sortDir, "departureTime");
        return PageResponse.from(
                tripRepository.findByOwnerIdAndOptionalStatus(ownerId, status, pageable)
                        .map(TripMapper::toResponse)
        );
    }

    @Transactional(readOnly = true)
    public TripResponse getTripById(Long tripId) {
        return TripMapper.toResponse(loadTrip(tripId));
    }

    @Transactional(readOnly = true)
    public PageResponse<TripResponse> searchAvailableTrips(
            String origin,
            String destination,
            LocalDate departureDate,
            VehicleCategory vehicleCategory,
            BigDecimal minAvailableWeight,
            BigDecimal minAvailableVolume,
            TripStatus status,
            int page,
            int size,
            String sortBy,
            String sortDir
    ) {
        List<TripStatus> statuses;
        if (status != null) {
            if (!BOOKABLE_STATUSES.contains(status)) {
                throw new BusinessRuleException(
                        "INVALID_AVAILABLE_STATUS",
                        "Available trip search supports only SCHEDULED or PARTIALLY_BOOKED status."
                );
            }
            statuses = List.of(status);
        } else {
            statuses = BOOKABLE_STATUSES;
        }

        Instant departureFrom = departureDate != null
                ? departureDate.atStartOfDay().toInstant(ZoneOffset.UTC)
                : null;
        Instant departureTo = departureDate != null
                ? departureDate.plusDays(1).atStartOfDay().toInstant(ZoneOffset.UTC)
                : null;

        Pageable pageable = buildPageable(page, size, sortBy, sortDir, "departureTime");
        return PageResponse.from(
                tripRepository.searchAvailableTrips(
                        statuses,
                        trimToNull(origin),
                        trimToNull(destination),
                        departureFrom,
                        departureTo,
                        vehicleCategory,
                        minAvailableWeight,
                        minAvailableVolume,
                        pageable
                ).map(TripMapper::toResponse)
        );
    }

    @Transactional
    public TripResponse updateTrip(Long tripId, Long ownerId, UpdateTripRequest request) {
        Trip trip = tripRepository.findByIdForUpdate(tripId)
                .orElseThrow(() -> new ResourceNotFoundException("TRIP_NOT_FOUND", "Trip not found."));

        if (!trip.getTruck().getOwner().getId().equals(ownerId)) {
            throw new ForbiddenException("TRIP_ACCESS_DENIED", "You can only update trips for your own trucks.");
        }
        if (trip.getStatus() == TripStatus.COMPLETED || trip.getStatus() == TripStatus.CANCELLED) {
            throw new ConflictException(
                    "TRIP_NOT_EDITABLE",
                    "Cannot update a trip that is " + trip.getStatus() + "."
            );
        }
        if (trip.getStatus() == TripStatus.IN_PROGRESS) {
            throw new ConflictException(
                    "TRIP_IN_PROGRESS",
                    "Cannot modify trip schedule or capacity while the trip is IN_PROGRESS."
            );
        }
        if (request.version() != null && !request.version().equals(trip.getVersion())) {
            throw new ConflictException(
                    "CONCURRENT_MODIFICATION",
                    "This trip was modified by another request. Please refresh and try again."
            );
        }

        validateSchedule(request.departureTime(), request.estimatedArrivalTime(), true);

        BigDecimal newMaxWeight = request.maxWeightKg() != null ? request.maxWeightKg() : trip.getMaxWeightKg();
        validateWeightWithinTruck(newMaxWeight, trip.getTruck().getMaxWeightKg());
        if (newMaxWeight.compareTo(trip.getReservedWeightKg()) < 0) {
            throw new ConflictException(
                    "CAPACITY_BELOW_RESERVED",
                    "Trip max weight cannot be reduced below already reserved weight (" + trip.getReservedWeightKg() + " kg)."
            );
        }

        BigDecimal newMaxVolume = request.maxVolumeM3() != null ? request.maxVolumeM3() : trip.getMaxVolumeM3();
        validateVolumeWithinTruck(newMaxVolume, trip.getTruck().getMaxVolumeM3());
        if (newMaxVolume != null && newMaxVolume.compareTo(trip.getReservedVolumeM3()) < 0) {
            throw new ConflictException(
                    "CAPACITY_BELOW_RESERVED",
                    "Trip max volume cannot be reduced below already reserved volume (" + trip.getReservedVolumeM3() + " m3)."
            );
        }

        trip.setMaxDeviationKm(request.maxDeviationKm());
        trip.setMaxWeightKg(newMaxWeight);
        trip.setMaxVolumeM3(newMaxVolume);
        trip.setDepartureTime(request.departureTime());
        trip.setEstimatedArrivalTime(request.estimatedArrivalTime());
        if (request.returnTrip() != null) {
            trip.setReturnTrip(request.returnTrip());
        }
        trip.setNotes(trimToNull(request.notes()));
        trip.setStatus(recalculatePreDepartureStatus(trip));

        return TripMapper.toResponse(tripRepository.saveAndFlush(trip));
    }

    @Transactional
    public TripResponse cancelTrip(Long tripId, Long currentUserId, UserRole role) {
        Trip trip = tripRepository.findByIdForUpdate(tripId)
                .orElseThrow(() -> new ResourceNotFoundException("TRIP_NOT_FOUND", "Trip not found."));

        if (role != UserRole.ADMIN && !trip.getTruck().getOwner().getId().equals(currentUserId)) {
            throw new ForbiddenException("TRIP_ACCESS_DENIED", "You do not have permission to cancel this trip.");
        }
        if (trip.getStatus() == TripStatus.CANCELLED) {
            throw new ConflictException("TRIP_ALREADY_CANCELLED", "Trip is already cancelled.");
        }
        if (trip.getStatus() == TripStatus.COMPLETED || trip.getStatus() == TripStatus.IN_PROGRESS) {
            throw new ConflictException(
                    "TRIP_CANNOT_BE_CANCELLED",
                    "Cannot cancel a trip in status " + trip.getStatus() + "."
            );
        }
        if (bookingRepository.existsByTripIdAndStatusIn(tripId, ACTIVE_BOOKING_STATUSES)) {
            throw new ConflictException(
                    "TRIP_HAS_ACTIVE_BOOKINGS",
                    "Cannot cancel trip while active bookings exist. Resolve or cancel bookings first."
            );
        }

        trip.setStatus(TripStatus.CANCELLED);
        return TripMapper.toResponse(tripRepository.saveAndFlush(trip));
    }

    private Trip loadTrip(Long tripId) {
        return tripRepository.findById(tripId)
                .orElseThrow(() -> new ResourceNotFoundException("TRIP_NOT_FOUND", "Trip not found."));
    }

    private void validateSchedule(Instant departureTime, Instant arrivalTime, boolean requireFutureDeparture) {
        if (!arrivalTime.isAfter(departureTime)) {
            throw new BusinessRuleException(
                    "INVALID_TRIP_TIMES",
                    "Estimated arrival time must be after departure time."
            );
        }
        if (requireFutureDeparture && !departureTime.isAfter(Instant.now(clock))) {
            throw new BusinessRuleException(
                    "DEPARTURE_IN_PAST",
                    "Departure time must be in the future."
            );
        }
    }

    private static void validateWeightWithinTruck(BigDecimal tripMaxWeight, BigDecimal truckMaxWeight) {
        if (tripMaxWeight.compareTo(truckMaxWeight) > 0) {
            throw new BusinessRuleException(
                    "CAPACITY_EXCEEDS_TRUCK",
                    "Trip max weight (" + tripMaxWeight + " kg) cannot exceed truck capacity (" + truckMaxWeight + " kg)."
            );
        }
    }

    private static void validateVolumeWithinTruck(BigDecimal tripMaxVolume, BigDecimal truckMaxVolume) {
        if (tripMaxVolume != null && truckMaxVolume != null && tripMaxVolume.compareTo(truckMaxVolume) > 0) {
            throw new BusinessRuleException(
                    "CAPACITY_EXCEEDS_TRUCK",
                    "Trip max volume (" + tripMaxVolume + " m3) cannot exceed truck capacity (" + truckMaxVolume + " m3)."
            );
        }
    }

    private static TripStatus recalculatePreDepartureStatus(Trip trip) {
        if (trip.getReservedWeightKg().compareTo(BigDecimal.ZERO) == 0) {
            return TripStatus.SCHEDULED;
        }
        if (trip.getReservedWeightKg().compareTo(trip.getMaxWeightKg()) >= 0) {
            return TripStatus.FULLY_BOOKED;
        }
        return TripStatus.PARTIALLY_BOOKED;
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static Pageable buildPageable(int page, int size, String sortBy, String sortDir, String defaultSort) {
        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);
        String safeSort = ALLOWED_SORT_FIELDS.contains(sortBy) ? sortBy : defaultSort;
        Sort.Direction direction = "desc".equalsIgnoreCase(sortDir) ? Sort.Direction.DESC : Sort.Direction.ASC;
        return PageRequest.of(safePage, safeSize, Sort.by(direction, safeSort));
    }
}

