package com.jobconnect.notification;

import com.jobconnect.security.AuthenticatedUser;
import com.jobconnect.notification.service.NotificationService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RequestParam;

import java.time.Instant;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/notifications")
public class NotificationController {
    private final NotificationService notifications;
    public NotificationController(NotificationService notifications) { this.notifications = notifications; }
    @GetMapping public Object list(@AuthenticationPrincipal AuthenticatedUser user,@RequestParam(required=false) Integer page,@RequestParam(defaultValue="20") int size) { if(page==null)return notifications.list(user.getId()).stream().map(NotificationResponse::from).toList();return com.jobconnect.common.api.PageResponse.from(notifications.page(user.getId(),com.jobconnect.common.api.Paging.of(page,size,null,"createdAt,desc",java.util.Set.of("createdAt"))),NotificationResponse::from); }
    @GetMapping("/{notificationId}") public NotificationResponse get(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID notificationId) { return NotificationResponse.from(notifications.get(user.getId(), notificationId)); }
    @PatchMapping("/{notificationId}/read") public NotificationResponse markRead(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID notificationId) { return NotificationResponse.from(notifications.markRead(user.getId(), notificationId)); }
    @PostMapping("/read-all") public ResponseEntity<Void> markAllRead(@AuthenticationPrincipal AuthenticatedUser user) { notifications.markAllRead(user.getId()); return ResponseEntity.noContent().build(); }
    public record NotificationResponse(UUID id, String type, String title, String body, String resourceType, UUID resourceId, Instant readAt, Instant createdAt) {
        static NotificationResponse from(Notification n) { return new NotificationResponse(n.getId(), n.getType(), n.getTitle(), n.getBody(), n.getResourceType(), n.getResourceId(), n.getReadAt(), n.getCreatedAt()); }
    }
}
