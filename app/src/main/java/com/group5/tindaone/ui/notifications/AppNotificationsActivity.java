package com.group5.tindaone.ui.notifications;

import android.Manifest;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.group5.tindaone.data.AuthRepository;
import com.group5.tindaone.data.AppNotificationRepository;
import com.group5.tindaone.data.LocalAppNotificationRepository;
import com.group5.tindaone.data.RepoCallback;
import com.group5.tindaone.databinding.ActivityAppNotificationsBinding;
import com.group5.tindaone.model.AppUser;
import com.group5.tindaone.model.Notification;

import java.util.List;

public class AppNotificationsActivity extends AppCompatActivity implements AppNotificationAdapter.Listener {

    private ActivityAppNotificationsBinding b;
    private AppNotificationRepository notificationRepository;
    private AppNotificationAdapter adapter;
    private AppUser currentUser;

    private final ActivityResultLauncher<String> requestPermissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), isGranted -> {
                if (!isGranted) {
                    Toast.makeText(this, "Notification permission denied. System pop-ups will not be shown.", Toast.LENGTH_LONG).show();
                }
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        b = ActivityAppNotificationsBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());

        notificationRepository = new LocalAppNotificationRepository(this);

        b.btnBack.setOnClickListener(v -> finish());
        b.btnMarkAllRead.setOnClickListener(v -> {
            if (currentUser != null) {
                String role = currentUser.isAdmin() ? "Admin" : "Tindera";
                notificationRepository.markAllAsRead(role, this::loadNotifications);
            }
        });

        adapter = new AppNotificationAdapter(this);
        b.recycler.setLayoutManager(new LinearLayoutManager(this));
        b.recycler.setAdapter(adapter);

        requestNotificationPermissionIfNeeded();

        new AuthRepository().loadCurrentUser(new AuthRepository.Callback<AppUser>() {
            @Override public void onSuccess(AppUser result) {
                currentUser = result;
                loadNotifications();
            }
            @Override public void onError(String message) {
                Toast.makeText(AppNotificationsActivity.this, message, Toast.LENGTH_SHORT).show();
                loadNotifications();
            }
        });
    }

    private void requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
                    PackageManager.PERMISSION_GRANTED) {
                requestPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS);
            }
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        loadNotifications();
    }

    private void loadNotifications() {
        String role = currentUser != null ? (currentUser.isAdmin() ? "Admin" : "Tindera") : null;
        notificationRepository.getNotifications(role, new RepoCallback<List<Notification>>() {
            @Override public void onSuccess(List<Notification> result) {
                adapter.submit(result);
                boolean isEmpty = result == null || result.isEmpty();
                b.tvEmpty.setVisibility(isEmpty ? View.VISIBLE : View.GONE);
                b.recycler.setVisibility(isEmpty ? View.GONE : View.VISIBLE);
            }
            @Override public void onError(String message) {
                Toast.makeText(AppNotificationsActivity.this, message, Toast.LENGTH_SHORT).show();
            }
        });
    }

    @Override
    public void onNotificationClick(Notification notification) {
        if (!notification.isRead()) {
            notificationRepository.markAsRead(notification.getId(), this::loadNotifications);
        }
    }
}
