package com.healthcare.controller;

import com.healthcare.entity.Notification;
import com.healthcare.repository.NotificationRepository;
import java.time.Instant;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/notifications")
public class NotificationController {
    private final NotificationRepository notifications;

    public NotificationController(NotificationRepository notifications) {
        this.notifications = notifications;
    }

    public record NotificationResponse(Long id, Notification.Type type, Long resourceId, Instant createdAt, Instant readAt) {
        static NotificationResponse from(Notification n) {
            return new NotificationResponse(n.getId(), n.getType(), n.getResourceId(), n.getCreatedAt(), n.getReadAt());
        }
    }

    @GetMapping
    public List<NotificationResponse> list(Authentication auth) {
        return notifications.findTop100ByUserIdOrderByIdDesc((Long) auth.getPrincipal()).stream()
                .map(NotificationResponse::from).toList();
    }

    @PatchMapping("/{id}/read")
    @Transactional
    public NotificationResponse markRead(@PathVariable Long id, Authentication auth) {
        Notification notification = notifications.findByIdAndUserId(id, (Long) auth.getPrincipal())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        notification.markRead();
        return NotificationResponse.from(notification);
    }
}
