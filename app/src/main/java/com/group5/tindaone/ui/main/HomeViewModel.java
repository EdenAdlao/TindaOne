package com.group5.tindaone.ui.main;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;

import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.Query;
import com.group5.tindaone.model.AppUser;

import java.util.ArrayList;
import java.util.List;

/**
 * Live dashboard numbers using Firestore real-time listeners, so the counts change
 * on every phone as soon as someone updates stock or a request.
 * A value of -1 means the query failed (shown as "-").
 */
public class HomeViewModel extends ViewModel {

    private final FirebaseFirestore db = FirebaseFirestore.getInstance();
    private final List<ListenerRegistration> listeners = new ArrayList<>();

    private final MutableLiveData<Integer> products = new MutableLiveData<>();
    private final MutableLiveData<Integer> lowStock = new MutableLiveData<>();
    private final MutableLiveData<Integer> pendingRequests = new MutableLiveData<>(); // Admin: all; Tindera: own
    private final MutableLiveData<Integer> activeTinderas = new MutableLiveData<>();  // Admin only

    private final MutableLiveData<List<DocumentSnapshot>> recentActivities = new MutableLiveData<>(new ArrayList<>());
    private final MutableLiveData<List<DocumentSnapshot>> recentRequests = new MutableLiveData<>(new ArrayList<>());
    private final MutableLiveData<List<DocumentSnapshot>> lowStockItems = new MutableLiveData<>(new ArrayList<>());

    private boolean started = false;

    public LiveData<Integer> getProducts() { return products; }
    public LiveData<Integer> getLowStock() { return lowStock; }
    public LiveData<Integer> getPendingRequests() { return pendingRequests; }
    public LiveData<Integer> getActiveTinderas() { return activeTinderas; }

    public LiveData<List<DocumentSnapshot>> getRecentActivities() { return recentActivities; }
    public LiveData<List<DocumentSnapshot>> getRecentRequests() { return recentRequests; }
    public LiveData<List<DocumentSnapshot>> getLowStockItems() { return lowStockItems; }

    public void start(AppUser user) {
        if (started) return;
        started = true;

        listen(db.collection("products").whereEqualTo("isActive", true), products);
        listen(db.collection("products")
                .whereEqualTo("isLowStock", true)
                .whereEqualTo("isActive", true), lowStock);

        if (user.isAdmin()) {
            listen(db.collection("requests").whereEqualTo("status", "pending"), pendingRequests);
            listen(db.collection("users")
                    .whereEqualTo("role", "tindera")
                    .whereEqualTo("isActive", true), activeTinderas);
            listenDocs(db.collection("activityLogs")
                    .orderBy("timestamp", Query.Direction.DESCENDING).limit(5), recentActivities);
            listenDocs(db.collection("requests")
                    .orderBy("createdAt", Query.Direction.DESCENDING).limit(5), recentRequests);
            listenDocs(db.collection("products")
                    .whereEqualTo("isLowStock", true)
                    .whereEqualTo("isActive", true), lowStockItems);
        } else {
            listen(db.collection("requests")
                    .whereEqualTo("requestedBy", user.getUid())
                    .whereEqualTo("status", "pending"), pendingRequests);
            listenDocs(db.collection("activityLogs")
                    .whereEqualTo("userId", user.getUid()).limit(50), recentActivities);
            listenDocs(db.collection("requests")
                    .whereEqualTo("requestedBy", user.getUid()).limit(50), recentRequests);
            listenDocs(db.collection("products")
                    .whereEqualTo("isLowStock", true)
                    .whereEqualTo("isActive", true), lowStockItems);
        }
    }

    private void listen(Query query, MutableLiveData<Integer> target) {
        listeners.add(query.addSnapshotListener((snapshot, error) ->
                target.postValue(error != null || snapshot == null ? -1 : snapshot.size())));
    }

    private void listenDocs(Query query, MutableLiveData<List<DocumentSnapshot>> target) {
        listeners.add(query.addSnapshotListener((snapshot, error) ->
                target.postValue(error != null || snapshot == null
                        ? new ArrayList<>() : snapshot.getDocuments())));
    }

    @Override
    protected void onCleared() {
        for (ListenerRegistration registration : listeners) registration.remove();
        listeners.clear();
    }
}
