package com.backhaulx.integration.routing;

import com.backhaulx.common.geo.GeoPoint;

/**
 * Port interface for route distance and duration estimation.
 * Phase 5 provides a DB-cached Haversine circuity fallback adapter; live OSRM integration
 * is planned for Phase 12 without changing callers.
 */
public interface RoutingPort {

    RouteEstimate estimateRoute(GeoPoint origin, GeoPoint destination);
}

