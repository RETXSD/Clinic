package org.example.clinic.dao;

import org.example.clinic.entity.Notification;

import java.util.List;

/**
 * NotificationDao — DAO Pattern interface.
 */
public interface NotificationDao extends GenericDao<Notification, Integer> {
    List<Notification> findByUserId(Integer userId);
    List<Notification> findUnreadByUserId(Integer userId);
    void markAsRead(Integer id);
    void markAllAsRead(Integer userId);
    int countUnread(Integer userId);
}
