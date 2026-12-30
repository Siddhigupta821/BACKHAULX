package com.backhaulx.integration.routing;

import java.math.BigDecimal;

/** Result of a route distance/duration lookup with explicit source attribution. */
public record RouteEstimate(
        BigDecimal distanceKm,
        int durationMinutes,
        RouteSource source
) {
}

