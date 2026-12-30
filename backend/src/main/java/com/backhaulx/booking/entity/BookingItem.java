package com.backhaulx.booking.entity;

import com.backhaulx.load.entity.LoadRequest;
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
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Individual shipment item within a {@link Booking}. Maps to {@code booking_items}.
 *
 * <p>{@code activeLoadGuard} is set to {@code load_request_id} while active and {@code NULL}
 * once released/cancelled. MySQL's UNIQUE index allows multiple {@code NULL}s, guaranteeing
 * at the database level that a load cannot belong to two active bookings simultaneously
 * while still allowing re-booking after cancellation.
 */
@Entity
@Table(name = "booking_items")
public class BookingItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "booking_id", nullable = false)
    private Booking booking;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "load_request_id", nullable = false)
    private LoadRequest loadRequest;

    @Column(name = "active_load_guard", unique = true)
    private Long activeLoadGuard;

    @Column(name = "weight_kg_snapshot", nullable = false, precision = 10, scale = 2)
    private BigDecimal weightKgSnapshot;

    @Column(name = "volume_m3_snapshot", precision = 8, scale = 3)
    private BigDecimal volumeM3Snapshot;

    @Column(name = "product_category_snap", nullable = false, length = 40)
    private String productCategorySnap;

    @Column(name = "agreed_price_inr", nullable = false, precision = 10, scale = 2)
    private BigDecimal agreedPriceInr;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "price_breakdown_json", nullable = false, columnDefinition = "JSON")
    private String priceBreakdownJson;

    @Column(name = "detour_km_snapshot", nullable = false, precision = 8, scale = 2)
    private BigDecimal detourKmSnapshot = new BigDecimal("0.00");

    @Enumerated(EnumType.STRING)
    @Column(
            name = "status",
            nullable = false,
            columnDefinition = "ENUM('ACTIVE', 'RELEASED', 'DELIVERED')"
    )
    private BookingItemStatus status = BookingItemStatus.ACTIVE;

    @Column(name = "created_at", nullable = false, updatable = false, columnDefinition = "DATETIME(6)")
    private Instant createdAt;

    protected BookingItem() {
    }

    public BookingItem(
            Booking booking,
            LoadRequest loadRequest,
            BigDecimal weightKgSnapshot,
            String productCategorySnap,
            BigDecimal agreedPriceInr,
            String priceBreakdownJson
    ) {
        this.booking = booking;
        this.loadRequest = loadRequest;
        this.activeLoadGuard = loadRequest.getId();
        this.weightKgSnapshot = weightKgSnapshot;
        this.productCategorySnap = productCategorySnap;
        this.agreedPriceInr = agreedPriceInr;
        this.priceBreakdownJson = priceBreakdownJson;
    }

    @PrePersist
    void onCreate() {
        if (createdAt == null) {
            createdAt = Instant.now();
        }
        if (detourKmSnapshot == null) {
            detourKmSnapshot = new BigDecimal("0.00");
        }
        if (status == null) {
            status = BookingItemStatus.ACTIVE;
        }
    }

    public Long getId() {
        return id;
    }

    public Booking getBooking() {
        return booking;
    }

    public LoadRequest getLoadRequest() {
        return loadRequest;
    }

    public Long getActiveLoadGuard() {
        return activeLoadGuard;
    }

    public void setActiveLoadGuard(Long activeLoadGuard) {
        this.activeLoadGuard = activeLoadGuard;
    }

    public BigDecimal getWeightKgSnapshot() {
        return weightKgSnapshot;
    }

    public BigDecimal getVolumeM3Snapshot() {
        return volumeM3Snapshot;
    }

    public void setVolumeM3Snapshot(BigDecimal volumeM3Snapshot) {
        this.volumeM3Snapshot = volumeM3Snapshot;
    }

    public String getProductCategorySnap() {
        return productCategorySnap;
    }

    public BigDecimal getAgreedPriceInr() {
        return agreedPriceInr;
    }

    public String getPriceBreakdownJson() {
        return priceBreakdownJson;
    }

    public BigDecimal getDetourKmSnapshot() {
        return detourKmSnapshot;
    }

    public void setDetourKmSnapshot(BigDecimal detourKmSnapshot) {
        this.detourKmSnapshot = detourKmSnapshot;
    }

    public BookingItemStatus getStatus() {
        return status;
    }

    public void setStatus(BookingItemStatus status) {
        this.status = status;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}

