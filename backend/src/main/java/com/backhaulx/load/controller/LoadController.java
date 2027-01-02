package com.backhaulx.load.controller;

import com.backhaulx.common.dto.PageResponse;
import com.backhaulx.load.dto.CreateLoadRequest;
import com.backhaulx.load.dto.LoadResponse;
import com.backhaulx.load.dto.UpdateLoadRequest;
import com.backhaulx.load.entity.LoadStatus;
import com.backhaulx.load.service.LoadService;
import com.backhaulx.security.AuthenticatedUser;
import com.backhaulx.security.SecurityUtils;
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
@RequestMapping("/api/v1/loads")
public class LoadController {

    private final LoadService loadService;

    public LoadController(LoadService loadService) {
        this.loadService = loadService;
    }

    @PostMapping
    @PreAuthorize("hasRole('SHIPPER')")
    public ResponseEntity<LoadResponse> createLoad(@Valid @RequestBody CreateLoadRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(loadService.createLoad(SecurityUtils.getCurrentUserId(), request));
    }

    @GetMapping("/my")
    @PreAuthorize("hasRole('SHIPPER')")
    public ResponseEntity<PageResponse<LoadResponse>> getMyLoads(
            @RequestParam(required = false) LoadStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "createdAt") String sortBy,
            @RequestParam(defaultValue = "desc") String sortDir
    ) {
        return ResponseEntity.ok(loadService.getMyLoads(
                SecurityUtils.getCurrentUserId(), status, page, size, sortBy, sortDir
        ));
    }

    @GetMapping("/{id}")
    public ResponseEntity<LoadResponse> getLoadById(@PathVariable Long id) {
        AuthenticatedUser current = SecurityUtils.getCurrentUser();
        return ResponseEntity.ok(loadService.getLoadById(id, current.getId(), current.getRole()));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('SHIPPER')")
    public ResponseEntity<LoadResponse> updateLoad(
            @PathVariable Long id,
            @Valid @RequestBody UpdateLoadRequest request
    ) {
        return ResponseEntity.ok(loadService.updateLoad(id, SecurityUtils.getCurrentUserId(), request));
    }

    @PatchMapping("/{id}/cancel")
    public ResponseEntity<LoadResponse> cancelLoad(@PathVariable Long id) {
        AuthenticatedUser current = SecurityUtils.getCurrentUser();
        return ResponseEntity.ok(loadService.cancelLoad(id, current.getId(), current.getRole()));
    }
}

