package com.backhaulx.common.controller;

import com.backhaulx.common.dto.HealthResponse;
import java.time.Clock;
import java.time.Instant;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Lightweight application health endpoint independent of database connectivity.
 *
 * <p>Use {@code /actuator/health} for full application + MySQL database health checks.
 */
@RestController
@RequestMapping("/api/v1/health")
public class HealthController {

    private final Clock clock;
    private final Environment environment;
    private final String serviceName;
    private final String appVersion;

    public HealthController(
            Clock clock,
            Environment environment,
            @Value("${spring.application.name:backhaulx-backend}") String serviceName,
            @Value("${info.app.version:0.1.0-SNAPSHOT}") String appVersion
    ) {
        this.clock = clock;
        this.environment = environment;
        this.serviceName = serviceName;
        this.appVersion = appVersion;
    }

    @GetMapping
    public ResponseEntity<HealthResponse> checkHealth() {
        String[] activeProfiles = environment.getActiveProfiles();
        String activeEnvironment = activeProfiles.length > 0
                ? String.join(",", activeProfiles)
                : "default";

        HealthResponse response = new HealthResponse(
                "UP",
                serviceName,
                appVersion,
                activeEnvironment,
                Instant.now(clock)
        );
        return ResponseEntity.ok(response);
    }
}

