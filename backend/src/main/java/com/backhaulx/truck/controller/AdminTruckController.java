package com.backhaulx.truck.controller;

import com.backhaulx.common.dto.PageResponse;
import com.backhaulx.truck.dto.TruckResponse;
import com.backhaulx.truck.service.TruckService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin/trucks")
@PreAuthorize("hasRole('ADMIN')")
public class AdminTruckController {

    private final TruckService truckService;

    public AdminTruckController(TruckService truckService) {
        this.truckService = truckService;
    }

    @GetMapping("/pending")
    public ResponseEntity<PageResponse<TruckResponse>> listPendingTrucks(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return ResponseEntity.ok(truckService.listPendingTrucks(page, size));
    }

    @PatchMapping("/{id}/verify")
    public ResponseEntity<TruckResponse> verifyTruck(@PathVariable Long id) {
        return ResponseEntity.ok(truckService.verifyTruck(id));
    }

    @PatchMapping("/{id}/reject")
    public ResponseEntity<TruckResponse> rejectTruck(@PathVariable Long id) {
        return ResponseEntity.ok(truckService.rejectTruck(id));
    }
}

