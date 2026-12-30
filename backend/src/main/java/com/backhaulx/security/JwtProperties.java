package com.backhaulx.security;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Strongly typed JWT settings bound from {@code backhaulx.jwt.*}.
 */
@Validated
@ConfigurationProperties(prefix = "backhaulx.jwt")
public record JwtProperties(
        @NotBlank(message = "JWT_SECRET must be configured via environment variable")
        String secret,
        @Positive(message = "JWT expiration must be positive milliseconds")
        long expirationMs
) {
}

