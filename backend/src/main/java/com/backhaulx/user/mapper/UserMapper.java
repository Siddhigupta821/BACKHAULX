package com.backhaulx.user.mapper;

import com.backhaulx.user.dto.UserResponse;
import com.backhaulx.user.entity.User;

public final class UserMapper {

    private UserMapper() {
    }

    public static UserResponse toResponse(User user) {
        return new UserResponse(
                user.getId(),
                user.getFullName(),
                user.getEmail(),
                user.getPhone(),
                user.getRole(),
                user.getShipperType(),
                user.getBusinessName(),
                user.getCity(),
                user.getAddress(),
                user.getStatus(),
                user.getAvgRating(),
                user.getRatingCount(),
                user.getCreatedAt(),
                user.getUpdatedAt()
        );
    }
}

