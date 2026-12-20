package com.group5.tindaone.ui.users;

import android.os.Bundle;
import android.view.View;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;
import com.group5.tindaone.data.AuthRepository;
import com.group5.tindaone.databinding.ActivityActivityLogsBinding;
import com.group5.tindaone.model.ActivityLog;
import com.group5.tindaone.model.AppUser;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class ActivityLogsActivity extends AppCompatActivity {

    private ActivityActivityLogsBinding b;
    private ActivityLogAdapter adapter;
    private ListenerRegistration registration;
    private AppUser currentUser;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        b = ActivityActivityLogsBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());

        adapter = new ActivityLogAdapter();
        b.recycler.setLayoutManager(new LinearLayoutManager(this));
        b.recycler.setAdapter(adapter);

        b.btnBack.setOnClickListener(v -> finish());

        new AuthRepository().loadCurrentUser(new AuthRepository.Callback<AppUser>() {
            @Override public void onSuccess(AppUser result) {
                currentUser = result;
                if (!result.isAdmin()) b.tvTitle.setText("My Activity");
                loadLogs();
            }
            @Override public void onError(String message) {
                Toast.makeText(ActivityLogsActivity.this, message, Toast.LENGTH_LONG).show();
                loadLogs();
            }
        });
    }

    private void loadLogs() {
        com.google.firebase.firestore.Query query = FirebaseFirestore.getInstance().collection("activityLogs");
        if (currentUser != null && !currentUser.isAdmin()) {
            query = query.whereEqualTo("userId", currentUser.getUid());
        }

        registration = query.addSnapshotListener((snapshot, e) -> {
            if (e != null || snapshot == null) {
                b.tvEmpty.setText("Could not load activity logs. Check your connection.");
                b.tvEmpty.setVisibility(View.VISIBLE);
                return;
            }
            List<ActivityLog> list = new ArrayList<>();
            for (DocumentSnapshot doc : snapshot.getDocuments()) {
                ActivityLog log = doc.toObject(ActivityLog.class);
                if (log != null) {
                    log.setId(doc.getId());
                    list.add(log);
                }
            }
            // Sort by timestamp descending
            Collections.sort(list, (a, bLog) -> {
                if (a.getTimestamp() == null && bLog.getTimestamp() == null) return 0;
                if (a.getTimestamp() == null) return 1;
                if (bLog.getTimestamp() == null) return -1;
                return bLog.getTimestamp().compareTo(a.getTimestamp());
            });

            adapter.submit(list);
            b.tvEmpty.setText("No activity logs found.");
            b.tvEmpty.setVisibility(list.isEmpty() ? View.VISIBLE : View.GONE);
        });
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (registration != null) registration.remove();
    }
}
