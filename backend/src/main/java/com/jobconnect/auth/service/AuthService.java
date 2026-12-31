package com.jobconnect.auth.service;

import com.jobconnect.candidate.CandidateProfile;
import com.jobconnect.candidate.CandidateProfileRepository;
import com.jobconnect.common.service.DomainException;
import com.jobconnect.employer.EmployerProfile;
import com.jobconnect.employer.EmployerProfileRepository;
import com.jobconnect.security.RefreshToken;
import com.jobconnect.security.RefreshTokenRepository;
import com.jobconnect.user.Role;
import com.jobconnect.user.RoleRepository;
import com.jobconnect.user.User;
import com.jobconnect.user.UserRepository;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Locale;
import java.util.UUID;

@Service
public class AuthService {
    private final UserRepository users;
    private final RoleRepository roles;
    private final CandidateProfileRepository candidates;
    private final EmployerProfileRepository employers;
    private final RefreshTokenRepository refreshTokens;
    private final PasswordEncoder passwordEncoder;

    public AuthService(UserRepository users, RoleRepository roles, CandidateProfileRepository candidates,
                       EmployerProfileRepository employers, RefreshTokenRepository refreshTokens,
                       PasswordEncoder passwordEncoder) {
        this.users = users; this.roles = roles; this.candidates = candidates; this.employers = employers;
        this.refreshTokens = refreshTokens; this.passwordEncoder = passwordEncoder;
    }

    @Transactional
    public User registerCandidate(String email, String password, String fullName) {
        User user = createAccount(email, password, "CANDIDATE");
        CandidateProfile profile = new CandidateProfile(); profile.setUser(user); profile.setFullName(fullName);
        profile.setCreatedAt(Instant.now()); profile.setUpdatedAt(profile.getCreatedAt()); candidates.save(profile);
        return user;
    }

    @Transactional
    public User registerEmployer(String email, String password, String fullName) {
        User user = createAccount(email, password, "EMPLOYER");
        EmployerProfile profile = new EmployerProfile(); profile.setUser(user); profile.setFullName(fullName);
        profile.setCreatedAt(Instant.now()); profile.setUpdatedAt(profile.getCreatedAt()); employers.save(profile);
        return user;
    }

    private User createAccount(String email, String password, String roleCode) {
        if(password==null||password.isBlank()||password.getBytes(java.nio.charset.StandardCharsets.UTF_8).length>72)throw new DomainException(400,"Password must contain 1 to 72 UTF-8 bytes");
        String normalizedEmail = normalizeEmail(email);
        if (users.findByEmailIgnoreCase(normalizedEmail).isPresent()) throw new DomainException(409, "Email đã được sử dụng");
        Role role = roles.findByCode(roleCode).orElseThrow(() -> new DomainException(500, "Thiếu role seed: " + roleCode));
        User user = new User(); user.setEmail(normalizedEmail); user.setPasswordHash(passwordEncoder.encode(password));
        user.setRole(role); user.setActive(true); user.setTokenVersion(0); user.setCreatedAt(Instant.now()); user.setUpdatedAt(user.getCreatedAt());
        try { return users.saveAndFlush(user); } catch (org.springframework.dao.DataIntegrityViolationException e) { throw new DomainException(409, "Email đã được sử dụng"); }
    }

    @Transactional
    public User authenticate(String email, String rawPassword) {
        User user = users.findByEmailIgnoreCase(normalizeEmail(email)).orElseThrow(() -> new DomainException(401, "Thông tin đăng nhập không hợp lệ"));
        if (!Boolean.TRUE.equals(user.getActive()) || !passwordEncoder.matches(rawPassword, user.getPasswordHash()))
            throw new DomainException(401, "Thông tin đăng nhập không hợp lệ");
        user.getRole().getCode();
        user.setLastLoginAt(Instant.now()); user.setUpdatedAt(user.getLastLoginAt());
        return user;
    }

    @Transactional
    public User createRefreshToken(UUID userId, String tokenHash, Instant expiresAt,
                                   String userAgent, java.net.InetAddress ipAddress) {
        User user = users.findByIdForUpdate(userId)
                .orElseThrow(() -> new DomainException(401, "Tài khoản không hợp lệ"));
        if (!Boolean.TRUE.equals(user.getActive())) {
            throw new DomainException(401, "Tài khoản không hoạt động");
        }
        user.getRole().getCode();
        Instant now = Instant.now();
        if (tokenHash == null || tokenHash.isBlank() || expiresAt == null || !expiresAt.isAfter(now)) {
            throw new DomainException(400, "Refresh token không hợp lệ");
        }
        RefreshToken token = new RefreshToken();
        token.setUser(user);
        token.setTokenHash(tokenHash);
        token.setExpiresAt(expiresAt);
        token.setCreatedAt(now);
        token.setUserAgent(userAgent);
        token.setIpAddress(ipAddress);
        refreshTokens.saveAndFlush(token);
        return user;
    }

    /** Persists a refresh-token rotation. Token creation/JWT signing must be supplied by the Security layer. */
    @Transactional
    public User rotateRefreshToken(String currentTokenHash, String replacementTokenHash, Instant replacementExpiry,
                                   String userAgent, java.net.InetAddress ipAddress) {
        RefreshToken lookup = refreshTokens.findByTokenHash(currentTokenHash)
                .orElseThrow(() -> new DomainException(401, "Refresh token không hợp lệ"));
        Instant now = Instant.now();
        User user = users.findByIdForUpdate(lookup.getUser().getId()).orElseThrow(() -> new DomainException(401, "Refresh token không hợp lệ"));
        RefreshToken current = refreshTokens.findByTokenHashForUpdate(currentTokenHash).orElseThrow(() -> new DomainException(401, "Refresh token không hợp lệ"));
        if (!Boolean.TRUE.equals(user.getActive()) || current.getRevokedAt() != null || !current.getExpiresAt().isAfter(now))
            throw new DomainException(401, "Refresh token không hợp lệ");
        user.getRole().getCode();
        current.setRevokedAt(now);
        RefreshToken replacement = new RefreshToken(); replacement.setUser(user); replacement.setTokenHash(replacementTokenHash);
        replacement.setExpiresAt(replacementExpiry); replacement.setCreatedAt(now); replacement.setUserAgent(userAgent); replacement.setIpAddress(ipAddress);
        try { refreshTokens.saveAndFlush(replacement); } catch (org.springframework.dao.DataIntegrityViolationException e) { throw new DomainException(409, "Refresh token bị trùng"); }
        return user;
    }

    @Transactional
    public void logout(String tokenHash, UUID authenticatedUserId) {
        RefreshToken token = refreshTokens.findByTokenHash(tokenHash).orElseThrow(() -> new DomainException(401, "Refresh token không hợp lệ"));
        if (!token.getUser().getId().equals(authenticatedUserId)) throw new DomainException(401, "Refresh token không hợp lệ");
        if (token.getRevokedAt() == null) token.setRevokedAt(Instant.now());
    }

    private static String normalizeEmail(String email) {
        if (email == null || email.isBlank()) throw new DomainException(400, "Email không hợp lệ");
        return email.trim().toLowerCase(Locale.ROOT);
    }
}
