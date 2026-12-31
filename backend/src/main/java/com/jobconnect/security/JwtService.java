package com.jobconnect.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.UUID;

@Service
public class JwtService {
    private static final String ISSUER = "jobconnect";
    private final SecretKey signingKey;
    private final JwtSettings settings;
    private final Clock clock;

    public JwtService(JwtSettings settings, Clock clock) {
        this.settings = settings;
        this.clock = clock;
        if (settings.getSecretBase64() == null || settings.getSecretBase64().isBlank()) {
            throw new IllegalStateException("JWT_SECRET_BASE64 must be configured");
        }
        byte[] keyBytes;
        try {
            keyBytes = Base64.getDecoder().decode(settings.getSecretBase64());
        } catch (IllegalArgumentException exception) {
            throw new IllegalStateException("JWT_SECRET_BASE64 must contain valid Base64", exception);
        }
        if (keyBytes.length < 32) {
            throw new IllegalStateException("JWT_SECRET_BASE64 must decode to at least 32 bytes for HS256");
        }
        if (settings.getAccessTokenTtlSeconds() <= 0 || settings.getRefreshTokenTtlSeconds() <= 0) {
            throw new IllegalStateException("JWT token lifetimes must be positive");
        }
        this.signingKey = new SecretKeySpec(keyBytes, "HmacSHA256");
    }

    public String createAccessToken(UUID userId, String role, int tokenVersion) {
        Instant issuedAt = clock.instant();
        Instant expiresAt = issuedAt.plusSeconds(settings.getAccessTokenTtlSeconds());
        return Jwts.builder()
                .issuer(ISSUER)
                .subject(userId.toString())
                .claim("role", role)
                .claim("token_version", tokenVersion)
                .issuedAt(Date.from(issuedAt))
                .expiration(Date.from(expiresAt))
                .signWith(signingKey)
                .compact();
    }

    public JwtClaims parseAccessToken(String token) {
        Claims claims = Jwts.parser()
                .verifyWith(signingKey)
                .requireIssuer(ISSUER)
                .clock(() -> Date.from(clock.instant()))
                .build()
                .parseSignedClaims(token)
                .getPayload();
        try {
            String subject = claims.getSubject();
            String role = claims.get("role", String.class);
            Integer version = claims.get("token_version", Integer.class);
            if (subject == null || role == null || version == null || version < 0) {
                throw new IllegalArgumentException("Required JWT claims are missing");
            }
            return new JwtClaims(UUID.fromString(subject), role, version);
        } catch (RuntimeException exception) {
            throw new IllegalArgumentException("JWT claims are invalid", exception);
        }
    }

    public long getAccessTokenTtlSeconds() {
        return settings.getAccessTokenTtlSeconds();
    }

    public long getRefreshTokenTtlSeconds() {
        return settings.getRefreshTokenTtlSeconds();
    }
}
