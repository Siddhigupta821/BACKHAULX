package com.backhaulx.truck.service;

import com.backhaulx.booking.entity.BookingStatus;
import com.backhaulx.booking.repository.BookingRepository;
import com.backhaulx.common.cargo.CargoCategory;
import com.backhaulx.common.dto.PageResponse;
import com.backhaulx.common.exception.BusinessRuleException;
import com.backhaulx.common.exception.ConflictException;
import com.backhaulx.common.exception.ForbiddenException;
import com.backhaulx.common.exception.ResourceNotFoundException;
import com.backhaulx.trip.entity.TripStatus;
import com.backhaulx.trip.repository.TripRepository;
import com.backhaulx.truck.dto.RegisterTruckRequest;
import com.backhaulx.truck.dto.TruckResponse;
import com.backhaulx.truck.dto.UpdateTruckAvailabilityRequest;
import com.backhaulx.truck.dto.UpdateTruckRequest;
import com.backhaulx.truck.entity.Truck;
import com.backhaulx.truck.entity.TruckAvailabilityStatus;
import com.backhaulx.truck.entity.VerificationStatus;
import com.backhaulx.truck.mapper.TruckMapper;
import com.backhaulx.truck.repository.TruckRepository;
import com.backhaulx.user.entity.User;
import com.backhaulx.user.entity.UserRole;
import com.backhaulx.user.repository.UserRepository;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Business logic for truck registration, ownership checks, availability guards,
 * and admin verification lifecycle.
 */
@Service
public class TruckService {

    private static final int MAX_PAGE_SIZE = 100;
    private static final Set<String> ALLOWED_SORT_FIELDS = Set.of(
            "id", "registrationNumber", "vehicleCategory", "maxWeightKg", "verificationStatus", "createdAt"
    );
    private static final List<TripStatus> ACTIVE_TRIP_STATUSES = List.of(
            TripStatus.SCHEDULED,
            TripStatus.PARTIALLY_BOOKED,
            TripStatus.FULLY_BOOKED,
            TripStatus.IN_PROGRESS
    );
    private static final List<BookingStatus> ACTIVE_BOOKING_STATUSES = List.of(
            BookingStatus.PENDING_APPROVAL,
            BookingStatus.CONFIRMED,
            BookingStatus.PICKED_UP,
            BookingStatus.IN_TRANSIT,
            BookingStatus.DISPUTED
    );

    private final TruckRepository truckRepository;
    private final UserRepository userRepository;
    private final TripRepository tripRepository;
    private final BookingRepository bookingRepository;

    public TruckService(
            TruckRepository truckRepository,
            UserRepository userRepository,
            TripRepository tripRepository,
            BookingRepository bookingRepository
    ) {
        this.truckRepository = truckRepository;
        this.userRepository = userRepository;
        this.tripRepository = tripRepository;
        this.bookingRepository = bookingRepository;
    }

    @Transactional
    public TruckResponse registerTruck(Long ownerId, RegisterTruckRequest request) {
        User owner = userRepository.findById(ownerId)
                .orElseThrow(() -> new ResourceNotFoundException("USER_NOT_FOUND", "User not found."));

        String normalizedRegNo = normalizeRegNo(request.registrationNumber());
        if (truckRepository.existsByRegistrationNumber(normalizedRegNo)) {
            throw new ConflictException(
                    "REGISTRATION_ALREADY_EXISTS",
                    "A truck with registration number " + normalizedRegNo + " already exists."
            );
        }

        String normalizedCargo = normalizeCargoCategories(request.allowedCargoCategories());

        Truck truck = new Truck(
                owner,
                normalizedRegNo,
                request.vehicleCategory(),
                request.maxWeightKg(),
                normalizedCargo
        );
        truck.setMaxVolumeM3(request.maxVolumeM3());
        // Always start unverified; only ADMIN can verify or reject
        truck.setVerificationStatus(VerificationStatus.PENDING);
        truck.setAvailabilityStatus(TruckAvailabilityStatus.AVAILABLE);

        return TruckMapper.toResponse(truckRepository.save(truck));
    }

    @Transactional(readOnly = true)
    public PageResponse<TruckResponse> getMyTrucks(Long ownerId, int page, int size, String sortBy, String sortDir) {
        Pageable pageable = buildPageable(page, size, sortBy, sortDir);
        return PageResponse.from(truckRepository.findByOwnerId(ownerId, pageable).map(TruckMapper::toResponse));
    }

    @Transactional(readOnly = true)
    public TruckResponse getTruckById(Long truckId, Long currentUserId, UserRole role) {
        Truck truck = loadTruck(truckId);
        if (role != UserRole.ADMIN && !truck.getOwner().getId().equals(currentUserId)) {
            throw new ForbiddenException("TRUCK_ACCESS_DENIED", "You do not have permission to view this truck.");
        }
        return TruckMapper.toResponse(truck);
    }

    @Transactional
    public TruckResponse updateTruck(Long truckId, Long ownerId, UpdateTruckRequest request) {
        Truck truck = loadTruck(truckId);
        assertOwner(truck, ownerId);

        if (tripRepository.existsByTruckIdAndStatusIn(truckId, ACTIVE_TRIP_STATUSES)
                || bookingRepository.existsByTruckIdAndStatusIn(truckId, ACTIVE_BOOKING_STATUSES)) {
            throw new ConflictException(
                    "TRUCK_HAS_ACTIVE_COMMITMENTS",
                    "Cannot modify truck details while it has active trips or bookings."
            );
        }

        truck.setVehicleCategory(request.vehicleCategory());
        truck.setMaxWeightKg(request.maxWeightKg());
        truck.setMaxVolumeM3(request.maxVolumeM3());
        truck.setAllowedCargoCategories(normalizeCargoCategories(request.allowedCargoCategories()));

        return TruckMapper.toResponse(truckRepository.save(truck));
    }

    @Transactional
    public TruckResponse updateAvailability(
            Long truckId,
            Long ownerId,
            UpdateTruckAvailabilityRequest request
    ) {
        Truck truck = loadTruck(truckId);
        assertOwner(truck, ownerId);

        TruckAvailabilityStatus targetStatus = request.availabilityStatus();
        if (targetStatus != TruckAvailabilityStatus.AVAILABLE) {
            if (tripRepository.existsByTruckIdAndStatusIn(truckId, ACTIVE_TRIP_STATUSES)
                    || bookingRepository.existsByTruckIdAndStatusIn(truckId, ACTIVE_BOOKING_STATUSES)) {
                throw new ConflictException(
                        "TRUCK_HAS_ACTIVE_COMMITMENTS",
                        "Cannot mark truck as " + targetStatus + " while it has active trips or bookings."
                );
            }
        }

        truck.setAvailabilityStatus(targetStatus);
        return TruckMapper.toResponse(truckRepository.save(truck));
    }

    @Transactional(readOnly = true)
    public PageResponse<TruckResponse> listPendingTrucks(int page, int size) {
        Pageable pageable = PageRequest.of(
                Math.max(page, 0),
                Math.min(Math.max(size, 1), MAX_PAGE_SIZE),
                Sort.by(Sort.Direction.ASC, "createdAt")
        );
        return PageResponse.from(
                truckRepository.findByVerificationStatus(VerificationStatus.PENDING, pageable)
                        .map(TruckMapper::toResponse)
        );
    }

    @Transactional
    public TruckResponse verifyTruck(Long truckId) {
        Truck truck = loadTruck(truckId);
        if (truck.getVerificationStatus() == VerificationStatus.VERIFIED) {
            throw new ConflictException("TRUCK_ALREADY_VERIFIED", "Truck is already verified.");
        }
        truck.setVerificationStatus(VerificationStatus.VERIFIED);
        return TruckMapper.toResponse(truckRepository.save(truck));
    }

    @Transactional
    public TruckResponse rejectTruck(Long truckId) {
        Truck truck = loadTruck(truckId);
        if (truck.getVerificationStatus() == VerificationStatus.REJECTED) {
            throw new ConflictException("TRUCK_ALREADY_REJECTED", "Truck is already rejected.");
        }
        if (tripRepository.existsByTruckIdAndStatusIn(truckId, ACTIVE_TRIP_STATUSES)
                || bookingRepository.existsByTruckIdAndStatusIn(truckId, ACTIVE_BOOKING_STATUSES)) {
            throw new ConflictException(
                    "TRUCK_HAS_ACTIVE_COMMITMENTS",
                    "Cannot reject truck while it has active trips or bookings."
            );
        }
        truck.setVerificationStatus(VerificationStatus.REJECTED);
        return TruckMapper.toResponse(truckRepository.save(truck));
    }

    private Truck loadTruck(Long truckId) {
        return truckRepository.findById(truckId)
                .orElseThrow(() -> new ResourceNotFoundException("TRUCK_NOT_FOUND", "Truck not found."));
    }

    private static void assertOwner(Truck truck, Long ownerId) {
        if (!truck.getOwner().getId().equals(ownerId)) {
            throw new ForbiddenException("TRUCK_ACCESS_DENIED", "You can only manage trucks that you own.");
        }
    }

    private static String normalizeRegNo(String regNo) {
        return regNo.trim().replaceAll("\\s+", " ").toUpperCase();
    }

    static String normalizeCargoCategories(String rawCategories) {
        Set<String> normalized = Arrays.stream(rawCategories.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .map(String::toUpperCase)
                .map(token -> {
                    try {
                        return CargoCategory.valueOf(token).name();
                    } catch (IllegalArgumentException ex) {
                        throw new BusinessRuleException(
                                "INVALID_CARGO_CATEGORY",
                                "Unknown cargo category: " + token
                        );
                    }
                })
                .collect(Collectors.toCollection(LinkedHashSet::new));

        if (normalized.isEmpty()) {
            throw new BusinessRuleException(
                    "INVALID_CARGO_CATEGORY",
                    "At least one valid cargo category must be specified."
            );
        }
        return String.join(",", normalized);
    }

    private static Pageable buildPageable(int page, int size, String sortBy, String sortDir) {
        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);
        String safeSort = ALLOWED_SORT_FIELDS.contains(sortBy) ? sortBy : "createdAt";
        Sort.Direction direction = "asc".equalsIgnoreCase(sortDir) ? Sort.Direction.ASC : Sort.Direction.DESC;
        return PageRequest.of(safePage, safeSize, Sort.by(direction, safeSort));
    }
}

