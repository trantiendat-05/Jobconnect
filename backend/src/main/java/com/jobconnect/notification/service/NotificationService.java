package com.jobconnect.notification.service;

import com.jobconnect.common.service.DomainException;
import com.jobconnect.notification.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import com.jobconnect.user.UserRepository;
import com.jobconnect.user.User;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

@Service
public class NotificationService {
    private final NotificationRepository notifications; private final UserRepository users;
    public NotificationService(NotificationRepository notifications, UserRepository users) { this.notifications = notifications; this.users = users; }
    @Transactional(readOnly=true) public org.springframework.data.domain.Page<Notification> page(java.util.UUID userId,org.springframework.data.domain.Pageable p) { return notifications.findByUser_Id(userId,p); }
    @Transactional(readOnly = true) public List<Notification> list(UUID userId) { return notifications.findByUser_IdOrderByCreatedAtDesc(userId); }
    @Transactional(readOnly = true) public Notification get(UUID userId, UUID notificationId) { return notifications.findByIdAndUser_Id(notificationId, userId).orElseThrow(() -> new DomainException(404, "Notification không tồn tại")); }
    @Transactional public Notification markRead(UUID userId, UUID notificationId) { Notification n = get(userId, notificationId); if (n.getReadAt() == null) n.setReadAt(Instant.now()); return n; }
    @Transactional public int markAllRead(UUID userId) { return notifications.markAllRead(userId, Instant.now()); }
    @Transactional(readOnly = true) public Page<Notification> listAll(UUID adminUserId, Pageable pageable) { User actor = users.findById(adminUserId).orElseThrow(() -> new DomainException(404, "Tài khoản không tồn tại")); if (!"ADMIN".equals(actor.getRole().getCode())) throw new DomainException(403, "Chỉ Admin được phép"); return notifications.findAll(pageable); }

    /** Notification type and event payload are intentionally supplied by the caller until their allowed values are approved. */
    @Transactional public Notification create(UUID recipientUserId, String type, String title, String body, String resourceType, UUID resourceId) {
        if (type == null || type.isBlank() || title == null || title.isBlank() || body == null) throw new DomainException(400, "Thông tin Notification không hợp lệ");
        Notification n = new Notification(); com.jobconnect.user.User u = users.getReferenceById(recipientUserId); n.setUser(u); n.setType(type); n.setTitle(title); n.setBody(body); n.setResourceType(resourceType); n.setResourceId(resourceId); n.setCreatedAt(Instant.now());
        return notifications.save(n);
    }
}
