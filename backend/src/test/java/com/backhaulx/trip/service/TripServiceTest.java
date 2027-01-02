package com.backhaulx.trip.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import com.backhaulx.booking.repository.BookingRepository;
import com.backhaulx.common.exception.BusinessRuleException;
import com.backhaulx.common.exception.ConflictException;
import com.backhaulx.common.exception.ForbiddenException;
import com.backhaulx.integration.routing.RouteEstimate;
import com.backhaulx.integration.routing.RouteSource;
import com.backhaulx.integration.routing.RoutingPort;
import com.backhaulx.trip.dto.PublishTripRequest;
import com.backhaulx.trip.dto.TripResponse;
import com.backhaulx.trip.dto.UpdateTripRequest;
import com.backhaulx.trip.entity.Trip;
import com.backhaulx.trip.entity.TripStatus;
import com.backhaulx.trip.repository.TripRepository;
import com.backhaulx.truck.entity.Truck;
import com.backhaulx.truck.entity.TruckAvailabilityStatus;
import com.backhaulx.truck.entity.VehicleCategory;
import com.backhaulx.truck.entity.VerificationStatus;
import com.backhaulx.truck.repository.TruckRepository;
import com.backhaulx.user.entity.User;
import com.backhaulx.user.entity.UserRole;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class TripServiceTest {

    private static final Instant NOW = Instant.parse("2027-01-02T12:00:00Z");

    @Mock private TripRepository tripRepository;
    @Mock private TruckRepository truckRepository;
    @Mock private BookingRepository bookingRepository;
    @Mock private RoutingPort routingPort;

    private TripService tripService;
    private User owner;
    private Truck truck;

    @BeforeEach
    void setUp() {
        tripService = new TripService(
                tripRepository, truckRepository, bookingRepository, routingPort,
                Clock.fixed(NOW, ZoneOffset.UTC), true
        );
        owner = new User("Owner", "owner@example.com", "9876543210", "hash", UserRole.TRUCK_OWNER);
        ReflectionTestUtils.setField(owner, "id", 1L);
        truck = new Truck(owner, "UP32 AB 1234", VehicleCategory.LCV, new BigDecimal("2000.00"), "VEGETABLES,GRAINS");
        truck.setMaxVolumeM3(new BigDecimal("12.000"));
        truck.setVerificationStatus(VerificationStatus.VERIFIED);
        ReflectionTestUtils.setField(truck, "id", 10L);
    }

    @Test
    void publishTrip_succeedsAndComputesDistanceViaRoutingPort() {
        when(truckRepository.findById(10L)).thenReturn(Optional.of(truck));
        when(routingPort.estimateRoute(any(), any()))
                .thenReturn(new RouteEstimate(new BigDecimal("535.40"), 643, RouteSource.HAVERSINE_FALLBACK));
        when(tripRepository.saveAndFlush(any(Trip.class))).thenAnswer(inv -> {
            Trip t = inv.getArgument(0);
            ReflectionTestUtils.setField(t, "id", 42L);
            return t;
        });

        TripResponse res = tripService.publishTrip(1L, validPublishRequest(new BigDecimal("1500.00"), new BigDecimal("10.000")));
        assertThat(res.id()).isEqualTo(42L);
        assertThat(res.baseDistanceKm()).isEqualByComparingTo("535.40");
        assertThat(res.maxWeightKg()).isEqualByComparingTo("1500.00");
        assertThat(res.reservedWeightKg()).isEqualByComparingTo("0.00");
        assertThat(res.status()).isEqualTo(TripStatus.SCHEDULED);
    }

    @Test
    void publishTrip_rejectsOtherOwnerUnverifiedOrUnavailableTruck() {
        when(truckRepository.findById(10L)).thenReturn(Optional.of(truck));
        assertThatThrownBy(() -> tripService.publishTrip(99L, validPublishRequest(null, null)))
                .isInstanceOf(ForbiddenException.class);

        truck.setAvailabilityStatus(TruckAvailabilityStatus.IN_MAINTENANCE);
        assertThatThrownBy(() -> tripService.publishTrip(1L, validPublishRequest(null, null)))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("AVAILABLE");

        truck.setAvailabilityStatus(TruckAvailabilityStatus.AVAILABLE);
        truck.setVerificationStatus(VerificationStatus.PENDING);
        assertThatThrownBy(() -> tripService.publishTrip(1L, validPublishRequest(null, null)))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("VERIFIED");
    }

    @Test
    void publishTrip_rejectsCapacityExceedingTruckAndInvalidSchedule() {
        when(truckRepository.findById(10L)).thenReturn(Optional.of(truck));

        assertThatThrownBy(() -> tripService.publishTrip(1L, validPublishRequest(new BigDecimal("2500.00"), null)))
                .isInstanceOf(BusinessRuleException.class);

        assertThatThrownBy(() -> tripService.publishTrip(1L, validPublishRequest(null, new BigDecimal("15.000"))))
                .isInstanceOf(BusinessRuleException.class);

        PublishTripRequest past = new PublishTripRequest(
                10L, "Lucknow", new BigDecimal("26.846700"), new BigDecimal("80.946200"),
                "Delhi", new BigDecimal("28.704100"), new BigDecimal("77.102500"),
                new BigDecimal("60.00"), new BigDecimal("1000.00"), null,
                NOW.minus(1, ChronoUnit.HOURS), NOW.plus(10, ChronoUnit.HOURS), true, null
        );
        assertThatThrownBy(() -> tripService.publishTrip(1L, past))
                .isInstanceOf(BusinessRuleException.class);
    }

    @Test
    void updateTrip_rejectsStaleVersionAndCapacityBelowReserved() {
        Trip trip = sampleTrip(TripStatus.PARTIALLY_BOOKED, new BigDecimal("500.00"));
        ReflectionTestUtils.setField(trip, "version", 2L);
        when(tripRepository.findByIdForUpdate(42L)).thenReturn(Optional.of(trip));

        UpdateTripRequest stale = new UpdateTripRequest(
                new BigDecimal("60.00"), new BigDecimal("1500.00"), null,
                NOW.plus(2, ChronoUnit.DAYS), NOW.plus(3, ChronoUnit.DAYS), true, "note", 1L
        );
        assertThatThrownBy(() -> tripService.updateTrip(42L, 1L, stale))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("modified");

        UpdateTripRequest tooSmall = new UpdateTripRequest(
                new BigDecimal("60.00"), new BigDecimal("300.00"), null,
                NOW.plus(2, ChronoUnit.DAYS), NOW.plus(3, ChronoUnit.DAYS), true, "note", 2L
        );
        assertThatThrownBy(() -> tripService.updateTrip(42L, 1L, tooSmall))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void cancelTrip_enforcesOwnershipStatusAndActiveBookings() {
        Trip trip = sampleTrip(TripStatus.SCHEDULED, BigDecimal.ZERO);
        when(tripRepository.findByIdForUpdate(42L)).thenReturn(Optional.of(trip));

        assertThatThrownBy(() -> tripService.cancelTrip(42L, 99L, UserRole.TRUCK_OWNER))
                .isInstanceOf(ForbiddenException.class);

        when(bookingRepository.existsByTripIdAndStatusIn(eq(42L), any())).thenReturn(true);
        assertThatThrownBy(() -> tripService.cancelTrip(42L, 1L, UserRole.TRUCK_OWNER))
                .isInstanceOf(ConflictException.class);

        when(bookingRepository.existsByTripIdAndStatusIn(eq(42L), any())).thenReturn(false);
        when(tripRepository.saveAndFlush(any(Trip.class))).thenAnswer(inv -> inv.getArgument(0));
        TripResponse cancelled = tripService.cancelTrip(42L, 99L, UserRole.ADMIN);
        assertThat(cancelled.status()).isEqualTo(TripStatus.CANCELLED);
    }

    @Test
    void searchAvailableTrips_rejectsCancelledStatusFilter() {
        assertThatThrownBy(() -> tripService.searchAvailableTrips(
                null, null, null, null, null, null, TripStatus.CANCELLED, 0, 20, "departureTime", "asc"
        )).isInstanceOf(BusinessRuleException.class);
    }

    private PublishTripRequest validPublishRequest(BigDecimal maxWeight, BigDecimal maxVolume) {
        return new PublishTripRequest(
                10L, "Lucknow", new BigDecimal("26.846700"), new BigDecimal("80.946200"),
                "Delhi", new BigDecimal("28.704100"), new BigDecimal("77.102500"),
                new BigDecimal("60.00"), maxWeight, maxVolume,
                NOW.plus(1, ChronoUnit.DAYS), NOW.plus(2, ChronoUnit.DAYS), true, "Return load"
        );
    }

    private Trip sampleTrip(TripStatus status, BigDecimal reservedWeight) {
        Trip trip = new Trip(
                truck, "Lucknow", new BigDecimal("26.846700"), new BigDecimal("80.946200"),
                "Delhi", new BigDecimal("28.704100"), new BigDecimal("77.102500"),
                new BigDecimal("535.40"), new BigDecimal("60.00"), new BigDecimal("1500.00"),
                NOW.plus(1, ChronoUnit.DAYS), NOW.plus(2, ChronoUnit.DAYS)
        );
        ReflectionTestUtils.setField(trip, "id", 42L);
        trip.setStatus(status);
        trip.setReservedWeightKg(reservedWeight);
        return trip;
    }
}

