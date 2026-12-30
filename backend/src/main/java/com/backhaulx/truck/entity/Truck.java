package com.backhaulx.truck.entity;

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
import java.math.BigDecimal;
import java.time.Instant;

/**
 * Commercial truck registered by a {@code TRUCK_OWNER}. Maps to {@code trucks}.
 */
@Entity
@Table(name = "trucks")
public class Truck {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "owner_id", nullable = false)
    private User owner;

    @Column(name = "registration_number", nullable = false, unique = true, length = 32)
    private String registrationNumber;

    @Enumerated(EnumType.STRING)
    @Column(
            name = "vehicle_category",
            nullable = false,
            columnDefinition = "ENUM('MINI_TRUCK', 'LCV', 'OPEN_BODY', 'CLOSED_CONTAINER', 'REFRIGERATED')"
    )
    private VehicleCategory vehicleCategory;

    @Column(name = "max_weight_kg", nullable = false, precision = 10, scale = 2)
    private BigDecimal maxWeightKg;

    @Column(name = "max_volume_m3", precision = 8, scale = 3)
    private BigDecimal maxVolumeM3;

    @Column(name = "allowed_cargo_categories", nullable = false, length = 300)
    private String allowedCargoCategories;

    @Enumerated(EnumType.STRING)
    @Column(
            name = "verification_status",
            nullable = false,
            columnDefinition = "ENUM('PENDING', 'VERIFIED', 'REJECTED')"
    )
    private VerificationStatus verificationStatus = VerificationStatus.PENDING;

    @Enumerated(EnumType.STRING)
    @Column(
            name = "availability_status",
            nullable = false,
            columnDefinition = "ENUM('AVAILABLE', 'IN_MAINTENANCE', 'INACTIVE')"
    )
    private TruckAvailabilityStatus availabilityStatus = TruckAvailabilityStatus.AVAILABLE;

    @Column(name = "created_at", nullable = false, updatable = false, columnDefinition = "DATETIME(6)")
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false, columnDefinition = "DATETIME(6)")
    private Instant updatedAt;

    protected Truck() {
    }

    public Truck(
            User owner,
            String registrationNumber,
            VehicleCategory vehicleCategory,
            BigDecimal maxWeightKg,
            String allowedCargoCategories
    ) {
        this.owner = owner;
        this.registrationNumber = registrationNumber;
        this.vehicleCategory = vehicleCategory;
        this.maxWeightKg = maxWeightKg;
        this.allowedCargoCategories = allowedCargoCategories;
    }

    @PrePersist
    void onCreate() {
        Instant now = Instant.now();
        if (createdAt == null) {
            createdAt = now;
        }
        updatedAt = now;
        if (verificationStatus == null) {
            verificationStatus = VerificationStatus.PENDING;
        }
        if (availabilityStatus == null) {
            availabilityStatus = TruckAvailabilityStatus.AVAILABLE;
        }
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = Instant.now();
    }

    public Long getId() {
        return id;
    }

    public User getOwner() {
        return owner;
    }

    public String getRegistrationNumber() {
        return registrationNumber;
    }

    public void setRegistrationNumber(String registrationNumber) {
        this.registrationNumber = registrationNumber;
    }

    public VehicleCategory getVehicleCategory() {
        return vehicleCategory;
    }

    public void setVehicleCategory(VehicleCategory vehicleCategory) {
        this.vehicleCategory = vehicleCategory;
    }

    public BigDecimal getMaxWeightKg() {
        return maxWeightKg;
    }

    public void setMaxWeightKg(BigDecimal maxWeightKg) {
        this.maxWeightKg = maxWeightKg;
    }

    public BigDecimal getMaxVolumeM3() {
        return maxVolumeM3;
    }

    public void setMaxVolumeM3(BigDecimal maxVolumeM3) {
        this.maxVolumeM3 = maxVolumeM3;
    }

    public String getAllowedCargoCategories() {
        return allowedCargoCategories;
    }

    public void setAllowedCargoCategories(String allowedCargoCategories) {
        this.allowedCargoCategories = allowedCargoCategories;
    }

    public VerificationStatus getVerificationStatus() {
        return verificationStatus;
    }

    public void setVerificationStatus(VerificationStatus verificationStatus) {
        this.verificationStatus = verificationStatus;
    }

    public TruckAvailabilityStatus getAvailabilityStatus() {
        return availabilityStatus;
    }

    public void setAvailabilityStatus(TruckAvailabilityStatus availabilityStatus) {
        this.availabilityStatus = availabilityStatus;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}

