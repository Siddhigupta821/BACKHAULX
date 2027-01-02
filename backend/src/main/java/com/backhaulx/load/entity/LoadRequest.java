package com.backhaulx.load.entity;

import com.backhaulx.common.cargo.CargoCategory;
import com.backhaulx.user.entity.User;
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

/**
 * Shipment request posted by a {@code SHIPPER}. Maps to {@code load_requests}.
 */
@Entity
@Table(name = "load_requests")
public class LoadRequest {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "shipper_id", nullable = false)
    private User shipper;

    @Column(name = "title", nullable = false, length = 160)
    private String title;

    @Column(name = "pickup_name", nullable = false, length = 120)
    private String pickupName;

    @Column(name = "pickup_address", nullable = false, length = 300)
    private String pickupAddress;

    @Column(name = "pickup_lat", nullable = false, precision = 9, scale = 6)
    private BigDecimal pickupLat;

    @Column(name = "pickup_lng", nullable = false, precision = 9, scale = 6)
    private BigDecimal pickupLng;

    @Column(name = "drop_name", nullable = false, length = 120)
    private String dropName;

    @Column(name = "drop_address", nullable = false, length = 300)
    private String dropAddress;

    @Column(name = "drop_lat", nullable = false, precision = 9, scale = 6)
    private BigDecimal dropLat;

    @Column(name = "drop_lng", nullable = false, precision = 9, scale = 6)
    private BigDecimal dropLng;

    @Column(name = "direct_distance_km", nullable = false, precision = 8, scale = 2)
    private BigDecimal directDistanceKm;

    @Enumerated(EnumType.STRING)
    @Column(
            name = "product_category",
            nullable = false,
            columnDefinition = "ENUM('GRAINS', 'VEGETABLES', 'FRUITS', 'DAIRY', 'PACKAGED_FOOD', 'TEXTILES', 'ELECTRONICS', 'FURNITURE', 'HARDWARE', 'CHEMICALS', 'OTHER')"
    )
    private CargoCategory productCategory;

    @Column(name = "description", length = 500)
    private String description;

    @Column(name = "weight_kg", nullable = false, precision = 10, scale = 2)
    private BigDecimal weightKg;

    @Column(name = "length_cm", precision = 8, scale = 2)
    private BigDecimal lengthCm;

    @Column(name = "width_cm", precision = 8, scale = 2)
    private BigDecimal widthCm;

    @Column(name = "height_cm", precision = 8, scale = 2)
    private BigDecimal heightCm;

    @Column(name = "volume_m3", precision = 8, scale = 3)
    private BigDecimal volumeM3;

    @Column(name = "is_perishable", nullable = false)
    private boolean perishable = false;

    @Column(name = "max_transit_hours")
    private Integer maxTransitHours;

    @Column(name = "special_handling", length = 150)
    private String specialHandling;

    @Column(name = "pickup_deadline", nullable = false, columnDefinition = "DATETIME(6)")
    private Instant pickupDeadline;

    @Column(name = "delivery_deadline", nullable = false, columnDefinition = "DATETIME(6)")
    private Instant deliveryDeadline;

    @Column(name = "estimated_dedicated_price_inr", precision = 10, scale = 2)
    private BigDecimal estimatedDedicatedPriceInr;

    @Enumerated(EnumType.STRING)
    @Column(
            name = "status",
            nullable = false,
            columnDefinition = "ENUM('OPEN', 'RESERVED', 'ASSIGNED', 'IN_TRANSIT', 'DELIVERED', 'CANCELLED', 'EXPIRED')"
    )
    private LoadStatus status = LoadStatus.OPEN;

    @Version
    @Column(name = "version", nullable = false)
    private Long version = 0L;

    @Column(name = "created_at", nullable = false, updatable = false, columnDefinition = "DATETIME(6)")
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false, columnDefinition = "DATETIME(6)")
    private Instant updatedAt;

    protected LoadRequest() {
    }

    public LoadRequest(
            User shipper,
            String title,
            String pickupName,
            String pickupAddress,
            BigDecimal pickupLat,
            BigDecimal pickupLng,
            String dropName,
            String dropAddress,
            BigDecimal dropLat,
            BigDecimal dropLng,
            BigDecimal directDistanceKm,
            CargoCategory productCategory,
            BigDecimal weightKg,
            Instant pickupDeadline,
            Instant deliveryDeadline
    ) {
        this.shipper = shipper;
        this.title = title;
        this.pickupName = pickupName;
        this.pickupAddress = pickupAddress;
        this.pickupLat = pickupLat;
        this.pickupLng = pickupLng;
        this.dropName = dropName;
        this.dropAddress = dropAddress;
        this.dropLat = dropLat;
        this.dropLng = dropLng;
        this.directDistanceKm = directDistanceKm;
        this.productCategory = productCategory;
        this.weightKg = weightKg;
        this.pickupDeadline = pickupDeadline;
        this.deliveryDeadline = deliveryDeadline;
    }

    @PrePersist
    void onCreate() {
        Instant now = Instant.now();
        if (createdAt == null) {
            createdAt = now;
        }
        updatedAt = now;
        if (status == null) {
            status = LoadStatus.OPEN;
        }
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = Instant.now();
    }

    public Long getId() {
        return id;
    }

    public User getShipper() {
        return shipper;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getPickupName() {
        return pickupName;
    }

    public void setPickupName(String pickupName) {
        this.pickupName = pickupName;
    }

    public String getPickupAddress() {
        return pickupAddress;
    }

    public void setPickupAddress(String pickupAddress) {
        this.pickupAddress = pickupAddress;
    }

    public BigDecimal getPickupLat() {
        return pickupLat;
    }

    public void setPickupLat(BigDecimal pickupLat) {
        this.pickupLat = pickupLat;
    }

    public BigDecimal getPickupLng() {
        return pickupLng;
    }

    public void setPickupLng(BigDecimal pickupLng) {
        this.pickupLng = pickupLng;
    }

    public String getDropName() {
        return dropName;
    }

    public void setDropName(String dropName) {
        this.dropName = dropName;
    }

    public String getDropAddress() {
        return dropAddress;
    }

    public void setDropAddress(String dropAddress) {
        this.dropAddress = dropAddress;
    }

    public BigDecimal getDropLat() {
        return dropLat;
    }

    public void setDropLat(BigDecimal dropLat) {
        this.dropLat = dropLat;
    }

    public BigDecimal getDropLng() {
        return dropLng;
    }

    public void setDropLng(BigDecimal dropLng) {
        this.dropLng = dropLng;
    }

    public BigDecimal getDirectDistanceKm() {
        return directDistanceKm;
    }

    public void setDirectDistanceKm(BigDecimal directDistanceKm) {
        this.directDistanceKm = directDistanceKm;
    }

    public CargoCategory getProductCategory() {
        return productCategory;
    }

    public void setProductCategory(CargoCategory productCategory) {
        this.productCategory = productCategory;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public BigDecimal getWeightKg() {
        return weightKg;
    }

    public void setWeightKg(BigDecimal weightKg) {
        this.weightKg = weightKg;
    }

    public BigDecimal getLengthCm() {
        return lengthCm;
    }

    public void setLengthCm(BigDecimal lengthCm) {
        this.lengthCm = lengthCm;
    }

    public BigDecimal getWidthCm() {
        return widthCm;
    }

    public void setWidthCm(BigDecimal widthCm) {
        this.widthCm = widthCm;
    }

    public BigDecimal getHeightCm() {
        return heightCm;
    }

    public void setHeightCm(BigDecimal heightCm) {
        this.heightCm = heightCm;
    }

    public BigDecimal getVolumeM3() {
        return volumeM3;
    }

    public void setVolumeM3(BigDecimal volumeM3) {
        this.volumeM3 = volumeM3;
    }

    public boolean isPerishable() {
        return perishable;
    }

    public void setPerishable(boolean perishable) {
        this.perishable = perishable;
    }

    public Integer getMaxTransitHours() {
        return maxTransitHours;
    }

    public void setMaxTransitHours(Integer maxTransitHours) {
        this.maxTransitHours = maxTransitHours;
    }

    public String getSpecialHandling() {
        return specialHandling;
    }

    public void setSpecialHandling(String specialHandling) {
        this.specialHandling = specialHandling;
    }

    public Instant getPickupDeadline() {
        return pickupDeadline;
    }

    public void setPickupDeadline(Instant pickupDeadline) {
        this.pickupDeadline = pickupDeadline;
    }

    public Instant getDeliveryDeadline() {
        return deliveryDeadline;
    }

    public void setDeliveryDeadline(Instant deliveryDeadline) {
        this.deliveryDeadline = deliveryDeadline;
    }

    public BigDecimal getEstimatedDedicatedPriceInr() {
        return estimatedDedicatedPriceInr;
    }

    public void setEstimatedDedicatedPriceInr(BigDecimal estimatedDedicatedPriceInr) {
        this.estimatedDedicatedPriceInr = estimatedDedicatedPriceInr;
    }

    public LoadStatus getStatus() {
        return status;
    }

    public void setStatus(LoadStatus status) {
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

