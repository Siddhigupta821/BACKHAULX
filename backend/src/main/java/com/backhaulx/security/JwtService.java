package com.backhaulx.security;

import com.backhaulx.user.entity.UserRole;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.Date;
import javax.crypto.SecretKey;
import org.springframework.stereotype.Service;

/**
 * Issues and validates HS256 JWT access tokens containing only non-sensitive claims
 * ({@code sub} userId, {@code email}, {@code role}, {@code iat}, {@code exp}).
 */
@Service
public class JwtService {

    private static final int MIN_SECRET_BYTES = 32;

    private final SecretKey signingKey;
    private final long expirationMs;
    private final Clock clock;

    public JwtService(JwtProperties properties, Clock clock) {
        byte[] keyBytes = properties.secret().getBytes(StandardCharsets.UTF_8);
        if (keyBytes.length < MIN_SECRET_BYTES) {
            throw new IllegalStateException(
                    "JWT_SECRET must be at least 32 bytes (256 bits) for HS256 signing."
            );
        }
        this.signingKey = Keys.hmacShaKeyFor(keyBytes);
        this.expirationMs = properties.expirationMs();
        this.clock = clock;
    }

    public TokenDetails generateAccessToken(Long userId, String email, UserRole role) {
        Instant issuedAt = Instant.now(clock);
        Instant expiresAt = issuedAt.plusMillis(expirationMs);

        String token = Jwts.builder()
                .subject(String.valueOf(userId))
                .claim("email", email)
                .claim("role", role.name())
                .issuedAt(Date.from(issuedAt))
                .expiration(Date.from(expiresAt))
                .signWith(signingKey, Jwts.SIG.HS256)
                .compact();

        return new TokenDetails(token, expiresAt, expirationMs);
    }

    /**
     * Parses and verifies signature, expiration, and required claims.
     * Throws {@link JwtException} or {@link IllegalArgumentException} for invalid tokens.
     */
    public ParsedToken parseAndValidate(String token) {
        Claims claims = Jwts.parser()
                .verifyWith(signingKey)
                .clock(() -> Date.from(Instant.now(clock)))
                .build()
                .parseSignedClaims(token)
                .getPayload();

        String subject = claims.getSubject();
        String email = claims.get("email", String.class);
        String roleStr = claims.get("role", String.class);

        if (subject == null || email == null || roleStr == null) {
            throw new JwtException("Token is missing required claims.");
        }

        long userId;
        try {
            userId = Long.parseLong(subject);
        } catch (NumberFormatException ex) {
            throw new JwtException("Token subject is not a valid user ID.");
        }

        UserRole role;
        try {
            role = UserRole.valueOf(roleStr);
        } catch (IllegalArgumentException ex) {
            throw new JwtException("Token role claim is invalid.");
        }

        return new ParsedToken(userId, email, role);
    }

    public record TokenDetails(String token, Instant expiresAt, long expiresInMs) {
    }

    public record ParsedToken(Long userId, String email, UserRole role) {
    }
}

