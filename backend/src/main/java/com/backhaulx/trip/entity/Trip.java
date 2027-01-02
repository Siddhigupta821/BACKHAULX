package com.backhaulx.trip.entity;

import com.backhaulx.truck.entity.Truck;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.Instant;
import org.hibernate.annotations.Generated;
import org.hibernate.generator.EventType;

/**
 * Planned truck journey (typically an empty/partial return leg). Maps to {@code trips}.
 *
 * <p>{@code availableWeightKg} and {@code availableVolumeM3} are MySQL {@code STORED GENERATED}
 * columns maintained atomically by the database so they can never drift out of sync with
 * {@code max_* - reserved_*}.
 */
@Entity
@Table(name = "trips")
public class Trip {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "truck_id", nullable = false)
    private Truck truck;

    @Column(name = "origin_name", nullable = false, length = 120)
    private String originName;

    @Column(name = "origin_lat", nullable = false, precision = 9, scale = 6)
    private BigDecimal originLat;

    @Column(name = "origin_lng", nullable = false, precision = 9, scale = 6)
    private BigDecimal originLng;

    @Column(name = "destination_name", nullable = false, length = 120)
    private String destinationName;

    @Column(name = "destination_lat", nullable = false, precision = 9, scale = 6)
    private BigDecimal destinationLat;

    @Column(name = "destination_lng", nullable = false, precision = 9, scale = 6)
    private BigDecimal destinationLng;

    @Column(name = "base_distance_km", nullable = false, precision = 8, scale = 2)
    private BigDecimal baseDistanceKm;

    @Column(name = "max_deviation_km", nullable = false, precision = 8, scale = 2)
    private BigDecimal maxDeviationKm;

    @Column(name = "cumulative_detour_km", nullable = false, precision = 8, scale = 2)
    private BigDecimal cumulativeDetourKm = new BigDecimal("0.00");

    @Column(name = "max_weight_kg", nullable = false, precision = 10, scale = 2)
    private BigDecimal maxWeightKg;

    @Column(name = "reserved_weight_kg", nullable = false, precision = 10, scale = 2)
    private BigDecimal reservedWeightKg = new BigDecimal("0.00");

    @Generated(event = {EventType.INSERT, EventType.UPDATE})
    @Column(name = "available_weight_kg", insertable = false, updatable = false, precision = 10, scale = 2)
    private BigDecimal availableWeightKg;

    @Column(name = "max_volume_m3", precision = 8, scale = 3)
    private BigDecimal maxVolumeM3;

    @Column(name = "reserved_volume_m3", nullable = false, precision = 8, scale = 3)
    private BigDecimal reservedVolumeM3 = new BigDecimal("0.000");

    @Generated(event = {EventType.INSERT, EventType.UPDATE})
    @Column(name = "available_volume_m3", insertable = false, updatable = false, precision = 8, scale = 3)
    private BigDecimal availableVolumeM3;

    @Column(name = "departure_time", nullable = false, columnDefinition = "DATETIME(6)")
    private Instant departureTime;

    @Column(name = "estimated_arrival_time", nullable = false, columnDefinition = "DATETIME(6)")
    private Instant estimatedArrivalTime;

    @Column(name = "is_return_trip", nullable = false)
    private boolean returnTrip = true;

    @Column(name = "notes", length = 500)
    private String notes;

    @Enumerated(EnumType.STRING)
    @Column(
            name = "status",
            nullable = false,
            columnDefinition = "ENUM('SCHEDULED', 'PARTIALLY_BOOKED', 'FULLY_BOOKED', 'IN_PROGRESS', 'COMPLETED', 'CANCELLED')"
    )
    private TripStatus status = TripStatus.SCHEDULED;

    @Version
    @Column(name = "version", nullable = false)
    private Long version = 0L;

    @Column(name = "created_at", nullable = false, updatable = false, columnDefinition = "DATETIME(6)")
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false, columnDefinition = "DATETIME(6)")
    private Instant updatedAt;

    protected Trip() {
    }

    public Trip(
            Truck truck,
            String originName,
            BigDecimal originLat,
            BigDecimal originLng,
            String destinationName,
            BigDecimal destinationLat,
            BigDecimal destinationLng,
            BigDecimal baseDistanceKm,
            BigDecimal maxDeviationKm,
            BigDecimal maxWeightKg,
            Instant departureTime,
            Instant estimatedArrivalTime
    ) {
        this.truck = truck;
        this.originName = originName;
        this.originLat = originLat;
        this.originLng = originLng;
        this.destinationName = destinationName;
        this.destinationLat = destinationLat;
        this.destinationLng = destinationLng;
        this.baseDistanceKm = baseDistanceKm;
        this.maxDeviationKm = maxDeviationKm;
        this.maxWeightKg = maxWeightKg;
        this.departureTime = departureTime;
        this.estimatedArrivalTime = estimatedArrivalTime;
    }

    @PrePersist
    void onCreate() {
        Instant now = Instant.now();
        if (createdAt == null) {
            createdAt = now;
        }
        updatedAt = now;
        if (cumulativeDetourKm == null) {
            cumulativeDetourKm = new BigDecimal("0.00");
        }
        if (reservedWeightKg == null) {
            reservedWeightKg = new BigDecimal("0.00");
        }
        if (reservedVolumeM3 == null) {
            reservedVolumeM3 = new BigDecimal("0.000");
        }
        if (status == null) {
            status = TripStatus.SCHEDULED;
        }
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = Instant.now();
    }

    public Long getId() {
        return id;
    }

    public Truck getTruck() {
        return truck;
    }

    public String getOriginName() {
        return originName;
    }

    public BigDecimal getOriginLat() {
        return originLat;
    }

    public BigDecimal getOriginLng() {
        return originLng;
    }

    public String getDestinationName() {
        return destinationName;
    }

    public BigDecimal getDestinationLat() {
        return destinationLat;
    }

    public BigDecimal getDestinationLng() {
        return destinationLng;
    }

    public BigDecimal getBaseDistanceKm() {
        return baseDistanceKm;
    }

    public BigDecimal getMaxDeviationKm() {
        return maxDeviationKm;
    }

    public void setMaxDeviationKm(BigDecimal maxDeviationKm) {
        this.maxDeviationKm = maxDeviationKm;
    }

    public BigDecimal getCumulativeDetourKm() {
        return cumulativeDetourKm;
    }

    public void setCumulativeDetourKm(BigDecimal cumulativeDetourKm) {
        this.cumulativeDetourKm = cumulativeDetourKm;
    }

    public BigDecimal getMaxWeightKg() {
        return maxWeightKg;
    }

    public void setMaxWeightKg(BigDecimal maxWeightKg) {
        this.maxWeightKg = maxWeightKg;
    }

    public BigDecimal getReservedWeightKg() {
        return reservedWeightKg;
    }

    public void setReservedWeightKg(BigDecimal reservedWeightKg) {
        this.reservedWeightKg = reservedWeightKg;
    }

    public BigDecimal getAvailableWeightKg() {
        return availableWeightKg;
    }

    public BigDecimal getMaxVolumeM3() {
        return maxVolumeM3;
    }

    public void setMaxVolumeM3(BigDecimal maxVolumeM3) {
        this.maxVolumeM3 = maxVolumeM3;
    }

    public BigDecimal getReservedVolumeM3() {
        return reservedVolumeM3;
    }

    public void setReservedVolumeM3(BigDecimal reservedVolumeM3) {
        this.reservedVolumeM3 = reservedVolumeM3;
    }

    public BigDecimal getAvailableVolumeM3() {
        return availableVolumeM3;
    }

    public Instant getDepartureTime() {
        return departureTime;
    }

    public void setDepartureTime(Instant departureTime) {
        this.departureTime = departureTime;
    }

    public Instant getEstimatedArrivalTime() {
        return estimatedArrivalTime;
    }

    public void setEstimatedArrivalTime(Instant estimatedArrivalTime) {
        this.estimatedArrivalTime = estimatedArrivalTime;
    }

    public boolean isReturnTrip() {
        return returnTrip;
    }

    public void setReturnTrip(boolean returnTrip) {
        this.returnTrip = returnTrip;
    }

    public String getNotes() {
        return notes;
    }

    public void setNotes(String notes) {
        this.notes = notes;
    }

    public TripStatus getStatus() {
        return status;
    }

    public void setStatus(TripStatus status) {
        this.status = status;
    }

    public Long getVersion() {
        return version;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}

