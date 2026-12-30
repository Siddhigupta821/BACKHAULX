package com.backhaulx.integration.routing;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;

/**
 * Cached road-distance estimate keyed by rounded coordinates (3 decimal places ~ 111 m).
 * Maps to {@code route_cache}.
 */
@Entity
@Table(name = "route_cache")
public class RouteCache {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "from_lat_r", nullable = false, precision = 6, scale = 3)
    private BigDecimal fromLatR;

    @Column(name = "from_lng_r", nullable = false, precision = 6, scale = 3)
    private BigDecimal fromLngR;

    @Column(name = "to_lat_r", nullable = false, precision = 6, scale = 3)
    private BigDecimal toLatR;

    @Column(name = "to_lng_r", nullable = false, precision = 6, scale = 3)
    private BigDecimal toLngR;

    @Column(name = "distance_km", nullable = false, precision = 8, scale = 2)
    private BigDecimal distanceKm;

    @Column(name = "duration_min", nullable = false)
    private int durationMin;

    @Enumerated(EnumType.STRING)
    @Column(name = "source", nullable = false, columnDefinition = "ENUM('OSRM', 'HAVERSINE_FALLBACK')")
    private RouteSource source;

    @Column(name = "fetched_at", nullable = false, columnDefinition = "DATETIME(6)")
    private Instant fetchedAt;

    protected RouteCache() {
    }

    public RouteCache(
            BigDecimal fromLatR,
            BigDecimal fromLngR,
            BigDecimal toLatR,
            BigDecimal toLngR,
            BigDecimal distanceKm,
            int durationMin,
            RouteSource source
    ) {
        this.fromLatR = fromLatR;
        this.fromLngR = fromLngR;
        this.toLatR = toLatR;
        this.toLngR = toLngR;
        this.distanceKm = distanceKm;
        this.durationMin = durationMin;
        this.source = source;
    }

    @PrePersist
    void onCreate() {
        if (fetchedAt == null) {
            fetchedAt = Instant.now();
        }
    }

    public Long getId() {
        return id;
    }

    public BigDecimal getFromLatR() {
        return fromLatR;
    }

    public BigDecimal getFromLngR() {
        return fromLngR;
    }

    public BigDecimal getToLatR() {
        return toLatR;
    }

    public BigDecimal getToLngR() {
        return toLngR;
    }

    public BigDecimal getDistanceKm() {
        return distanceKm;
    }

    public int getDurationMin() {
        return durationMin;
    }

    public RouteSource getSource() {
        return source;
    }

    public Instant getFetchedAt() {
        return fetchedAt;
    }
}

