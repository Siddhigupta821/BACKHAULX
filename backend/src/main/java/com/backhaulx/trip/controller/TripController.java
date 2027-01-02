package com.backhaulx.trip.controller;

import com.backhaulx.common.dto.PageResponse;
import com.backhaulx.security.AuthenticatedUser;
import com.backhaulx.security.SecurityUtils;
import com.backhaulx.trip.dto.PublishTripRequest;
import com.backhaulx.trip.dto.TripResponse;
import com.backhaulx.trip.dto.UpdateTripRequest;
import com.backhaulx.trip.entity.TripStatus;
import com.backhaulx.trip.service.TripService;
import com.backhaulx.truck.entity.VehicleCategory;
import jakarta.validation.Valid;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/trips")
public class TripController {

    private final TripService tripService;

    public TripController(TripService tripService) {
        this.tripService = tripService;
    }

    @PostMapping
    @PreAuthorize("hasRole('TRUCK_OWNER')")
    public ResponseEntity<TripResponse> publishTrip(@Valid @RequestBody PublishTripRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(tripService.publishTrip(SecurityUtils.getCurrentUserId(), request));
    }

    @GetMapping("/my")
    @PreAuthorize("hasRole('TRUCK_OWNER')")
    public ResponseEntity<PageResponse<TripResponse>> getMyTrips(
            @RequestParam(required = false) TripStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "departureTime") String sortBy,
            @RequestParam(defaultValue = "asc") String sortDir
    ) {
        return ResponseEntity.ok(tripService.getMyTrips(
                SecurityUtils.getCurrentUserId(), status, page, size, sortBy, sortDir
        ));
    }

    @GetMapping("/available")
    public ResponseEntity<PageResponse<TripResponse>> searchAvailableTrips(
            @RequestParam(required = false) String origin,
            @RequestParam(required = false) String destination,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate departureDate,
            @RequestParam(required = false) VehicleCategory vehicleCategory,
            @RequestParam(required = false) BigDecimal minAvailableWeight,
            @RequestParam(required = false) BigDecimal minAvailableVolume,
            @RequestParam(required = false) TripStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "departureTime") String sortBy,
            @RequestParam(defaultValue = "asc") String sortDir
    ) {
        return ResponseEntity.ok(tripService.searchAvailableTrips(
                origin, destination, departureDate, vehicleCategory,
                minAvailableWeight, minAvailableVolume, status, page, size, sortBy, sortDir
        ));
    }

    @GetMapping("/{id}")
    public ResponseEntity<TripResponse> getTripById(@PathVariable Long id) {
        return ResponseEntity.ok(tripService.getTripById(id));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('TRUCK_OWNER')")
    public ResponseEntity<TripResponse> updateTrip(
            @PathVariable Long id,
            @Valid @RequestBody UpdateTripRequest request
    ) {
        return ResponseEntity.ok(tripService.updateTrip(id, SecurityUtils.getCurrentUserId(), request));
    }

    @PatchMapping("/{id}/cancel")
    public ResponseEntity<TripResponse> cancelTrip(@PathVariable Long id) {
        AuthenticatedUser current = SecurityUtils.getCurrentUser();
        return ResponseEntity.ok(tripService.cancelTrip(id, current.getId(), current.getRole()));
    }
}

