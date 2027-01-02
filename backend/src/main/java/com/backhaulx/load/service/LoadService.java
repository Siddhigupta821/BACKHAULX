package com.backhaulx.load.service;

import com.backhaulx.booking.repository.BookingItemRepository;
import com.backhaulx.common.dto.PageResponse;
import com.backhaulx.common.exception.BusinessRuleException;
import com.backhaulx.common.exception.ConflictException;
import com.backhaulx.common.exception.ForbiddenException;
import com.backhaulx.common.exception.ResourceNotFoundException;
import com.backhaulx.common.geo.GeoPoint;
import com.backhaulx.integration.routing.RouteEstimate;
import com.backhaulx.integration.routing.RoutingPort;
import com.backhaulx.load.dto.CreateLoadRequest;
import com.backhaulx.load.dto.LoadResponse;
import com.backhaulx.load.dto.UpdateLoadRequest;
import com.backhaulx.load.entity.LoadRequest;
import com.backhaulx.load.entity.LoadStatus;
import com.backhaulx.load.entity.SpecialHandling;
import com.backhaulx.load.mapper.LoadMapper;
import com.backhaulx.load.repository.LoadRequestRepository;
import com.backhaulx.user.entity.User;
import com.backhaulx.user.entity.UserRole;
import com.backhaulx.user.repository.UserRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Business logic for shipper load requests, validation, ownership checks,
 * optimistic concurrency protection, and safe cancellation.
 */
@Service
public class LoadService {

    private static final int MAX_PAGE_SIZE = 100;
    private static final BigDecimal CM3_PER_M3 = new BigDecimal("1000000");
    private static final BigDecimal MIN_VOLUME_M3 = new BigDecimal("0.001");
    private static final Set<String> ALLOWED_SORT_FIELDS = Set.of(
            "id", "weightKg", "volumeM3", "pickupDeadline", "deliveryDeadline", "status", "createdAt"
    );

    private final LoadRequestRepository loadRequestRepository;
    private final UserRepository userRepository;
    private final BookingItemRepository bookingItemRepository;
    private final RoutingPort routingPort;
    private final Clock clock;

    public LoadService(
            LoadRequestRepository loadRequestRepository,
            UserRepository userRepository,
            BookingItemRepository bookingItemRepository,
            RoutingPort routingPort,
            Clock clock
    ) {
        this.loadRequestRepository = loadRequestRepository;
        this.userRepository = userRepository;
        this.bookingItemRepository = bookingItemRepository;
        this.routingPort = routingPort;
        this.clock = clock;
    }

    @Transactional
    public LoadResponse createLoad(Long shipperId, CreateLoadRequest request) {
        User shipper = userRepository.findById(shipperId)
                .orElseThrow(() -> new ResourceNotFoundException("USER_NOT_FOUND", "User not found."));

        validatePositiveWeight(request.weightKg());
        validateDeadlines(request.pickupDeadline(), request.deliveryDeadline());
        BigDecimal computedVolume = resolveVolume(
                request.lengthCm(), request.widthCm(), request.heightCm(), request.volumeM3()
        );
        String normalizedHandling = normalizeSpecialHandling(request.specialHandling());
        validatePerishableRules(Boolean.TRUE.equals(request.perishable()), request.maxTransitHours());

        RouteEstimate estimate = routingPort.estimateRoute(
                new GeoPoint(request.pickupLat(), request.pickupLng()),
                new GeoPoint(request.dropLat(), request.dropLng())
        );

        LoadRequest load = new LoadRequest(
                shipper,
                request.title().trim(),
                request.pickupName().trim(),
                request.pickupAddress().trim(),
                request.pickupLat(),
                request.pickupLng(),
                request.dropName().trim(),
                request.dropAddress().trim(),
                request.dropLat(),
                request.dropLng(),
                estimate.distanceKm(),
                request.productCategory(),
                request.weightKg(),
                request.pickupDeadline(),
                request.deliveryDeadline()
        );
        load.setDescription(trimToNull(request.description()));
        load.setLengthCm(request.lengthCm());
        load.setWidthCm(request.widthCm());
        load.setHeightCm(request.heightCm());
        load.setVolumeM3(computedVolume);
        load.setPerishable(Boolean.TRUE.equals(request.perishable()));
        load.setMaxTransitHours(request.maxTransitHours());
        load.setSpecialHandling(normalizedHandling);
        load.setStatus(LoadStatus.OPEN);

        return LoadMapper.toResponse(loadRequestRepository.saveAndFlush(load));
    }

    @Transactional(readOnly = true)
    public PageResponse<LoadResponse> getMyLoads(
            Long shipperId,
            LoadStatus status,
            int page,
            int size,
            String sortBy,
            String sortDir
    ) {
        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);
        String safeSort = ALLOWED_SORT_FIELDS.contains(sortBy) ? sortBy : "createdAt";
        Sort.Direction direction = "asc".equalsIgnoreCase(sortDir) ? Sort.Direction.ASC : Sort.Direction.DESC;
        Pageable pageable = PageRequest.of(safePage, safeSize, Sort.by(direction, safeSort));

        return PageResponse.from(
                loadRequestRepository.findByShipperIdAndOptionalStatus(shipperId, status, pageable)
                        .map(LoadMapper::toResponse)
        );
    }

    @Transactional(readOnly = true)
    public LoadResponse getLoadById(Long loadId, Long currentUserId, UserRole role) {
        LoadRequest load = loadRequestRepository.findById(loadId)
                .orElseThrow(() -> new ResourceNotFoundException("LOAD_NOT_FOUND", "Load request not found."));
        if (role != UserRole.ADMIN && !load.getShipper().getId().equals(currentUserId)) {
            throw new ForbiddenException("LOAD_ACCESS_DENIED", "You do not have permission to view this load request.");
        }
        return LoadMapper.toResponse(load);
    }

    @Transactional
    public LoadResponse updateLoad(Long loadId, Long shipperId, UpdateLoadRequest request) {
        LoadRequest load = loadRequestRepository.findByIdForUpdate(loadId)
                .orElseThrow(() -> new ResourceNotFoundException("LOAD_NOT_FOUND", "Load request not found."));

        if (!load.getShipper().getId().equals(shipperId)) {
            throw new ForbiddenException("LOAD_ACCESS_DENIED", "You can only update your own load requests.");
        }
        if (load.getStatus() != LoadStatus.OPEN) {
            throw new ConflictException(
                    "LOAD_NOT_EDITABLE",
                    "Only OPEN load requests can be edited (current status: " + load.getStatus() + ")."
            );
        }
        if (bookingItemRepository.existsByActiveLoadGuard(loadId)) {
            throw new ConflictException(
                    "LOAD_HAS_ACTIVE_BOOKING",
                    "Cannot modify a load request that belongs to an active booking."
            );
        }
        if (request.version() != null && !request.version().equals(load.getVersion())) {
            throw new ConflictException(
                    "CONCURRENT_MODIFICATION",
                    "This load request was modified by another request. Please refresh and try again."
            );
        }

        validatePositiveWeight(request.weightKg());
        validateDeadlines(request.pickupDeadline(), request.deliveryDeadline());
        BigDecimal computedVolume = resolveVolume(
                request.lengthCm(), request.widthCm(), request.heightCm(), request.volumeM3()
        );
        String normalizedHandling = normalizeSpecialHandling(request.specialHandling());
        validatePerishableRules(Boolean.TRUE.equals(request.perishable()), request.maxTransitHours());

        boolean coordsChanged = load.getPickupLat().compareTo(request.pickupLat()) != 0
                || load.getPickupLng().compareTo(request.pickupLng()) != 0
                || load.getDropLat().compareTo(request.dropLat()) != 0
                || load.getDropLng().compareTo(request.dropLng()) != 0;

        if (coordsChanged) {
            RouteEstimate estimate = routingPort.estimateRoute(
                    new GeoPoint(request.pickupLat(), request.pickupLng()),
                    new GeoPoint(request.dropLat(), request.dropLng())
            );
            load.setDirectDistanceKm(estimate.distanceKm());
        }

        load.setTitle(request.title().trim());
        load.setPickupName(request.pickupName().trim());
        load.setPickupAddress(request.pickupAddress().trim());
        load.setPickupLat(request.pickupLat());
        load.setPickupLng(request.pickupLng());
        load.setDropName(request.dropName().trim());
        load.setDropAddress(request.dropAddress().trim());
        load.setDropLat(request.dropLat());
        load.setDropLng(request.dropLng());
        load.setProductCategory(request.productCategory());
        load.setDescription(trimToNull(request.description()));
        load.setWeightKg(request.weightKg());
        load.setLengthCm(request.lengthCm());
        load.setWidthCm(request.widthCm());
        load.setHeightCm(request.heightCm());
        load.setVolumeM3(computedVolume);
        load.setPerishable(Boolean.TRUE.equals(request.perishable()));
        load.setMaxTransitHours(request.maxTransitHours());
        load.setSpecialHandling(normalizedHandling);
        load.setPickupDeadline(request.pickupDeadline());
        load.setDeliveryDeadline(request.deliveryDeadline());

        return LoadMapper.toResponse(loadRequestRepository.saveAndFlush(load));
    }

    @Transactional
    public LoadResponse cancelLoad(Long loadId, Long currentUserId, UserRole role) {
        LoadRequest load = loadRequestRepository.findByIdForUpdate(loadId)
                .orElseThrow(() -> new ResourceNotFoundException("LOAD_NOT_FOUND", "Load request not found."));

        if (role != UserRole.ADMIN && !load.getShipper().getId().equals(currentUserId)) {
            throw new ForbiddenException("LOAD_ACCESS_DENIED", "You do not have permission to cancel this load request.");
        }
        if (load.getStatus() == LoadStatus.CANCELLED) {
            throw new ConflictException("LOAD_ALREADY_CANCELLED", "Load request is already cancelled.");
        }
        if (load.getStatus() != LoadStatus.OPEN) {
            throw new ConflictException(
                    "LOAD_CANNOT_BE_CANCELLED",
                    "Only OPEN load requests can be cancelled directly (current status: " + load.getStatus() + ")."
            );
        }
        if (bookingItemRepository.existsByActiveLoadGuard(loadId)) {
            throw new ConflictException(
                    "LOAD_HAS_ACTIVE_BOOKING",
                    "Cannot cancel load request while it is part of an active booking."
            );
        }

        load.setStatus(LoadStatus.CANCELLED);
        return LoadMapper.toResponse(loadRequestRepository.saveAndFlush(load));
    }

    private void validatePositiveWeight(BigDecimal weightKg) {
        if (weightKg == null || weightKg.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BusinessRuleException("INVALID_WEIGHT", "Weight must be greater than 0.");
        }
    }

    private void validateDeadlines(Instant pickupDeadline, Instant deliveryDeadline) {
        if (pickupDeadline == null || deliveryDeadline == null) {
            throw new BusinessRuleException("INVALID_DEADLINES", "Pickup and delivery deadlines are required.");
        }
        if (!pickupDeadline.isAfter(Instant.now(clock))) {
            throw new BusinessRuleException("PICKUP_DEADLINE_IN_PAST", "Pickup deadline must be in the future.");
        }
        if (!deliveryDeadline.isAfter(pickupDeadline)) {
            throw new BusinessRuleException(
                    "INVALID_DEADLINES",
                    "Delivery deadline must be later than pickup deadline."
            );
        }
    }

    private BigDecimal resolveVolume(
            BigDecimal lengthCm,
            BigDecimal widthCm,
            BigDecimal heightCm,
            BigDecimal explicitVolumeM3
    ) {
        int presentCount = (lengthCm != null ? 1 : 0)
                + (widthCm != null ? 1 : 0)
                + (heightCm != null ? 1 : 0);

        if (presentCount > 0 && presentCount < 3) {
            throw new BusinessRuleException(
                    "INCOMPLETE_DIMENSIONS",
                    "Provide length, width, and height together when specifying dimensions."
            );
        }
        if (presentCount == 3) {
            if (lengthCm.compareTo(BigDecimal.ZERO) <= 0
                    || widthCm.compareTo(BigDecimal.ZERO) <= 0
                    || heightCm.compareTo(BigDecimal.ZERO) <= 0) {
                throw new BusinessRuleException("INVALID_DIMENSIONS", "Dimensions must all be greater than 0.");
            }
            BigDecimal computed = lengthCm.multiply(widthCm)
                    .multiply(heightCm)
                    .divide(CM3_PER_M3, 3, RoundingMode.HALF_UP);
            return computed.compareTo(MIN_VOLUME_M3) < 0 ? MIN_VOLUME_M3 : computed;
        }
        if (explicitVolumeM3 != null && explicitVolumeM3.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BusinessRuleException("INVALID_VOLUME", "Volume must be greater than 0.");
        }
        return explicitVolumeM3;
    }

    private void validatePerishableRules(boolean perishable, Integer maxTransitHours) {
        if (maxTransitHours != null && maxTransitHours <= 0) {
            throw new BusinessRuleException("INVALID_TRANSIT_HOURS", "Max transit hours must be greater than 0.");
        }
        if (!perishable && maxTransitHours != null) {
            throw new BusinessRuleException(
                    "TRANSIT_HOURS_NOT_APPLICABLE",
                    "Max transit hours should only be set for perishable shipments."
            );
        }
    }

    static String normalizeSpecialHandling(String rawHandling) {
        if (rawHandling == null || rawHandling.isBlank()) {
            return null;
        }
        Set<String> normalized = Arrays.stream(rawHandling.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .map(String::toUpperCase)
                .map(token -> {
                    try {
                        return SpecialHandling.valueOf(token).name();
                    } catch (IllegalArgumentException ex) {
                        throw new BusinessRuleException(
                                "INVALID_SPECIAL_HANDLING",
                                "Unknown special handling flag: " + token
                        );
                    }
                })
                .collect(Collectors.toCollection(LinkedHashSet::new));
        return normalized.isEmpty() ? null : String.join(",", normalized);
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}

