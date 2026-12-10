package org.example.clinic.service;

import org.example.clinic.entity.Notification;

import java.util.List;

public interface NotificationService {
    List<Notification> findByUserId(Integer userId);
    List<Notification> findUnreadByUserId(Integer userId);
    int countUnread(Integer userId);
    void markAsRead(Integer notificationId);
    void markAllAsRead(Integer userId);
}
