package com.jobconnect.security;

import com.jobconnect.user.Role;
import com.jobconnect.user.User;
import com.jobconnect.user.UserRepository;
import com.jobconnect.user.UserController;
import com.jobconnect.user.service.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(UserController.class)
@Import({SecurityConfiguration.class, JwtSecurityConfiguration.class, JwtService.class,
        JwtAuthenticationFilter.class, ApiSecurityErrorHandler.class})
@TestPropertySource(properties = {
        "jobconnect.jwt.secret-base64=am9iY29ubmVjdC1hdXRoLXRlc3Qta2V5LW1hdGVyaWFsLTMyaXRl",
        "jobconnect.jwt.access-token-ttl-seconds=600",
        "jobconnect.jwt.refresh-token-ttl-seconds=3600"
})
class SecurityAuthorizationTest {
    @Autowired private MockMvc mvc;
    @Autowired private JwtService jwtService;
    @MockitoBean private UserRepository users;
    @MockitoBean private UserService userService;
    private UUID userId;

    @BeforeEach
    void setUp() {
        userId = UUID.randomUUID();
    }

    @Test
    void protectedMeEndpointRejectsAnonymousRequest() throws Exception {
        mvc.perform(get("/api/v1/users/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith("application/json"))
                .andExpect(content().json("{\"code\":\"UNAUTHORIZED\"}"));
    }

    @Test
    void candidateCannotAccessAdminRoute() throws Exception {
        when(users.findByIdWithRole(userId)).thenReturn(Optional.of(user("CANDIDATE", (short) 1)));

        mvc.perform(get("/api/v1/admin/users").header("Authorization", bearer("CANDIDATE")))
                .andExpect(status().isForbidden())
                .andExpect(content().json("{\"code\":\"FORBIDDEN\"}"));
    }

    @Test
    void authenticatedMeResponseDoesNotExposePasswordHash() throws Exception {
        User user = user("EMPLOYER", (short) 2);
        user.setEmail("employer@example.test");
        user.setCreatedAt(Instant.parse("2026-01-01T00:00:00Z"));
        user.setPasswordHash("this-must-not-be-in-json");
        when(users.findByIdWithRole(userId)).thenReturn(Optional.of(user));
        when(userService.getMe(userId)).thenReturn(user);

        mvc.perform(get("/api/v1/users/me").header("Authorization", bearer("EMPLOYER")))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("passwordHash"))))
                .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("this-must-not-be-in-json"))))
                .andExpect(content().json("{\"email\":\"employer@example.test\",\"role\":\"EMPLOYER\"}"));
    }

    @Test
    void employerCannotAccessCandidateRoute() throws Exception {
        when(users.findByIdWithRole(userId)).thenReturn(Optional.of(user("EMPLOYER", (short) 2)));

        mvc.perform(get("/api/v1/candidates/me/profile").header("Authorization", bearer("EMPLOYER")))
                .andExpect(status().isForbidden());
    }

    private String bearer(String role) {
        return "Bearer " + jwtService.createAccessToken(userId, role, 0);
    }

    private User user(String code, short roleId) {
        Role role = new Role();
        role.setId(roleId);
        role.setCode(code);
        User user = new User();
        user.setId(userId);
        user.setEmail("user@example.test");
        user.setRole(role);
        user.setActive(true);
        user.setTokenVersion(0);
        return user;
    }
}
