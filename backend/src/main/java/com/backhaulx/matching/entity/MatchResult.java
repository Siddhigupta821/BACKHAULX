package com.backhaulx.matching.entity;

import com.backhaulx.load.entity.LoadRequest;
import com.backhaulx.trip.entity.Trip;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Auditable deterministic matching evaluation between a {@link Trip} and a {@link LoadRequest}.
 * Maps to {@code match_results}.
 */
@Entity
@Table(name = "match_results")
public class MatchResult {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "trip_id", nullable = false)
    private Trip trip;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "load_request_id", nullable = false)
    private LoadRequest loadRequest;

    @Column(name = "eligible", nullable = false)
    private boolean eligible;

    @Column(name = "total_score", nullable = false, precision = 5, scale = 2)
    private BigDecimal totalScore;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "factor_scores_json", nullable = false, columnDefinition = "JSON")
    private String factorScoresJson;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "reasons_json", nullable = false, columnDefinition = "JSON")
    private String reasonsJson;

    @Column(name = "estimated_detour_km", precision = 8, scale = 2)
    private BigDecimal estimatedDetourKm;

    @Column(name = "estimated_price_inr", precision = 10, scale = 2)
    private BigDecimal estimatedPriceInr;

    @Column(name = "algorithm_version", nullable = false, length = 20)
    private String algorithmVersion = "v1.0";

    @Column(name = "evaluated_at", nullable = false, columnDefinition = "DATETIME(6)")
    private Instant evaluatedAt;

    protected MatchResult() {
    }

    public MatchResult(
            Trip trip,
            LoadRequest loadRequest,
            boolean eligible,
            BigDecimal totalScore,
            String factorScoresJson,
            String reasonsJson
    ) {
        this.trip = trip;
        this.loadRequest = loadRequest;
        this.eligible = eligible;
        this.totalScore = totalScore;
        this.factorScoresJson = factorScoresJson;
        this.reasonsJson = reasonsJson;
    }

    @PrePersist
    void onCreate() {
        if (evaluatedAt == null) {
            evaluatedAt = Instant.now();
        }
        if (algorithmVersion == null) {
            algorithmVersion = "v1.0";
        }
    }

    public Long getId() {
        return id;
    }

    public Trip getTrip() {
        return trip;
    }

    public LoadRequest getLoadRequest() {
        return loadRequest;
    }

    public boolean isEligible() {
        return eligible;
    }

    public BigDecimal getTotalScore() {
        return totalScore;
    }

    public String getFactorScoresJson() {
        return factorScoresJson;
    }

    public String getReasonsJson() {
        return reasonsJson;
    }

    public BigDecimal getEstimatedDetourKm() {
        return estimatedDetourKm;
    }

    public void setEstimatedDetourKm(BigDecimal estimatedDetourKm) {
        this.estimatedDetourKm = estimatedDetourKm;
    }

    public BigDecimal getEstimatedPriceInr() {
        return estimatedPriceInr;
    }

    public void setEstimatedPriceInr(BigDecimal estimatedPriceInr) {
        this.estimatedPriceInr = estimatedPriceInr;
    }

    public String getAlgorithmVersion() {
        return algorithmVersion;
    }

    public Instant getEvaluatedAt() {
        return evaluatedAt;
    }
}

