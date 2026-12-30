package com.backhaulx.user.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.backhaulx.common.exception.BusinessRuleException;
import com.backhaulx.common.exception.ConflictException;
import com.backhaulx.common.exception.ForbiddenException;
import com.backhaulx.common.exception.UnauthorizedException;
import com.backhaulx.security.JwtProperties;
import com.backhaulx.security.JwtService;
import com.backhaulx.user.dto.ChangePasswordRequest;
import com.backhaulx.user.dto.LoginRequest;
import com.backhaulx.user.dto.RegisterRequest;
import com.backhaulx.user.dto.UserResponse;
import com.backhaulx.user.entity.ShipperType;
import com.backhaulx.user.entity.User;
import com.backhaulx.user.entity.UserRole;
import com.backhaulx.user.entity.UserStatus;
import com.backhaulx.user.repository.UserRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock
    private UserRepository userRepository;

    private PasswordEncoder passwordEncoder;
    private AuthService authService;
    private UserService userService;

    @BeforeEach
    void setUp() {
        passwordEncoder = new BCryptPasswordEncoder(4);
        JwtService jwtService = new JwtService(
                new JwtProperties("unit-test-secret-key-at-least-32-bytes-long-0123456789", 3_600_000L),
                Clock.fixed(Instant.parse("2026-12-30T17:00:00Z"), ZoneOffset.UTC)
        );
        authService = new AuthService(userRepository, passwordEncoder, jwtService);
        userService = new UserService(userRepository, passwordEncoder);
    }

    @Test
    void register_blocksAdminRole() {
        RegisterRequest req = new RegisterRequest(
                "Admin User", "admin@example.com", "9876543210", "Strong@123",
                UserRole.ADMIN, null, null, "Delhi", "HQ"
        );
        assertThatThrownBy(() -> authService.register(req))
                .isInstanceOf(ForbiddenException.class)
                .hasMessageContaining("ADMIN");
    }

    @Test
    void register_enforcesShipperTypeRules() {
        RegisterRequest shipperMissingType = new RegisterRequest(
                "Farmer", "farmer@example.com", "9876543210", "Strong@123",
                UserRole.SHIPPER, null, null, "Lucknow", "Village"
        );
        assertThatThrownBy(() -> authService.register(shipperMissingType))
                .isInstanceOf(BusinessRuleException.class);

        RegisterRequest ownerWithType = new RegisterRequest(
                "Owner", "owner@example.com", "9876543211", "Strong@123",
                UserRole.TRUCK_OWNER, ShipperType.FARMER, "Fleet", "Delhi", "Yard"
        );
        assertThatThrownBy(() -> authService.register(ownerWithType))
                .isInstanceOf(BusinessRuleException.class);
    }

    @Test
    void register_rejectsDuplicateEmailAndPhone() {
        RegisterRequest req = new RegisterRequest(
                "Farmer", "dup@example.com", "9876543210", "Strong@123",
                UserRole.SHIPPER, ShipperType.FARMER, null, "Lucknow", "Mandi"
        );
        when(userRepository.existsByEmail("dup@example.com")).thenReturn(true);
        assertThatThrownBy(() -> authService.register(req)).isInstanceOf(ConflictException.class);

        when(userRepository.existsByEmail("dup@example.com")).thenReturn(false);
        when(userRepository.existsByPhone("9876543210")).thenReturn(true);
        assertThatThrownBy(() -> authService.register(req)).isInstanceOf(ConflictException.class);
    }

    @Test
    void register_hashesPasswordWithBcrypt() {
        RegisterRequest req = new RegisterRequest(
                "Farmer Ram", "RAM@Example.com", "9876543210", "Strong@123",
                UserRole.SHIPPER, ShipperType.FARMER, "Ram Farms", "Lucknow", "Road"
        );
        when(userRepository.existsByEmail("ram@example.com")).thenReturn(false);
        when(userRepository.existsByPhone("9876543210")).thenReturn(false);
        when(userRepository.save(any(User.class))).thenAnswer(inv -> {
            User u = inv.getArgument(0);
            ReflectionTestUtils.setField(u, "id", 10L);
            assertThat(u.getPasswordHash()).isNotEqualTo("Strong@123");
            assertThat(passwordEncoder.matches("Strong@123", u.getPasswordHash())).isTrue();
            return u;
        });

        UserResponse res = authService.register(req);
        assertThat(res.email()).isEqualTo("ram@example.com");
        assertThat(res.role()).isEqualTo(UserRole.SHIPPER);
        assertThat(res.status()).isEqualTo(UserStatus.ACTIVE);
    }

    @Test
    void login_returnsIdenticalGenericErrorForUnknownAndWrongPassword() {
        User user = new User("A", "a@example.com", "9876543210", passwordEncoder.encode("Correct@1"), UserRole.SHIPPER);
        when(userRepository.findByEmail("missing@example.com")).thenReturn(Optional.empty());
        when(userRepository.findByEmail("a@example.com")).thenReturn(Optional.of(user));

        assertThatThrownBy(() -> authService.login(new LoginRequest("missing@example.com", "Wrong@123")))
                .isInstanceOf(UnauthorizedException.class)
                .hasMessage("Invalid email or password.");

        assertThatThrownBy(() -> authService.login(new LoginRequest("a@example.com", "Wrong@123")))
                .isInstanceOf(UnauthorizedException.class)
                .hasMessage("Invalid email or password.");
    }

    @Test
    void login_rejectsSuspendedUserAfterPasswordVerification() {
        User suspended = new User("S", "s@example.com", "9876543210", passwordEncoder.encode("Correct@1"), UserRole.SHIPPER);
        suspended.setStatus(UserStatus.SUSPENDED);
        when(userRepository.findByEmail("s@example.com")).thenReturn(Optional.of(suspended));

        // Wrong password still returns generic 401 (no status leak)
        assertThatThrownBy(() -> authService.login(new LoginRequest("s@example.com", "Wrong@123")))
                .isInstanceOf(UnauthorizedException.class)
                .hasMessage("Invalid email or password.");

        // Correct password reveals suspension cleanly
        assertThatThrownBy(() -> authService.login(new LoginRequest("s@example.com", "Correct@1")))
                .isInstanceOf(ForbiddenException.class);
    }

    @Test
    void adminCannotSuspendSelfAndPasswordChangeChecksCurrentPassword() {
        User user = new User("U", "u@example.com", "9876543210", passwordEncoder.encode("OldPass@1"), UserRole.ADMIN);
        ReflectionTestUtils.setField(user, "id", 7L);
        when(userRepository.findById(7L)).thenReturn(Optional.of(user));

        assertThatThrownBy(() -> userService.suspendUser(7L, 7L))
                .isInstanceOf(BusinessRuleException.class);

        assertThatThrownBy(() -> userService.changePassword(7L, new ChangePasswordRequest("Wrong@123", "NewPass@2")))
                .isInstanceOf(UnauthorizedException.class);

        assertThatThrownBy(() -> userService.changePassword(7L, new ChangePasswordRequest("OldPass@1", "OldPass@1")))
                .isInstanceOf(BusinessRuleException.class);
    }
}

