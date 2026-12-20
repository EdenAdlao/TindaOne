package com.group5.tindaone.util;

import android.annotation.SuppressLint;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.util.Log;

import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.google.firebase.firestore.DocumentChange;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.Query;
import com.group5.tindaone.data.NotificationData;
import com.group5.tindaone.model.AppUser;
import com.group5.tindaone.ui.notifications.NotificationsActivity;

import java.util.Date;

/**
 * Listens to the signed-in role's notification collection, keeps the unread count,
 * and shows a phone heads-up notification for alerts created by other people.
 */
public final class NotificationCenter {

    private static final String TAG = "NotificationCenter";
    private static final String CHANNEL_ID = "tindaone_alerts";
    private static final String PREFS = "tindaone_notifications";
    private static final NotificationCenter INSTANCE = new NotificationCenter();

    public static NotificationCenter get() { return INSTANCE; }

    private final MutableLiveData<Integer> unread = new MutableLiveData<>(0);
    private ListenerRegistration registration;
    private String collection;
    private String uid;
    private boolean firstSnapshot = true;
    private int nextId = 1000;

    private NotificationCenter() { }

    public LiveData<Integer> getUnread() { return unread; }

    public String getCollection() { return collection; }

    public void start(Context context, AppUser user) {
        if (registration != null && user.getUid().equals(uid)) return;   // already running
        stop();

        Context app = context.getApplicationContext();
        uid = user.getUid();
        collection = user.isAdmin() ? NotificationData.ADMIN : NotificationData.TINDERA;
        firstSnapshot = true;
        createChannel(app);

        // First time on this phone: only alerts from now on count as unread.
        SharedPreferences prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        if (prefs.getLong("lastSeen_" + uid, -1) == -1) {
            prefs.edit().putLong("lastSeen_" + uid, System.currentTimeMillis()).apply();
        }

        registration = FirebaseFirestore.getInstance().collection(collection)
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(50)
                .addSnapshotListener((snap, e) -> {
                    if (e != null) {
                        Log.e(TAG, "Notification listener error", e);
                        return;
                    }
                    if (snap == null) return;
                    long seen = getLastSeen(app);

                    int count = 0;
                    for (DocumentSnapshot d : snap.getDocuments()) {
                        if (isUnread(d, seen)) count++;
                    }
                    unread.postValue(count);

                    if (!firstSnapshot) {
                        for (DocumentChange change : snap.getDocumentChanges()) {
                            if (change.getType() == DocumentChange.Type.ADDED
                                    && isUnread(change.getDocument(), seen)) {
                                Log.d(TAG, "New notification added: " + change.getDocument().getString("title"));
                                show(app, change.getDocument());
                            }
                        }
                    }
                    firstSnapshot = false;
                });
    }

    public void stop() {
        if (registration != null) registration.remove();
        registration = null;
        collection = null;
        uid = null;
        unread.postValue(0);
    }

    public long getLastSeen(Context context) {
        if (uid == null) return 0;
        return context.getApplicationContext()
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getLong("lastSeen_" + uid, 0);
    }

    /** Call when the person has looked at the notification list. */
    public void markSeen(Context context) {
        if (uid == null) return;
        context.getApplicationContext()
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putLong("lastSeen_" + uid, System.currentTimeMillis()).apply();
        unread.postValue(0);
    }

    /** True for alerts made by someone else after the last time the list was opened. */
    public boolean isUnread(DocumentSnapshot d, long seen) {
        if (uid != null && uid.equals(d.getString("createdBy"))) return false;
        Date created = d.getDate("createdAt");
        long time = created != null ? created.getTime() : System.currentTimeMillis();
        return time > seen;
    }

    private void createChannel(Context app) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
        NotificationChannel channel = new NotificationChannel(
                CHANNEL_ID, "TindaOne alerts", NotificationManager.IMPORTANCE_HIGH);
        channel.setDescription("Requests, price changes, restocks and low stock");
        NotificationManager manager = app.getSystemService(NotificationManager.class);
        if (manager != null) manager.createNotificationChannel(channel);
    }

    @SuppressLint("MissingPermission")
    private void show(Context app, DocumentSnapshot d) {
        NotificationManagerCompat manager = NotificationManagerCompat.from(app);
        if (!manager.areNotificationsEnabled()) {
            Log.w(TAG, "System notifications are disabled for this app.");
            return;
        }

        Intent open = new Intent(app, NotificationsActivity.class);
        open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pending = PendingIntent.getActivity(app, 0, open,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);

        String message = d.getString("message");
        NotificationCompat.Builder builder = new NotificationCompat.Builder(app, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle(d.getString("title"))
                .setContentText(message)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(message))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setDefaults(NotificationCompat.DEFAULT_ALL)
                .setAutoCancel(true)
                .setContentIntent(pending);
        try {
            manager.notify(nextId++, builder.build());
            Log.d(TAG, "Heads-up notification posted successfully.");
        } catch (Exception e) {
            Log.e(TAG, "Failed to post notification", e);
        }
    }
}
