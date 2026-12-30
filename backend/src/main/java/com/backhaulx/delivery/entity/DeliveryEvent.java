package com.backhaulx.delivery.entity;

import com.backhaulx.booking.entity.Booking;
import com.backhaulx.user.entity.User;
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

/**
 * Append-only audit event recording every status transition on a {@link Booking}.
 * Maps to {@code delivery_events}.
 */
@Entity
@Table(name = "delivery_events")
public class DeliveryEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "booking_id", nullable = false)
    private Booking booking;

    @Column(name = "event_type", nullable = false, length = 50)
    private String eventType;

    @Column(name = "from_status", length = 30)
    private String fromStatus;

    @Column(name = "to_status", nullable = false, length = 30)
    private String toStatus;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "actor_user_id")
    private User actorUser;

    @Column(name = "event_lat", precision = 9, scale = 6)
    private BigDecimal eventLat;

    @Column(name = "event_lng", precision = 9, scale = 6)
    private BigDecimal eventLng;

    @Column(name = "remarks", length = 500)
    private String remarks;

    @Column(name = "created_at", nullable = false, updatable = false, columnDefinition = "DATETIME(6)")
    private Instant createdAt;

    protected DeliveryEvent() {
    }

    public DeliveryEvent(
            Booking booking,
            String eventType,
            String fromStatus,
            String toStatus,
            User actorUser,
            String remarks
    ) {
        this.booking = booking;
        this.eventType = eventType;
        this.fromStatus = fromStatus;
        this.toStatus = toStatus;
        this.actorUser = actorUser;
        this.remarks = remarks;
    }

    @PrePersist
    void onCreate() {
        if (createdAt == null) {
            createdAt = Instant.now();
        }
    }

    public Long getId() {
        return id;
    }

    public Booking getBooking() {
        return booking;
    }

    public String getEventType() {
        return eventType;
    }

    public String getFromStatus() {
        return fromStatus;
    }

    public String getToStatus() {
        return toStatus;
    }

    public User getActorUser() {
        return actorUser;
    }

    public BigDecimal getEventLat() {
        return eventLat;
    }

    public void setEventLat(BigDecimal eventLat) {
        this.eventLat = eventLat;
    }

    public BigDecimal getEventLng() {
        return eventLng;
    }

    public void setEventLng(BigDecimal eventLng) {
        this.eventLng = eventLng;
    }

    public String getRemarks() {
        return remarks;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}

