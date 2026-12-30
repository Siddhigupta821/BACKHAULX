package com.backhaulx.user.service;

import com.backhaulx.common.dto.PageResponse;
import com.backhaulx.common.exception.BusinessRuleException;
import com.backhaulx.common.exception.ConflictException;
import com.backhaulx.common.exception.ResourceNotFoundException;
import com.backhaulx.common.exception.UnauthorizedException;
import com.backhaulx.user.dto.ChangePasswordRequest;
import com.backhaulx.user.dto.UpdateProfileRequest;
import com.backhaulx.user.dto.UserResponse;
import com.backhaulx.user.entity.User;
import com.backhaulx.user.entity.UserStatus;
import com.backhaulx.user.mapper.UserMapper;
import com.backhaulx.user.repository.UserRepository;
import java.util.Set;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Self-service profile management and admin user-status controls.
 */
@Service
public class UserService {

    private static final int MAX_PAGE_SIZE = 100;
    private static final Set<String> ALLOWED_SORT_FIELDS = Set.of(
            "id", "fullName", "email", "role", "status", "createdAt", "avgRating"
    );

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    public UserService(UserRepository userRepository, PasswordEncoder passwordEncoder) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Transactional(readOnly = true)
    public UserResponse getProfile(Long userId) {
        return UserMapper.toResponse(loadUser(userId));
    }

    @Transactional
    public UserResponse updateProfile(Long userId, UpdateProfileRequest request) {
        User user = loadUser(userId);
        String normalizedPhone = request.phone().trim();

        if (!normalizedPhone.equals(user.getPhone()) && userRepository.existsByPhone(normalizedPhone)) {
            throw new ConflictException("PHONE_ALREADY_EXISTS", "An account with this phone number already exists.");
        }

        user.setFullName(request.fullName().trim());
        user.setPhone(normalizedPhone);
        user.setBusinessName(trimToNull(request.businessName()));
        user.setCity(trimToNull(request.city()));
        user.setAddress(trimToNull(request.address()));

        return UserMapper.toResponse(userRepository.save(user));
    }

    @Transactional
    public void changePassword(Long userId, ChangePasswordRequest request) {
        User user = loadUser(userId);
        if (!passwordEncoder.matches(request.currentPassword(), user.getPasswordHash())) {
            throw new UnauthorizedException("INVALID_CURRENT_PASSWORD", "Current password is incorrect.");
        }
        if (passwordEncoder.matches(request.newPassword(), user.getPasswordHash())) {
            throw new BusinessRuleException(
                    "PASSWORD_UNCHANGED",
                    "New password must be different from the current password."
            );
        }
        user.setPasswordHash(passwordEncoder.encode(request.newPassword()));
        userRepository.save(user);
    }

    @Transactional(readOnly = true)
    public PageResponse<UserResponse> listUsers(int page, int size, String sortBy, String sortDir) {
        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);
        String safeSortField = ALLOWED_SORT_FIELDS.contains(sortBy) ? sortBy : "createdAt";
        Sort.Direction direction = "asc".equalsIgnoreCase(sortDir) ? Sort.Direction.ASC : Sort.Direction.DESC;

        Pageable pageable = PageRequest.of(safePage, safeSize, Sort.by(direction, safeSortField));
        Page<UserResponse> result = userRepository.findAll(pageable).map(UserMapper::toResponse);
        return PageResponse.from(result);
    }

    @Transactional
    public UserResponse suspendUser(Long targetUserId, Long actingAdminId) {
        if (targetUserId.equals(actingAdminId)) {
            throw new BusinessRuleException(
                    "CANNOT_SUSPEND_SELF",
                    "Administrators cannot suspend their own account."
            );
        }
        User user = loadUser(targetUserId);
        user.setStatus(UserStatus.SUSPENDED);
        return UserMapper.toResponse(userRepository.save(user));
    }

    @Transactional
    public UserResponse reactivateUser(Long targetUserId) {
        User user = loadUser(targetUserId);
        user.setStatus(UserStatus.ACTIVE);
        return UserMapper.toResponse(userRepository.save(user));
    }

    private User loadUser(Long userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("USER_NOT_FOUND", "User not found."));
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}

