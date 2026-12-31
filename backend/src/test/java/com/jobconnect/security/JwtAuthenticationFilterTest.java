package com.jobconnect.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jobconnect.user.Role;
import com.jobconnect.user.User;
import com.jobconnect.user.UserRepository;
import jakarta.servlet.ServletException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;

import java.io.IOException;
import java.time.Clock;
import java.util.Base64;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class JwtAuthenticationFilterTest {
    private UserRepository users;
    private JwtService jwtService;
    private JwtAuthenticationFilter filter;
    private UUID userId;

    @BeforeEach
    void setUp() {
        users = mock(UserRepository.class);
        JwtSettings settings = new JwtSettings();
        settings.setSecretBase64(Base64.getEncoder().encodeToString(
                "filter-test-key-material-long-enough-for-hs256".getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        settings.setAccessTokenTtlSeconds(300);
        settings.setRefreshTokenTtlSeconds(600);
        jwtService = new JwtService(settings, Clock.systemUTC());
        filter = new JwtAuthenticationFilter(jwtService, users, new ApiSecurityErrorHandler(new ObjectMapper()));
        userId = UUID.randomUUID();
        SecurityContextHolder.clearContext();
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void validatesDatabaseStateAndSetsSecurityContext() throws ServletException, IOException {
        User user = user(true, 3, "EMPLOYER", (short) 2);
        when(users.findByIdWithRole(userId)).thenReturn(Optional.of(user));
        MockHttpServletRequest request = request(jwtService.createAccessToken(userId, "EMPLOYER", 3));
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, new MockFilterChain());

        AuthenticatedUser principal = assertInstanceOf(AuthenticatedUser.class,
                SecurityContextHolder.getContext().getAuthentication().getPrincipal());
        assertEquals(userId, principal.getId());
        assertEquals("ROLE_EMPLOYER", SecurityContextHolder.getContext().getAuthentication().getAuthorities().iterator().next().getAuthority());
        assertEquals(200, response.getStatus());
    }

    @Test
    void rejectsLockedAccountAndClearsSecurityContext() throws ServletException, IOException {
        when(users.findByIdWithRole(userId)).thenReturn(Optional.of(user(false, 0, "CANDIDATE", (short) 1)));
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request(jwtService.createAccessToken(userId, "CANDIDATE", 0)), response, new MockFilterChain());

        assertEquals(401, response.getStatus());
        assertNull(SecurityContextHolder.getContext().getAuthentication());
    }

    @Test
    void rejectsTokenVersionMismatch() throws ServletException, IOException {
        when(users.findByIdWithRole(userId)).thenReturn(Optional.of(user(true, 2, "ADMIN", (short) 3)));
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request(jwtService.createAccessToken(userId, "ADMIN", 1)), response, new MockFilterChain());

        assertEquals(401, response.getStatus());
    }

    @Test
    void rejectsRoleClaimThatDoesNotMatchDatabase() throws ServletException, IOException {
        when(users.findByIdWithRole(userId)).thenReturn(Optional.of(user(true, 0, "ADMIN", (short) 3)));
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request(jwtService.createAccessToken(userId, "CANDIDATE", 0)), response, new MockFilterChain());

        assertEquals(401, response.getStatus());
    }

    @Test
    void continuesWithoutBearerTokenForSecurityChainToDecide() throws ServletException, IOException {
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, new MockFilterChain());

        assertNull(SecurityContextHolder.getContext().getAuthentication());
        assertEquals(200, response.getStatus());
    }

    private MockHttpServletRequest request(String token) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Authorization", "Bearer " + token);
        request.setRequestURI("/api/v1/users/me");
        return request;
    }

    private User user(boolean active, int version, String code, short roleId) {
        Role role = new Role();
        role.setId(roleId);
        role.setCode(code);
        User user = new User();
        user.setId(userId);
        user.setEmail("user@example.test");
        user.setRole(role);
        user.setActive(active);
        user.setTokenVersion(version);
        return user;
    }
}
