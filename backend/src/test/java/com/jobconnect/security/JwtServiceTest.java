package com.jobconnect.security;

import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class JwtServiceTest {
    private static final String SECRET = Base64.getEncoder().encodeToString(
            "jobconnect-test-key-material-at-least-32-bytes".getBytes(java.nio.charset.StandardCharsets.UTF_8));

    @Test
    void createsAndParsesUserRoleAndTokenVersionClaims() {
        JwtService service = service(Clock.fixed(Instant.parse("2026-01-01T00:00:00Z"), ZoneOffset.UTC), 300);
        UUID userId = UUID.randomUUID();

        JwtClaims claims = service.parseAccessToken(service.createAccessToken(userId, "CANDIDATE", 4));

        assertEquals(userId, claims.userId());
        assertEquals("CANDIDATE", claims.role());
        assertEquals(4, claims.tokenVersion());
    }

    @Test
    void rejectsExpiredAccessToken() {
        Instant issued = Instant.parse("2026-01-01T00:00:00Z");
        JwtService issuer = service(Clock.fixed(issued, ZoneOffset.UTC), 60);
        String token = issuer.createAccessToken(UUID.randomUUID(), "ADMIN", 0);
        JwtService verifier = service(Clock.fixed(issued.plusSeconds(61), ZoneOffset.UTC), 60);

        assertThrows(ExpiredJwtException.class, () -> verifier.parseAccessToken(token));
    }

    @Test
    void rejectsTokenSignedWithDifferentSecret() {
        JwtService issuer = service(Clock.systemUTC(), 60);
        JwtSettings otherSettings = settings(Base64.getEncoder().encodeToString(
                "different-test-key-material-at-least-32-bytes".getBytes(java.nio.charset.StandardCharsets.UTF_8)), 60);
        JwtService verifier = new JwtService(otherSettings, Clock.systemUTC());

        assertThrows(JwtException.class, () -> verifier.parseAccessToken(
                issuer.createAccessToken(UUID.randomUUID(), "EMPLOYER", 0)));
    }

    private static JwtService service(Clock clock, long ttl) {
        return new JwtService(settings(SECRET, ttl), clock);
    }

    private static JwtSettings settings(String secret, long ttl) {
        JwtSettings settings = new JwtSettings();
        settings.setSecretBase64(secret);
        settings.setAccessTokenTtlSeconds(ttl);
        settings.setRefreshTokenTtlSeconds(600);
        return settings;
    }
}
