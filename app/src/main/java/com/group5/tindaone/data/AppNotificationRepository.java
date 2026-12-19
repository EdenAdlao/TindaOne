package com.group5.tindaone.data;

import com.group5.tindaone.model.Notification;
import java.util.List;

public interface AppNotificationRepository {
    void getNotifications(String role, RepoCallback<List<Notification>> callback);
    void markAsRead(String notificationId, Runnable onComplete);
    void markAllAsRead(String role, Runnable onComplete);
    void addNotification(Notification notification, Runnable onComplete);
    void getUnreadCount(String role, RepoCallback<Integer> callback);
}
