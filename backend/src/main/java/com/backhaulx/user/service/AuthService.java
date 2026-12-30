package com.backhaulx.user.service;

import com.backhaulx.common.exception.BusinessRuleException;
import com.backhaulx.common.exception.ConflictException;
import com.backhaulx.common.exception.ForbiddenException;
import com.backhaulx.common.exception.UnauthorizedException;
import com.backhaulx.security.JwtService;
import com.backhaulx.security.JwtService.TokenDetails;
import com.backhaulx.user.dto.AuthResponse;
import com.backhaulx.user.dto.LoginRequest;
import com.backhaulx.user.dto.RegisterRequest;
import com.backhaulx.user.dto.UserResponse;
import com.backhaulx.user.entity.User;
import com.backhaulx.user.entity.UserRole;
import com.backhaulx.user.entity.UserStatus;
import com.backhaulx.user.mapper.UserMapper;
import com.backhaulx.user.repository.UserRepository;
import java.util.Optional;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Handles public user registration and credential-based JWT login.
 */
@Service
public class AuthService {

    private static final String INVALID_CREDENTIALS_MSG = "Invalid email or password.";

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;

    public AuthService(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            JwtService jwtService
    ) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
    }

    @Transactional
    public UserResponse register(RegisterRequest request) {
        if (request.role() == UserRole.ADMIN) {
            throw new ForbiddenException(
                    "ADMIN_REGISTRATION_FORBIDDEN",
                    "ADMIN accounts cannot be created through public registration."
            );
        }

        if (request.role() == UserRole.SHIPPER && request.shipperType() == null) {
            throw new BusinessRuleException(
                    "SHIPPER_TYPE_REQUIRED",
                    "Shipper type is required when registering as SHIPPER."
            );
        }
        if (request.role() == UserRole.TRUCK_OWNER && request.shipperType() != null) {
            throw new BusinessRuleException(
                    "SHIPPER_TYPE_NOT_ALLOWED",
                    "Shipper type must not be provided when registering as TRUCK_OWNER."
            );
        }

        String normalizedEmail = request.email().trim().toLowerCase();
        String normalizedPhone = request.phone().trim();

        if (userRepository.existsByEmail(normalizedEmail)) {
            throw new ConflictException("EMAIL_ALREADY_EXISTS", "An account with this email already exists.");
        }
        if (userRepository.existsByPhone(normalizedPhone)) {
            throw new ConflictException("PHONE_ALREADY_EXISTS", "An account with this phone number already exists.");
        }

        String passwordHash = passwordEncoder.encode(request.password());
        User user = new User(
                request.fullName().trim(),
                normalizedEmail,
                normalizedPhone,
                passwordHash,
                request.role()
        );
        user.setShipperType(request.shipperType());
        user.setBusinessName(trimToNull(request.businessName()));
        user.setCity(trimToNull(request.city()));
        user.setAddress(trimToNull(request.address()));
        user.setStatus(UserStatus.ACTIVE);

        User saved = userRepository.save(user);
        return UserMapper.toResponse(saved);
    }

    @Transactional(readOnly = true)
    public AuthResponse login(LoginRequest request) {
        String normalizedEmail = request.email().trim().toLowerCase();
        Optional<User> userOpt = userRepository.findByEmail(normalizedEmail);

        if (userOpt.isEmpty()) {
            throw new UnauthorizedException("AUTHENTICATION_FAILED", INVALID_CREDENTIALS_MSG);
        }

        User user = userOpt.get();
        if (!passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            throw new UnauthorizedException("AUTHENTICATION_FAILED", INVALID_CREDENTIALS_MSG);
        }

        // Check suspension AFTER password matches so wrong guesses never leak account status
        if (user.getStatus() == UserStatus.SUSPENDED) {
            throw new ForbiddenException("ACCOUNT_SUSPENDED", "This account is suspended. Please contact an administrator.");
        }

        TokenDetails token = jwtService.generateAccessToken(user.getId(), user.getEmail(), user.getRole());
        return new AuthResponse(
                token.token(),
                "Bearer",
                token.expiresAt(),
                token.expiresInMs(),
                UserMapper.toResponse(user)
        );
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}

