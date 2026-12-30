package com.backhaulx.common.geo;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Pure Java great-circle distance calculator using the Haversine formula.
 *
 * <p>Returns straight-line air distance (km). Do not present this directly as road distance
 * without explicitly applying a road-circuity fallback factor and marking the source.
 */
public final class HaversineCalculator {

    private static final double EARTH_RADIUS_KM = 6371.0;

    private HaversineCalculator() {
    }

    public static BigDecimal straightLineKm(GeoPoint from, GeoPoint to) {
        double lat1 = Math.toRadians(from.lat().doubleValue());
        double lat2 = Math.toRadians(to.lat().doubleValue());
        double dLat = Math.toRadians(to.lat().doubleValue() - from.lat().doubleValue());
        double dLng = Math.toRadians(to.lng().doubleValue() - from.lng().doubleValue());

        double sinHalfLat = Math.sin(dLat / 2.0);
        double sinHalfLng = Math.sin(dLng / 2.0);
        double a = sinHalfLat * sinHalfLat
                + Math.cos(lat1) * Math.cos(lat2) * sinHalfLng * sinHalfLng;
        double c = 2.0 * Math.atan2(Math.sqrt(a), Math.sqrt(Math.max(0.0, 1.0 - a)));

        return BigDecimal.valueOf(EARTH_RADIUS_KM * c).setScale(2, RoundingMode.HALF_UP);
    }
}

