package org.example.clinic.service;

import org.example.clinic.dao.NotificationDao;
import org.example.clinic.entity.Notification;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class NotificationServiceImpl implements NotificationService {

    private final NotificationDao notificationDao;

    public NotificationServiceImpl(NotificationDao notificationDao) {
        this.notificationDao = notificationDao;
    }

    @Override
    public List<Notification> findByUserId(Integer userId) {
        return notificationDao.findByUserId(userId);
    }

    @Override
    public List<Notification> findUnreadByUserId(Integer userId) {
        return notificationDao.findUnreadByUserId(userId);
    }

    @Override
    public int countUnread(Integer userId) {
        return notificationDao.countUnread(userId);
    }

    @Override
    public void markAsRead(Integer notificationId) {
        notificationDao.markAsRead(notificationId);
    }

    @Override
    public void markAllAsRead(Integer userId) {
        notificationDao.markAllAsRead(userId);
    }
}
