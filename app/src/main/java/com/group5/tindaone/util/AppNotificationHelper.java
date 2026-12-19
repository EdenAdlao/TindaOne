package com.group5.tindaone.util;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;

import androidx.core.app.ActivityCompat;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;

import com.google.firebase.FirebaseApp;
import com.group5.tindaone.R;
import com.group5.tindaone.data.AppNotificationRepository;
import com.group5.tindaone.data.LocalAppNotificationRepository;
import com.group5.tindaone.model.Notification;
import com.group5.tindaone.ui.notifications.AppNotificationsActivity;

import java.util.UUID;

public class AppNotificationHelper {
    public static final String CHANNEL_ID = "tindaone_notifications_channel";

    public static void createChannelIfNeeded(Context context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            CharSequence name = "TindaOne Notifications";
            String description = "Notifications for Tinderas and Admins";
            int importance = NotificationManager.IMPORTANCE_DEFAULT;
            NotificationChannel channel = new NotificationChannel(CHANNEL_ID, name, importance);
            channel.setDescription(description);
            NotificationManager notificationManager = context.getSystemService(NotificationManager.class);
            if (notificationManager != null) {
                notificationManager.createNotificationChannel(channel);
            }
        }
    }

    public static void notifyProductApproved(Context context, String productName) {
        createAndSave(context, "product_approved", "Product Approved",
                "Your product '" + productName + "' has been approved and added to the store.", "Tindera");
    }

    public static void notifyPriceChanged(Context context, String productName) {
        createAndSave(context, "price_changed", "Price Updated",
                "The price for '" + productName + "' has been updated.", "Tindera");
    }

    public static void notifyRestocked(Context context, String productName, int stock) {
        createAndSave(context, "restocked", "Item Restocked",
                "'" + productName + "' has been restocked. Current stock: " + stock + ".", "Tindera");
    }

    public static void notifyLowStock(Context context, String productName, int stock) {
        createAndSave(context, "low_stock", "Low Stock Warning",
                "'" + productName + "' is running low on stock (Only " + stock + " left).", "Tindera");
        createAndSave(context, "low_stock", "Low Stock Warning",
                "'" + productName + "' is running low on stock (Only " + stock + " left).", "Admin");
    }

    public static void notifyNewProductRequest(Context context, String productName, String tinderaName) {
        createAndSave(context, "new_request", "New Product Request",
                tinderaName + " submitted a request for new product '" + productName + "'.", "Admin");
    }

    public static void notifyTinderaRequest(Context context, String requestType, String tinderaName, String details) {
        createAndSave(context, "general_request", "Product Request Updated",
                tinderaName + " updated request (" + requestType + "): " + details, "Admin");
    }

    public static void notifyProductApproved(String productName) {
        try { notifyProductApproved(FirebaseApp.getInstance().getApplicationContext(), productName); } catch (Exception ignored) {}
    }
    public static void notifyPriceChanged(String productName) {
        try { notifyPriceChanged(FirebaseApp.getInstance().getApplicationContext(), productName); } catch (Exception ignored) {}
    }
    public static void notifyRestocked(String productName, int stock) {
        try { notifyRestocked(FirebaseApp.getInstance().getApplicationContext(), productName, stock); } catch (Exception ignored) {}
    }
    public static void notifyLowStock(String productName, int stock) {
        try { notifyLowStock(FirebaseApp.getInstance().getApplicationContext(), productName, stock); } catch (Exception ignored) {}
    }
    public static void notifyNewProductRequest(String productName, String tinderaName) {
        try { notifyNewProductRequest(FirebaseApp.getInstance().getApplicationContext(), productName, tinderaName); } catch (Exception ignored) {}
    }

    private static void createAndSave(Context context, String type, String title, String message, String targetRole) {
        if (context == null) return;
        createChannelIfNeeded(context);

        Notification item = new Notification(
                UUID.randomUUID().toString(),
                type,
                title,
                message,
                System.currentTimeMillis(),
                false,
                targetRole
        );

        AppNotificationRepository repo = new LocalAppNotificationRepository(context);
        repo.addNotification(item, () -> showSystemNotification(context, title, message, item.getId().hashCode()));
    }

    @SuppressLint("MissingPermission")
    private static void showSystemNotification(Context context, String title, String message, int notificationId) {
        Intent intent = new Intent(context, AppNotificationsActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        PendingIntent pendingIntent = PendingIntent.getActivity(
                context, 0, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.tindaone)
                .setContentTitle(title)
                .setContentText(message)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(message))
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setContentIntent(pendingIntent)
                .setAutoCancel(true);

        NotificationManagerCompat notificationManager = NotificationManagerCompat.from(context);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ActivityCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                return;
            }
        }
        try {
            notificationManager.notify(notificationId, builder.build());
        } catch (SecurityException e) {
            e.printStackTrace();
        }
    }
}
