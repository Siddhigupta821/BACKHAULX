package com.backhaulx.booking.entity;

import com.backhaulx.trip.entity.Trip;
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
 * Shipper booking header on a shared {@link Trip}. Maps to {@code bookings}.
 * Supports multiple {@link BookingItem}s per booking.
 */
@Entity
@Table(name = "bookings")
public class Booking {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "booking_code", nullable = false, unique = true, length = 32)
    private String bookingCode;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "trip_id", nullable = false)
    private Trip trip;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "shipper_id", nullable = false)
    private User shipper;

    @Enumerated(EnumType.STRING)
    @Column(
            name = "status",
            nullable = false,
            columnDefinition = "ENUM('PENDING_APPROVAL', 'CONFIRMED', 'REJECTED', 'EXPIRED', 'PICKED_UP', 'IN_TRANSIT', 'DELIVERED', 'CANCELLED', 'DISPUTED')"
    )
    private BookingStatus status;

    @Column(name = "total_weight_kg", nullable = false, precision = 10, scale = 2)
    private BigDecimal totalWeightKg;

    @Column(name = "total_volume_m3", nullable = false, precision = 8, scale = 3)
    private BigDecimal totalVolumeM3 = new BigDecimal("0.000");

    @Column(name = "total_price_inr", nullable = false, precision = 10, scale = 2)
    private BigDecimal totalPriceInr;

    @Column(name = "total_estimated_savings_inr", nullable = false, precision = 10, scale = 2)
    private BigDecimal totalEstimatedSavingsInr = new BigDecimal("0.00");

    @Column(name = "late_cancellation", nullable = false)
    private boolean lateCancellation = false;

    @Column(name = "cancellation_reason", length = 400)
    private String cancellationReason;

    @Column(name = "approval_expires_at", columnDefinition = "DATETIME(6)")
    private Instant approvalExpiresAt;

    @Column(name = "confirmed_at", columnDefinition = "DATETIME(6)")
    private Instant confirmedAt;

    @Column(name = "picked_up_at", columnDefinition = "DATETIME(6)")
    private Instant pickedUpAt;

    @Column(name = "delivered_at", columnDefinition = "DATETIME(6)")
    private Instant deliveredAt;

    @Column(name = "cancelled_at", columnDefinition = "DATETIME(6)")
    private Instant cancelledAt;

    @Version
    @Column(name = "version", nullable = false)
    private Long version = 0L;

    @Column(name = "created_at", nullable = false, updatable = false, columnDefinition = "DATETIME(6)")
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false, columnDefinition = "DATETIME(6)")
    private Instant updatedAt;

    protected Booking() {
    }

    public Booking(
            String bookingCode,
            Trip trip,
            User shipper,
            BookingStatus status,
            BigDecimal totalWeightKg,
            BigDecimal totalPriceInr
    ) {
        this.bookingCode = bookingCode;
        this.trip = trip;
        this.shipper = shipper;
        this.status = status;
        this.totalWeightKg = totalWeightKg;
        this.totalPriceInr = totalPriceInr;
    }

    @PrePersist
    void onCreate() {
        Instant now = Instant.now();
        if (createdAt == null) {
            createdAt = now;
        }
        updatedAt = now;
        if (totalVolumeM3 == null) {
            totalVolumeM3 = new BigDecimal("0.000");
        }
        if (totalEstimatedSavingsInr == null) {
            totalEstimatedSavingsInr = new BigDecimal("0.00");
        }
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = Instant.now();
    }

    public Long getId() {
        return id;
    }

    public String getBookingCode() {
        return bookingCode;
    }

    public Trip getTrip() {
        return trip;
    }

    public User getShipper() {
        return shipper;
    }

    public BookingStatus getStatus() {
        return status;
    }

    public void setStatus(BookingStatus status) {
        this.status = status;
    }

    public BigDecimal getTotalWeightKg() {
        return totalWeightKg;
    }

    public BigDecimal getTotalVolumeM3() {
        return totalVolumeM3;
    }

    public void setTotalVolumeM3(BigDecimal totalVolumeM3) {
        this.totalVolumeM3 = totalVolumeM3;
    }

    public BigDecimal getTotalPriceInr() {
        return totalPriceInr;
    }

    public BigDecimal getTotalEstimatedSavingsInr() {
        return totalEstimatedSavingsInr;
    }

    public void setTotalEstimatedSavingsInr(BigDecimal totalEstimatedSavingsInr) {
        this.totalEstimatedSavingsInr = totalEstimatedSavingsInr;
    }

    public boolean isLateCancellation() {
        return lateCancellation;
    }

    public void setLateCancellation(boolean lateCancellation) {
        this.lateCancellation = lateCancellation;
    }

    public String getCancellationReason() {
        return cancellationReason;
    }

    public void setCancellationReason(String cancellationReason) {
        this.cancellationReason = cancellationReason;
    }

    public Instant getApprovalExpiresAt() {
        return approvalExpiresAt;
    }

    public void setApprovalExpiresAt(Instant approvalExpiresAt) {
        this.approvalExpiresAt = approvalExpiresAt;
    }

    public Instant getConfirmedAt() {
        return confirmedAt;
    }

    public void setConfirmedAt(Instant confirmedAt) {
        this.confirmedAt = confirmedAt;
    }

    public Instant getPickedUpAt() {
        return pickedUpAt;
    }

    public void setPickedUpAt(Instant pickedUpAt) {
        this.pickedUpAt = pickedUpAt;
    }

    public Instant getDeliveredAt() {
        return deliveredAt;
    }

    public void setDeliveredAt(Instant deliveredAt) {
        this.deliveredAt = deliveredAt;
    }

    public Instant getCancelledAt() {
        return cancelledAt;
    }

    public void setCancelledAt(Instant cancelledAt) {
        this.cancelledAt = cancelledAt;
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

