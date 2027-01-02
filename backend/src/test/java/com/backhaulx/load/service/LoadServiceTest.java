package com.backhaulx.load.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.backhaulx.booking.repository.BookingItemRepository;
import com.backhaulx.common.cargo.CargoCategory;
import com.backhaulx.common.exception.BusinessRuleException;
import com.backhaulx.common.exception.ConflictException;
import com.backhaulx.common.exception.ForbiddenException;
import com.backhaulx.integration.routing.RouteEstimate;
import com.backhaulx.integration.routing.RouteSource;
import com.backhaulx.integration.routing.RoutingPort;
import com.backhaulx.load.dto.CreateLoadRequest;
import com.backhaulx.load.dto.LoadResponse;
import com.backhaulx.load.dto.UpdateLoadRequest;
import com.backhaulx.load.entity.LoadRequest;
import com.backhaulx.load.entity.LoadStatus;
import com.backhaulx.load.repository.LoadRequestRepository;
import com.backhaulx.user.entity.User;
import com.backhaulx.user.entity.UserRole;
import com.backhaulx.user.repository.UserRepository;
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
class LoadServiceTest {

    private static final Instant NOW = Instant.parse("2027-01-02T14:00:00Z");

    @Mock private LoadRequestRepository loadRequestRepository;
    @Mock private UserRepository userRepository;
    @Mock private BookingItemRepository bookingItemRepository;
    @Mock private RoutingPort routingPort;

    private LoadService loadService;
    private User shipper;
    private LoadRequest existingLoad;

    @BeforeEach
    void setUp() {
        loadService = new LoadService(
                loadRequestRepository, userRepository, bookingItemRepository, routingPort,
                Clock.fixed(NOW, ZoneOffset.UTC)
        );
        shipper = new User("Farmer", "farmer@example.com", "9876543210", "hash", UserRole.SHIPPER);
        ReflectionTestUtils.setField(shipper, "id", 1L);
        existingLoad = new LoadRequest(
                shipper, "Potatoes", "Lucknow", "Mandi Rd",
                new BigDecimal("26.846700"), new BigDecimal("80.946200"),
                "Delhi", "Azadpur", new BigDecimal("28.704100"), new BigDecimal("77.102500"),
                new BigDecimal("535.40"), CargoCategory.VEGETABLES, new BigDecimal("200.00"),
                NOW.plus(1, ChronoUnit.DAYS), NOW.plus(3, ChronoUnit.DAYS)
        );
        ReflectionTestUtils.setField(existingLoad, "id", 101L);
    }

    @Test
    void createLoad_computesVolumeNormalizesHandlingAndSetsOpen() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(shipper));
        when(routingPort.estimateRoute(any(), any()))
                .thenReturn(new RouteEstimate(new BigDecimal("535.40"), 643, RouteSource.HAVERSINE_FALLBACK));
        when(loadRequestRepository.saveAndFlush(any(LoadRequest.class))).thenAnswer(inv -> {
            LoadRequest l = inv.getArgument(0);
            ReflectionTestUtils.setField(l, "id", 101L);
            return l;
        });

        CreateLoadRequest req = new CreateLoadRequest(
                "Fresh Potatoes", "Lucknow", "Mandi Rd",
                new BigDecimal("26.846700"), new BigDecimal("80.946200"),
                "Delhi", "Azadpur", new BigDecimal("28.704100"), new BigDecimal("77.102500"),
                CargoCategory.VEGETABLES, "4 sacks", new BigDecimal("200.00"),
                new BigDecimal("100.00"), new BigDecimal("50.00"), new BigDecimal("60.00"), null,
                true, 24, "keep_dry, FRAGILE, keep_dry",
                NOW.plus(1, ChronoUnit.DAYS), NOW.plus(3, ChronoUnit.DAYS)
        );

        LoadResponse res = loadService.createLoad(1L, req);
        assertThat(res.id()).isEqualTo(101L);
        assertThat(res.shipperId()).isEqualTo(1L);
        assertThat(res.status()).isEqualTo(LoadStatus.OPEN);
        assertThat(res.volumeM3()).isEqualByComparingTo("0.300");
        assertThat(res.specialHandling()).isEqualTo("KEEP_DRY,FRAGILE");
        assertThat(res.directDistanceKm()).isEqualByComparingTo("535.40");
    }

    @Test
    void createLoad_rejectsInvalidWeightDimensionsScheduleAndHandling() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(shipper));

        // Zero weight
        assertThatThrownBy(() -> loadService.createLoad(1L, buildCreateReq(BigDecimal.ZERO, null, null, false, null, null, 1, 3)))
                .isInstanceOf(BusinessRuleException.class);
        // Partial dimensions
        assertThatThrownBy(() -> loadService.createLoad(1L, buildCreateReq(new BigDecimal("100"), new BigDecimal("50"), null, false, null, null, 1, 3)))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("together");
        // Past pickup deadline
        assertThatThrownBy(() -> loadService.createLoad(1L, buildCreateReq(new BigDecimal("100"), null, null, false, null, null, -1, 3)))
                .isInstanceOf(BusinessRuleException.class);
        // Delivery before pickup
        assertThatThrownBy(() -> loadService.createLoad(1L, buildCreateReq(new BigDecimal("100"), null, null, false, null, null, 3, 2)))
                .isInstanceOf(BusinessRuleException.class);
        // Non-perishable with maxTransitHours
        assertThatThrownBy(() -> loadService.createLoad(1L, buildCreateReq(new BigDecimal("100"), null, null, false, 12, null, 1, 3)))
                .isInstanceOf(BusinessRuleException.class);
        // Unknown handling flag
        assertThatThrownBy(() -> loadService.createLoad(1L, buildCreateReq(new BigDecimal("100"), null, null, false, null, "EXPLOSIVE", 1, 3)))
                .isInstanceOf(BusinessRuleException.class);
    }

    @Test
    void ownershipAndLifecycleGuardsWorkCorrectly() {
        when(loadRequestRepository.findById(101L)).thenReturn(Optional.of(existingLoad));
        assertThatThrownBy(() -> loadService.getLoadById(101L, 99L, UserRole.SHIPPER))
                .isInstanceOf(ForbiddenException.class);
        assertThat(loadService.getLoadById(101L, 99L, UserRole.ADMIN).id()).isEqualTo(101L);

        when(loadRequestRepository.findByIdForUpdate(101L)).thenReturn(Optional.of(existingLoad));
        assertThatThrownBy(() -> loadService.updateLoad(101L, 99L, validUpdateReq(0L)))
                .isInstanceOf(ForbiddenException.class);

        when(bookingItemRepository.existsByActiveLoadGuard(101L)).thenReturn(true);
        assertThatThrownBy(() -> loadService.updateLoad(101L, 1L, validUpdateReq(0L)))
                .isInstanceOf(ConflictException.class);
        assertThatThrownBy(() -> loadService.cancelLoad(101L, 1L, UserRole.SHIPPER))
                .isInstanceOf(ConflictException.class);

        when(bookingItemRepository.existsByActiveLoadGuard(101L)).thenReturn(false);
        ReflectionTestUtils.setField(existingLoad, "version", 2L);
        assertThatThrownBy(() -> loadService.updateLoad(101L, 1L, validUpdateReq(1L)))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("modified");

        when(loadRequestRepository.saveAndFlush(any(LoadRequest.class))).thenAnswer(inv -> inv.getArgument(0));
        LoadResponse cancelled = loadService.cancelLoad(101L, 1L, UserRole.SHIPPER);
        assertThat(cancelled.status()).isEqualTo(LoadStatus.CANCELLED);

        assertThatThrownBy(() -> loadService.cancelLoad(101L, 1L, UserRole.SHIPPER))
                .isInstanceOf(ConflictException.class);
        assertThatThrownBy(() -> loadService.updateLoad(101L, 1L, validUpdateReq(2L)))
                .isInstanceOf(ConflictException.class);
    }

    private CreateLoadRequest buildCreateReq(
            BigDecimal weight, BigDecimal length, BigDecimal width,
            boolean perishable, Integer maxTransit, String handling,
            int pickupPlusDays, int deliveryPlusDays
    ) {
        return new CreateLoadRequest(
                "Load", "Lucknow", "Addr",
                new BigDecimal("26.846700"), new BigDecimal("80.946200"),
                "Delhi", "Addr2", new BigDecimal("28.704100"), new BigDecimal("77.102500"),
                CargoCategory.VEGETABLES, null, weight, length, width, null, null,
                perishable, maxTransit, handling,
                NOW.plus(pickupPlusDays, ChronoUnit.DAYS), NOW.plus(deliveryPlusDays, ChronoUnit.DAYS)
        );
    }

    private UpdateLoadRequest validUpdateReq(Long version) {
        return new UpdateLoadRequest(
                "Updated", "Lucknow", "Mandi Rd",
                new BigDecimal("26.846700"), new BigDecimal("80.946200"),
                "Delhi", "Azadpur", new BigDecimal("28.704100"), new BigDecimal("77.102500"),
                CargoCategory.VEGETABLES, "Updated note", new BigDecimal("220.00"),
                null, null, null, new BigDecimal("0.400"),
                true, 24, "KEEP_DRY",
                NOW.plus(2, ChronoUnit.DAYS), NOW.plus(4, ChronoUnit.DAYS), version
        );
    }
}

