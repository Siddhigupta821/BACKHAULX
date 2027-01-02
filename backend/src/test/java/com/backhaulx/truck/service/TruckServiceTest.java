package com.backhaulx.truck.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import com.backhaulx.booking.repository.BookingRepository;
import com.backhaulx.common.exception.BusinessRuleException;
import com.backhaulx.common.exception.ConflictException;
import com.backhaulx.common.exception.ForbiddenException;
import com.backhaulx.trip.repository.TripRepository;
import com.backhaulx.truck.dto.RegisterTruckRequest;
import com.backhaulx.truck.dto.TruckResponse;
import com.backhaulx.truck.dto.UpdateTruckAvailabilityRequest;
import com.backhaulx.truck.dto.UpdateTruckRequest;
import com.backhaulx.truck.entity.Truck;
import com.backhaulx.truck.entity.TruckAvailabilityStatus;
import com.backhaulx.truck.entity.VehicleCategory;
import com.backhaulx.truck.entity.VerificationStatus;
import com.backhaulx.truck.repository.TruckRepository;
import com.backhaulx.user.entity.User;
import com.backhaulx.user.entity.UserRole;
import com.backhaulx.user.repository.UserRepository;
import java.math.BigDecimal;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class TruckServiceTest {

    @Mock private TruckRepository truckRepository;
    @Mock private UserRepository userRepository;
    @Mock private TripRepository tripRepository;
    @Mock private BookingRepository bookingRepository;

    private TruckService truckService;
    private User owner;
    private Truck truck;

    @BeforeEach
    void setUp() {
        truckService = new TruckService(truckRepository, userRepository, tripRepository, bookingRepository);
        owner = new User("Owner", "owner@example.com", "9876543210", "hash", UserRole.TRUCK_OWNER);
        ReflectionTestUtils.setField(owner, "id", 1L);
        truck = new Truck(owner, "UP32 AB 1234", VehicleCategory.LCV, new BigDecimal("2000.00"), "VEGETABLES,GRAINS");
        ReflectionTestUtils.setField(truck, "id", 10L);
    }

    @Test
    void registerTruck_assignsOwnerAndStartsPending() {
        RegisterTruckRequest req = new RegisterTruckRequest(
                "up32  ab 1234", VehicleCategory.LCV,
                new BigDecimal("2000.00"), new BigDecimal("12.000"),
                "vegetables, grains, VEGETABLES"
        );
        when(userRepository.findById(1L)).thenReturn(Optional.of(owner));
        when(truckRepository.existsByRegistrationNumber("UP32 AB 1234")).thenReturn(false);
        when(truckRepository.save(any(Truck.class))).thenAnswer(inv -> {
            Truck t = inv.getArgument(0);
            ReflectionTestUtils.setField(t, "id", 10L);
            return t;
        });

        TruckResponse res = truckService.registerTruck(1L, req);
        assertThat(res.ownerId()).isEqualTo(1L);
        assertThat(res.registrationNumber()).isEqualTo("UP32 AB 1234");
        assertThat(res.allowedCargoCategories()).isEqualTo("VEGETABLES,GRAINS");
        assertThat(res.verificationStatus()).isEqualTo(VerificationStatus.PENDING);
        assertThat(res.availabilityStatus()).isEqualTo(TruckAvailabilityStatus.AVAILABLE);
    }

    @Test
    void registerTruck_rejectsDuplicateRegistrationAndBadCargo() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(owner));
        when(truckRepository.existsByRegistrationNumber("UP32 AB 1234")).thenReturn(true);

        RegisterTruckRequest dup = new RegisterTruckRequest(
                "UP32 AB 1234", VehicleCategory.LCV, new BigDecimal("1000.00"), null, "GRAINS"
        );
        assertThatThrownBy(() -> truckService.registerTruck(1L, dup))
                .isInstanceOf(ConflictException.class);

        when(truckRepository.existsByRegistrationNumber("UP32 XY 9999")).thenReturn(false);
        RegisterTruckRequest badCargo = new RegisterTruckRequest(
                "UP32 XY 9999", VehicleCategory.LCV, new BigDecimal("1000.00"), null, "URANIUM"
        );
        assertThatThrownBy(() -> truckService.registerTruck(1L, badCargo))
                .isInstanceOf(BusinessRuleException.class);
    }

    @Test
    void otherOwnerCannotViewUpdateOrChangeAvailability() {
        when(truckRepository.findById(10L)).thenReturn(Optional.of(truck));

        assertThatThrownBy(() -> truckService.getTruckById(10L, 99L, UserRole.TRUCK_OWNER))
                .isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> truckService.updateTruck(
                10L, 99L,
                new UpdateTruckRequest(VehicleCategory.LCV, new BigDecimal("2500.00"), null, "GRAINS")
        )).isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> truckService.updateAvailability(
                10L, 99L,
                new UpdateTruckAvailabilityRequest(TruckAvailabilityStatus.INACTIVE)
        )).isInstanceOf(ForbiddenException.class);
    }

    @Test
    void blocksUpdateOrDeactivationWhenActiveTripsExist() {
        when(truckRepository.findById(10L)).thenReturn(Optional.of(truck));
        when(tripRepository.existsByTruckIdAndStatusIn(eq(10L), any())).thenReturn(true);

        assertThatThrownBy(() -> truckService.updateTruck(
                10L, 1L,
                new UpdateTruckRequest(VehicleCategory.LCV, new BigDecimal("2500.00"), null, "GRAINS")
        )).isInstanceOf(ConflictException.class);

        assertThatThrownBy(() -> truckService.updateAvailability(
                10L, 1L,
                new UpdateTruckAvailabilityRequest(TruckAvailabilityStatus.IN_MAINTENANCE)
        )).isInstanceOf(ConflictException.class);
    }

    @Test
    void adminVerifyAndRejectRespectStateAndActiveCommitments() {
        when(truckRepository.findById(10L)).thenReturn(Optional.of(truck));
        when(truckRepository.save(any(Truck.class))).thenAnswer(inv -> inv.getArgument(0));

        TruckResponse verified = truckService.verifyTruck(10L);
        assertThat(verified.verificationStatus()).isEqualTo(VerificationStatus.VERIFIED);

        assertThatThrownBy(() -> truckService.verifyTruck(10L))
                .isInstanceOf(ConflictException.class);

        when(tripRepository.existsByTruckIdAndStatusIn(eq(10L), any())).thenReturn(true);
        assertThatThrownBy(() -> truckService.rejectTruck(10L))
                .isInstanceOf(ConflictException.class);

        when(tripRepository.existsByTruckIdAndStatusIn(eq(10L), any())).thenReturn(false);
        when(bookingRepository.existsByTruckIdAndStatusIn(eq(10L), any())).thenReturn(false);
        TruckResponse rejected = truckService.rejectTruck(10L);
        assertThat(rejected.verificationStatus()).isEqualTo(VerificationStatus.REJECTED);
    }
}

