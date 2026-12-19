package com.group5.tindaone.data;

import android.content.Context;
import android.content.SharedPreferences;

import com.group5.tindaone.model.Notification;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

public class LocalAppNotificationRepository implements AppNotificationRepository {
    private static final String PREF_NAME = "tindaone_notifications";
    private static final String KEY_NOTIFICATIONS = "notifications_list";
    private final SharedPreferences prefs;

    public LocalAppNotificationRepository(Context context) {
        prefs = context.getApplicationContext().getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
    }

    private List<Notification> loadAll() {
        String jsonStr = prefs.getString(KEY_NOTIFICATIONS, "[]");
        List<Notification> list = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(jsonStr);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject obj = arr.getJSONObject(i);
                Notification item = new Notification(
                        obj.optString("id"),
                        obj.optString("type"),
                        obj.optString("title"),
                        obj.optString("message"),
                        obj.optLong("timestamp"),
                        obj.optBoolean("isRead"),
                        obj.optString("targetRole")
                );
                list.add(item);
            }
        } catch (JSONException e) {
            e.printStackTrace();
        }
        return list;
    }

    private void saveAll(List<Notification> list) {
        JSONArray arr = new JSONArray();
        try {
            for (Notification item : list) {
                JSONObject obj = new JSONObject();
                obj.put("id", item.getId());
                obj.put("type", item.getType());
                obj.put("title", item.getTitle());
                obj.put("message", item.getMessage());
                obj.put("timestamp", item.getTimestamp());
                obj.put("isRead", item.isRead());
                obj.put("targetRole", item.getTargetRole());
                arr.put(obj);
            }
        } catch (JSONException e) {
            e.printStackTrace();
        }
        prefs.edit().putString(KEY_NOTIFICATIONS, arr.toString()).apply();
    }

    @Override
    public void getNotifications(String role, RepoCallback<List<Notification>> callback) {
        List<Notification> all = loadAll();
        List<Notification> filtered = new ArrayList<>();
        for (Notification item : all) {
            if (role == null || role.equalsIgnoreCase(item.getTargetRole())) {
                filtered.add(item);
            }
        }
        filtered.sort((a, b) -> Long.compare(b.getTimestamp(), a.getTimestamp()));
        callback.onSuccess(filtered);
    }

    @Override
    public void markAsRead(String notificationId, Runnable onComplete) {
        List<Notification> all = loadAll();
        for (Notification item : all) {
            if (item.getId().equals(notificationId)) {
                item.setRead(true);
                break;
            }
        }
        saveAll(all);
        if (onComplete != null) onComplete.run();
    }

    @Override
    public void markAllAsRead(String role, Runnable onComplete) {
        List<Notification> all = loadAll();
        for (Notification item : all) {
            if (role == null || role.equalsIgnoreCase(item.getTargetRole())) {
                item.setRead(true);
            }
        }
        saveAll(all);
        if (onComplete != null) onComplete.run();
    }

    @Override
    public void addNotification(Notification notification, Runnable onComplete) {
        List<Notification> all = loadAll();
        all.add(0, notification);
        saveAll(all);
        if (onComplete != null) onComplete.run();
    }

    @Override
    public void getUnreadCount(String role, RepoCallback<Integer> callback) {
        List<Notification> all = loadAll();
        int count = 0;
        for (Notification item : all) {
            if (!item.isRead() && (role == null || role.equalsIgnoreCase(item.getTargetRole()))) {
                count++;
            }
        }
        callback.onSuccess(count);
    }
}
