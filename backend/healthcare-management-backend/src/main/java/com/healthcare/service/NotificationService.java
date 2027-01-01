package com.healthcare.service;

import com.healthcare.entity.Notification;
import com.healthcare.repository.NotificationRepository;
import org.springframework.stereotype.Service;

@Service
public class NotificationService {
    private final NotificationRepository notifications;

    public NotificationService(NotificationRepository notifications) {
        this.notifications = notifications;
    }

    public void send(Long userId, Notification.Type type, Long resourceId) {
        notifications.save(new Notification(userId, type, resourceId));
    }
}
