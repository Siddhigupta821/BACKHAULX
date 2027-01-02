package com.backhaulx.truck.controller;

import com.backhaulx.common.dto.PageResponse;
import com.backhaulx.security.AuthenticatedUser;
import com.backhaulx.security.SecurityUtils;
import com.backhaulx.truck.dto.RegisterTruckRequest;
import com.backhaulx.truck.dto.TruckResponse;
import com.backhaulx.truck.dto.UpdateTruckAvailabilityRequest;
import com.backhaulx.truck.dto.UpdateTruckRequest;
import com.backhaulx.truck.service.TruckService;
import jakarta.validation.Valid;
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
@RequestMapping("/api/v1/trucks")
public class TruckController {

    private final TruckService truckService;

    public TruckController(TruckService truckService) {
        this.truckService = truckService;
    }

    @PostMapping
    @PreAuthorize("hasRole('TRUCK_OWNER')")
    public ResponseEntity<TruckResponse> registerTruck(@Valid @RequestBody RegisterTruckRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(truckService.registerTruck(SecurityUtils.getCurrentUserId(), request));
    }

    @GetMapping("/my")
    @PreAuthorize("hasRole('TRUCK_OWNER')")
    public ResponseEntity<PageResponse<TruckResponse>> getMyTrucks(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "createdAt") String sortBy,
            @RequestParam(defaultValue = "desc") String sortDir
    ) {
        return ResponseEntity.ok(truckService.getMyTrucks(
                SecurityUtils.getCurrentUserId(), page, size, sortBy, sortDir
        ));
    }

    @GetMapping("/{id}")
    public ResponseEntity<TruckResponse> getTruckById(@PathVariable Long id) {
        AuthenticatedUser current = SecurityUtils.getCurrentUser();
        return ResponseEntity.ok(truckService.getTruckById(id, current.getId(), current.getRole()));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('TRUCK_OWNER')")
    public ResponseEntity<TruckResponse> updateTruck(
            @PathVariable Long id,
            @Valid @RequestBody UpdateTruckRequest request
    ) {
        return ResponseEntity.ok(truckService.updateTruck(id, SecurityUtils.getCurrentUserId(), request));
    }

    @PatchMapping("/{id}/availability")
    @PreAuthorize("hasRole('TRUCK_OWNER')")
    public ResponseEntity<TruckResponse> updateAvailability(
            @PathVariable Long id,
            @Valid @RequestBody UpdateTruckAvailabilityRequest request
    ) {
        return ResponseEntity.ok(truckService.updateAvailability(
                id, SecurityUtils.getCurrentUserId(), request
        ));
    }
}

