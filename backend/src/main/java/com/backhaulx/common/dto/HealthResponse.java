package com.backhaulx.common.dto;

import java.time.Instant;

/**
 * Immutable response payload for {@code GET /api/v1/health}.
 *
 * <p>Java 21 {@code record} types are ideal for DTOs: concise, immutable, and
 * serialized cleanly to JSON by Jackson.
 */
public record HealthResponse(
        String status,
        String service,
        String version,
        String environment,
        Instant timestamp
) {
}

