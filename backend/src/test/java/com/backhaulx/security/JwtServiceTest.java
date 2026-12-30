package com.backhaulx.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.backhaulx.user.entity.UserRole;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import org.junit.jupiter.api.Test;

class JwtServiceTest {

    private static final String SECRET = "unit-test-secret-key-at-least-32-bytes-long-0123456789";
    private static final Instant NOW = Instant.parse("2026-12-30T17:00:00Z");

    @Test
    void generateAndParseValidToken() {
        JwtService service = new JwtService(new JwtProperties(SECRET, 3_600_000L), Clock.fixed(NOW, ZoneOffset.UTC));

        JwtService.TokenDetails details = service.generateAccessToken(42L, "farmer@example.com", UserRole.SHIPPER);
        JwtService.ParsedToken parsed = service.parseAndValidate(details.token());

        assertThat(parsed.userId()).isEqualTo(42L);
        assertThat(parsed.email()).isEqualTo("farmer@example.com");
        assertThat(parsed.role()).isEqualTo(UserRole.SHIPPER);
        assertThat(details.expiresAt()).isEqualTo(NOW.plusMillis(3_600_000L));

        // Payload must not contain password or hash fields
        String payloadJson = new String(Base64.getUrlDecoder().decode(details.token().split("\\.")[1]));
        assertThat(payloadJson).doesNotContainIgnoringCase("password").doesNotContainIgnoringCase("hash");
    }

    @Test
    void rejectsShortSigningSecret() {
        assertThatThrownBy(() -> new JwtService(new JwtProperties("too-short", 60_000L), Clock.fixed(NOW, ZoneOffset.UTC)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("32 bytes");
    }

    @Test
    void rejectsExpiredToken() {
        JwtService issuer = new JwtService(new JwtProperties(SECRET, 1_000L), Clock.fixed(NOW, ZoneOffset.UTC));
        String token = issuer.generateAccessToken(1L, "a@example.com", UserRole.TRUCK_OWNER).token();

        JwtService verifier = new JwtService(new JwtProperties(SECRET, 1_000L), Clock.fixed(NOW.plusSeconds(5), ZoneOffset.UTC));
        assertThatThrownBy(() -> verifier.parseAndValidate(token))
                .isInstanceOf(ExpiredJwtException.class);
    }

    @Test
    void rejectsTamperedAndMalformedTokens() {
        JwtService service = new JwtService(new JwtProperties(SECRET, 3_600_000L), Clock.fixed(NOW, ZoneOffset.UTC));
        String token = service.generateAccessToken(1L, "a@example.com", UserRole.SHIPPER).token();
        String tampered = token.substring(0, token.length() - 2) + "XX";

        assertThatThrownBy(() -> service.parseAndValidate(tampered)).isInstanceOf(JwtException.class);
        assertThatThrownBy(() -> service.parseAndValidate("not-a-jwt")).isInstanceOf(JwtException.class);
    }
}

