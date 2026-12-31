package com.jobconnect.auth.service;

import com.jobconnect.security.JwtClaims;
import com.jobconnect.security.JwtService;
import com.jobconnect.security.JwtSettings;
import com.jobconnect.user.Role;
import com.jobconnect.user.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.util.Base64;
import java.util.HexFormat;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.matches;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AuthTokenServiceTest {
    private AuthService authService;
    private JwtService jwtService;
    private AuthTokenService tokenService;

    @BeforeEach
    void setUp() {
        authService = mock(AuthService.class);
        JwtSettings settings = new JwtSettings();
        settings.setSecretBase64(Base64.getEncoder().encodeToString(
                "token-service-test-key-material-at-least-32-bytes".getBytes(StandardCharsets.UTF_8)));
        settings.setAccessTokenTtlSeconds(900);
        settings.setRefreshTokenTtlSeconds(3600);
        jwtService = new JwtService(settings, Clock.systemUTC());
        tokenService = new AuthTokenService(authService, jwtService, Clock.systemUTC());
    }

    @Test
    void loginIssuesAccessTokenAndPersistsOnlyRefreshTokenHash() throws Exception {
        User user = user("CANDIDATE", 7);
        when(authService.authenticate("candidate@example.test", "password")).thenReturn(user);
        when(authService.createRefreshToken(eq(user.getId()), matches("[0-9a-f]{64}"), any(), eq("test-agent"), any()))
                .thenReturn(user);

        AuthTokenService.TokenPair pair = tokenService.login("candidate@example.test", "password", "test-agent",
                InetAddress.getLoopbackAddress());

        JwtClaims claims = jwtService.parseAccessToken(pair.accessToken());
        assertEquals(user.getId(), claims.userId());
        assertEquals("CANDIDATE", claims.role());
        assertEquals(7, claims.tokenVersion());
        assertEquals("CANDIDATE", pair.role());
        assertTrue(pair.refreshToken().length() >= 40);
        verify(authService).createRefreshToken(eq(user.getId()), matches("[0-9a-f]{64}"), any(),
                eq("test-agent"), any());
    }

    @Test
    void refreshRotatesOpaqueTokenUsingSha256Hash() throws Exception {
        String suppliedRawToken = "old-opaque-refresh-token";
        User user = user("EMPLOYER", 2);
        when(authService.rotateRefreshToken(eq(sha256(suppliedRawToken)), matches("[0-9a-f]{64}"), any(),
                eq("test-agent"), any())).thenReturn(user);

        AuthTokenService.TokenPair pair = tokenService.refresh(suppliedRawToken, "test-agent",
                InetAddress.getLoopbackAddress());

        assertNotEquals(suppliedRawToken, pair.refreshToken());
        assertEquals("EMPLOYER", jwtService.parseAccessToken(pair.accessToken()).role());
        assertEquals(user.getId(), jwtService.parseAccessToken(pair.accessToken()).userId());
        verify(authService).rotateRefreshToken(eq(sha256(suppliedRawToken)), matches("[0-9a-f]{64}"), any(),
                eq("test-agent"), any());
    }

    private static User user(String roleCode, int version) {
        Role role = new Role();
        role.setId("CANDIDATE".equals(roleCode) ? (short) 1 : (short) 2);
        role.setCode(roleCode);
        User user = new User();
        user.setId(UUID.randomUUID());
        user.setEmail("user@example.test");
        user.setRole(role);
        user.setActive(true);
        user.setTokenVersion(version);
        return user;
    }

    private static String sha256(String raw) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(raw.getBytes(StandardCharsets.UTF_8)));
    }
}
