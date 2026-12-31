package com.jobconnect.notification;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface NotificationRepository extends JpaRepository<Notification, UUID> {
 org.springframework.data.domain.Page<Notification> findByUser_Id(java.util.UUID id, org.springframework.data.domain.Pageable pageable);

    java.util.Optional<Notification> findByIdAndUser_Id(java.util.UUID id, java.util.UUID userId);
    java.util.List<Notification> findByUser_IdOrderByCreatedAtDesc(java.util.UUID userId);
    @org.springframework.data.jpa.repository.Modifying
    @org.springframework.data.jpa.repository.Query("update Notification n set n.readAt = :now where n.user.id = :userId and n.readAt is null")
    int markAllRead(@org.springframework.data.repository.query.Param("userId") java.util.UUID userId,
                    @org.springframework.data.repository.query.Param("now") java.time.Instant now);
}
