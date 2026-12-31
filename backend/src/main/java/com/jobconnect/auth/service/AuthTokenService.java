package com.jobconnect.auth.service;

import com.jobconnect.common.service.DomainException;
import com.jobconnect.security.JwtService;
import com.jobconnect.user.User;
import org.springframework.stereotype.Service;

import java.net.InetAddress;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.UUID;

@Service
public class AuthTokenService {
    private final AuthService authService;
    private final JwtService jwtService;
    private final Clock clock;
    private final SecureRandom secureRandom = new SecureRandom();

    public AuthTokenService(AuthService authService, JwtService jwtService, Clock clock) {
        this.authService = authService;
        this.jwtService = jwtService;
        this.clock = clock;
    }

    public TokenPair login(String email, String password, String userAgent, InetAddress ipAddress) {
        User user = authService.authenticate(email, password);
        return issuePair(user, userAgent, ipAddress);
    }

    public TokenPair refresh(String rawRefreshToken, String userAgent, InetAddress ipAddress) {
        if (rawRefreshToken == null || rawRefreshToken.isBlank()) {
            throw new DomainException(401, "Refresh token không hợp lệ");
        }
        String replacement = generateRefreshToken();
        Instant expiry = clock.instant().plusSeconds(jwtService.getRefreshTokenTtlSeconds());
        User user = authService.rotateRefreshToken(hashRefreshToken(rawRefreshToken), hashRefreshToken(replacement),
                expiry, userAgent, ipAddress);
        return response(user, replacement);
    }

    public void logout(String rawRefreshToken, UUID userId) {
        if (rawRefreshToken == null || rawRefreshToken.isBlank()) {
            throw new DomainException(401, "Refresh token không hợp lệ");
        }
        authService.logout(hashRefreshToken(rawRefreshToken), userId);
    }

    private TokenPair issuePair(User user, String userAgent, InetAddress ipAddress) {
        String refreshToken = generateRefreshToken();
        Instant expiry = clock.instant().plusSeconds(jwtService.getRefreshTokenTtlSeconds());
        User currentUser = authService.createRefreshToken(user.getId(), hashRefreshToken(refreshToken), expiry,
                userAgent, ipAddress);
        return response(currentUser, refreshToken);
    }

    private TokenPair response(User user, String rawRefreshToken) {
        if (user.getTokenVersion() == null || user.getRole() == null || user.getRole().getCode() == null) {
            throw new DomainException(401, "Tài khoản không hợp lệ");
        }
        String accessToken = jwtService.createAccessToken(user.getId(), user.getRole().getCode(), user.getTokenVersion());
        return new TokenPair(accessToken, rawRefreshToken, jwtService.getAccessTokenTtlSeconds(), user.getId(),
                user.getRole().getCode());
    }

    private String generateRefreshToken() {
        byte[] bytes = new byte[32];
        secureRandom.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static String hashRefreshToken(String token) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(token.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable", exception);
        }
    }

    public record TokenPair(String accessToken, String refreshToken, long expiresIn, UUID userId, String role) { }
}
