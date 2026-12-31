package com.jobconnect.user.service;

import com.jobconnect.common.service.DomainException;
import com.jobconnect.security.RefreshTokenRepository;
import com.jobconnect.user.User;
import com.jobconnect.user.UserRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Locale;
import java.util.UUID;

@Service
public class UserService {
    private final UserRepository users; private final RefreshTokenRepository tokens; private final PasswordEncoder encoder;
    public UserService(UserRepository users, RefreshTokenRepository tokens, PasswordEncoder encoder) { this.users = users; this.tokens = tokens; this.encoder = encoder; }

    @Transactional(readOnly = true)
    public User getMe(UUID userId) { return users.findById(userId).orElseThrow(() -> new DomainException(404, "Tài khoản không tồn tại")); }

    @Transactional
    public User changeEmail(UUID userId, String email) {
        User user = locked(userId); String normalized = email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
        if (normalized.isBlank()) throw new DomainException(400, "Email không hợp lệ");
        users.findByEmailIgnoreCase(normalized).filter(other -> !other.getId().equals(userId)).ifPresent(other -> { throw new DomainException(409, "Email đã được sử dụng"); });
        user.setEmail(normalized); user.setEmailVerifiedAt(null); user.setUpdatedAt(Instant.now()); return user;
    }

    @Transactional
    public void changePassword(UUID userId, String currentPassword, String newPassword) {
        if(newPassword!=null&&newPassword.getBytes(java.nio.charset.StandardCharsets.UTF_8).length>72)throw new DomainException(400,"BCrypt password must not exceed 72 UTF-8 bytes");
        User user = locked(userId);
        if (!encoder.matches(currentPassword, user.getPasswordHash())) throw new DomainException(401, "Mật khẩu hiện tại không đúng");
        if (newPassword == null || newPassword.isBlank()) throw new DomainException(400, "Mật khẩu mới không hợp lệ");
        user.setPasswordHash(encoder.encode(newPassword)); user.setUpdatedAt(Instant.now());
    }

    @Transactional(readOnly = true)
    public Page<User> listAccounts(UUID adminUserId, Pageable pageable) { requireAdmin(adminUserId); return users.findAll(pageable); }
    @Transactional(readOnly = true)
    public User getAccount(UUID adminUserId, UUID userId) { requireAdmin(adminUserId); return users.findByIdWithRole(userId).orElseThrow(() -> new DomainException(404, "Tài khoản không tồn tại")); }

    @Transactional
    public User setAccountActive(UUID adminUserId, UUID targetId, boolean active) {
        requireAdmin(adminUserId);
        User user = locked(targetId); boolean wasActive = Boolean.TRUE.equals(user.getActive());
        if (wasActive == active) return user;
        user.setActive(active); user.setUpdatedAt(Instant.now());
        if (!active) { user.setTokenVersion(user.getTokenVersion() + 1); tokens.revokeAllActiveByUserId(targetId, Instant.now()); }
        return user;
    }

    private User locked(UUID id) { return users.findByIdForUpdate(id).orElseThrow(() -> new DomainException(404, "Tài khoản không tồn tại")); }
    private void requireAdmin(UUID id) { User actor = users.findById(id).orElseThrow(() -> new DomainException(404, "Tài khoản không tồn tại")); if (!"ADMIN".equals(actor.getRole().getCode())) throw new DomainException(403, "Chỉ Admin được phép"); }
}
