package com.backhaulx.integration.routing;

import com.backhaulx.common.geo.GeoPoint;
import com.backhaulx.common.geo.HaversineCalculator;
import java.math.BigDecimal;
import java.math.RoundingMode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * DB-cached routing fallback adapter using Haversine straight-line distance multiplied by a
 * configurable road-circuity factor, explicitly labeled {@link RouteSource#HAVERSINE_FALLBACK}.
 *
 * <p>Limitation: Does not call live OSRM road routing yet (planned for Phase 12).
 */
@Service
public class FallbackRoutingAdapter implements RoutingPort {

    private static final BigDecimal MIN_DISTANCE_KM = new BigDecimal("0.10");

    private final RouteCacheRepository routeCacheRepository;
    private final BigDecimal circuityFactor;
    private final BigDecimal avgSpeedKmph;

    public FallbackRoutingAdapter(
            RouteCacheRepository routeCacheRepository,
            @Value("${backhaulx.routing.circuity-factor:1.28}") BigDecimal circuityFactor,
            @Value("${backhaulx.routing.avg-speed-kmph:50.0}") BigDecimal avgSpeedKmph
    ) {
        this.routeCacheRepository = routeCacheRepository;
        this.circuityFactor = circuityFactor;
        this.avgSpeedKmph = avgSpeedKmph;
    }

    @Override
    @Transactional
    public RouteEstimate estimateRoute(GeoPoint origin, GeoPoint destination) {
        BigDecimal fromLatR = roundCoord(origin.lat());
        BigDecimal fromLngR = roundCoord(origin.lng());
        BigDecimal toLatR = roundCoord(destination.lat());
        BigDecimal toLngR = roundCoord(destination.lng());

        return routeCacheRepository
                .findByFromLatRAndFromLngRAndToLatRAndToLngR(fromLatR, fromLngR, toLatR, toLngR)
                .map(cached -> new RouteEstimate(cached.getDistanceKm(), cached.getDurationMin(), cached.getSource()))
                .orElseGet(() -> computeAndCacheFallback(origin, destination, fromLatR, fromLngR, toLatR, toLngR));
    }

    private RouteEstimate computeAndCacheFallback(
            GeoPoint origin,
            GeoPoint destination,
            BigDecimal fromLatR,
            BigDecimal fromLngR,
            BigDecimal toLatR,
            BigDecimal toLngR
    ) {
        BigDecimal straightKm = HaversineCalculator.straightLineKm(origin, destination);
        BigDecimal estimatedKm = straightKm.multiply(circuityFactor).setScale(2, RoundingMode.HALF_UP);
        if (estimatedKm.compareTo(MIN_DISTANCE_KM) < 0) {
            estimatedKm = MIN_DISTANCE_KM;
        }
        int durationMinutes = Math.max(
                1,
                estimatedKm.multiply(BigDecimal.valueOf(60))
                        .divide(avgSpeedKmph, 0, RoundingMode.CEILING)
                        .intValue()
        );

        RouteCache saved = routeCacheRepository.save(new RouteCache(
                fromLatR, fromLngR, toLatR, toLngR,
                estimatedKm, durationMinutes, RouteSource.HAVERSINE_FALLBACK
        ));
        return new RouteEstimate(saved.getDistanceKm(), saved.getDurationMin(), saved.getSource());
    }

    private static BigDecimal roundCoord(BigDecimal coord) {
        return coord.setScale(3, RoundingMode.HALF_UP);
    }
}

