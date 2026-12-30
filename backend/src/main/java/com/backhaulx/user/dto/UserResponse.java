package com.backhaulx.user.dto;

import com.backhaulx.user.entity.ShipperType;
import com.backhaulx.user.entity.UserRole;
import com.backhaulx.user.entity.UserStatus;
import java.math.BigDecimal;
import java.time.Instant;

/**
 * Safe user representation returned by APIs. Never contains {@code passwordHash}.
 */
public record UserResponse(
        Long id,
        String fullName,
        String email,
        String phone,
        UserRole role,
        ShipperType shipperType,
        String businessName,
        String city,
        String address,
        UserStatus status,
        BigDecimal avgRating,
        int ratingCount,
        Instant createdAt,
        Instant updatedAt
) {
}

