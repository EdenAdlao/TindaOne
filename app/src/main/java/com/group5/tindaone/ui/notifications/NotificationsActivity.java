package com.group5.tindaone.ui.notifications;

import android.os.Bundle;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.Query;
import com.group5.tindaone.data.ProductRepository;
import com.group5.tindaone.databinding.ActivityNotificationsBinding;
import com.group5.tindaone.model.AppUser;
import com.group5.tindaone.util.NotificationCenter;

import java.util.List;

/** Shows the latest 50 alerts for the signed-in role. */
public class NotificationsActivity extends AppCompatActivity {

    private ActivityNotificationsBinding b;
    private final NotificationAdapter adapter = new NotificationAdapter();
    private ListenerRegistration registration;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        b = ActivityNotificationsBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());

        b.btnBack.setOnClickListener(v -> finish());
        b.recycler.setLayoutManager(new LinearLayoutManager(this));
        b.recycler.setAdapter(adapter);
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (NotificationCenter.get().getCollection() != null) {
            listen();
            return;
        }
        // Opened from a phone notification after the app was closed: load the user first.
        new ProductRepository().getCurrentUser(new ProductRepository.Callback<AppUser>() {
            @Override public void onSuccess(@Nullable AppUser user) {
                if (user == null) { finish(); return; }
                NotificationCenter.get().start(getApplicationContext(), user);
                listen();
            }
            @Override public void onError(@NonNull Exception e) {
                b.tvEmpty.setText("Could not load notifications. Check your connection.");
                b.tvEmpty.setVisibility(View.VISIBLE);
            }
        });
    }

    private void listen() {
        long seenAtOpen = NotificationCenter.get().getLastSeen(this);
        registration = FirebaseFirestore.getInstance()
                .collection(NotificationCenter.get().getCollection())
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(50)
                .addSnapshotListener((snap, e) -> {
                    if (snap == null) return;
                    List<DocumentSnapshot> docs = snap.getDocuments();
                    adapter.submit(docs, seenAtOpen);
                    b.tvEmpty.setVisibility(docs.isEmpty() ? View.VISIBLE : View.GONE);
                });
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (registration != null) registration.remove();
        registration = null;
        NotificationCenter.get().markSeen(this);   // everything shown counts as read
    }
}