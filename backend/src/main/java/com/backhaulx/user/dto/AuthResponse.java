package com.backhaulx.user.dto;

import java.time.Instant;

public record AuthResponse(
        String accessToken,
        String tokenType,
        Instant expiresAt,
        long expiresInMs,
        UserResponse user
) {
}

