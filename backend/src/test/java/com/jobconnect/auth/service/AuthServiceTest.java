package com.jobconnect.auth.service;

import com.jobconnect.candidate.CandidateProfileRepository;
import com.jobconnect.common.service.DomainException;
import com.jobconnect.employer.EmployerProfileRepository;
import com.jobconnect.security.RefreshTokenRepository;
import com.jobconnect.user.Role;
import com.jobconnect.user.RoleRepository;
import com.jobconnect.user.User;
import com.jobconnect.user.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AuthServiceTest {
    private UserRepository users;
    private RoleRepository roles;
    private CandidateProfileRepository candidates;
    private EmployerProfileRepository employers;
    private AuthService service;
    private BCryptPasswordEncoder encoder;

    @BeforeEach
    void setUp() {
        users = mock(UserRepository.class);
        roles = mock(RoleRepository.class);
        candidates = mock(CandidateProfileRepository.class);
        employers = mock(EmployerProfileRepository.class);
        encoder = new BCryptPasswordEncoder();
        service = new AuthService(users, roles, candidates, employers,
                mock(RefreshTokenRepository.class), encoder);
    }

    @Test
    void registerCandidateStoresBcryptHashAndCandidateRole() {
        Role role = role("CANDIDATE");
        when(users.findByEmailIgnoreCase("candidate@example.test")).thenReturn(Optional.empty());
        when(roles.findByCode("CANDIDATE")).thenReturn(Optional.of(role));
        when(users.saveAndFlush(any(User.class))).thenAnswer(call -> call.getArgument(0));

        User saved = service.registerCandidate(" Candidate@Example.Test ", "Secret123!", "Candidate");

        assertEquals("candidate@example.test", saved.getEmail());
        assertEquals("CANDIDATE", saved.getRole().getCode());
        assertNotEquals("Secret123!", saved.getPasswordHash());
        assertTrue(encoder.matches("Secret123!", saved.getPasswordHash()));
    }

    @Test
    void registerEmployerAssignsEmployerRole() {
        Role role = role("EMPLOYER");
        when(users.findByEmailIgnoreCase("employer@example.test")).thenReturn(Optional.empty());
        when(roles.findByCode("EMPLOYER")).thenReturn(Optional.of(role));
        when(users.saveAndFlush(any(User.class))).thenAnswer(call -> call.getArgument(0));

        User saved = service.registerEmployer("employer@example.test", "Secret123!", "Employer");

        assertEquals("EMPLOYER", saved.getRole().getCode());
        assertTrue(encoder.matches("Secret123!", saved.getPasswordHash()));
    }

    @Test
    void loginRejectsInactiveAccount() {
        User user = new User();
        user.setEmail("candidate@example.test");
        user.setActive(false);
        user.setPasswordHash(encoder.encode("Secret123!"));
        when(users.findByEmailIgnoreCase("candidate@example.test")).thenReturn(Optional.of(user));

        DomainException exception = assertThrows(DomainException.class,
                () -> service.authenticate("candidate@example.test", "Secret123!"));

        assertEquals(401, exception.getStatus());
    }

    @Test
    void loginRejectsWrongPassword() {
        User user = new User();
        user.setEmail("candidate@example.test");
        user.setActive(true);
        user.setPasswordHash(encoder.encode("Secret123!"));
        when(users.findByEmailIgnoreCase("candidate@example.test")).thenReturn(Optional.of(user));

        DomainException exception = assertThrows(DomainException.class,
                () -> service.authenticate("candidate@example.test", "wrong-password"));

        assertEquals(401, exception.getStatus());
    }

    private static Role role(String code) {
        Role role = new Role();
        role.setCode(code);
        return role;
    }
}
