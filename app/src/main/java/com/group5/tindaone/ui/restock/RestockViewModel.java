package com.group5.tindaone.ui.restock;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;

import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;
import com.group5.tindaone.model.Product;
import com.group5.tindaone.model.RestockList;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;

/** Live low-stock products plus open and finished restock lists. */
public class RestockViewModel extends ViewModel {

    private final FirebaseFirestore db = FirebaseFirestore.getInstance();
    private final List<ListenerRegistration> registrations = new ArrayList<>();

    private final MutableLiveData<List<Product>> lowStock = new MutableLiveData<>(new ArrayList<>());
    private final MutableLiveData<List<RestockList>> openLists = new MutableLiveData<>(new ArrayList<>());
    private final MutableLiveData<List<RestockList>> doneLists = new MutableLiveData<>(new ArrayList<>());
    private final MutableLiveData<String> error = new MutableLiveData<>();

    public RestockViewModel() {
        // Source of truth for "what is low" is the products collection itself,
        // so this tab always agrees with the Products tab and the Home card.
        registrations.add(db.collection("products")
                .whereEqualTo("isLowStock", true)
                .whereEqualTo("isActive", true)
                .addSnapshotListener((snapshot, e) -> {
                    if (e != null || snapshot == null) {
                        error.postValue("Could not load low-stock items. Check your connection and Firestore rules.");
                        return;
                    }
                    error.postValue(null);
                    List<Product> list = new ArrayList<>();
                    for (DocumentSnapshot doc : snapshot.getDocuments()) {
                        Product p = doc.toObject(Product.class);
                        if (p == null) continue;
                        if (p.getBarcode() == null || p.getBarcode().isEmpty()) p.setBarcode(doc.getId());
                        if (p.getStock() > p.getLowStockThreshold()) continue;   // ignore a stale flag
                        list.add(p);
                    }
                    // Out of stock first, then the emptiest relative to its alert level, then by name.
                    Collections.sort(list, (a, b) -> {
                        boolean aOut = a.getStock() <= 0;
                        boolean bOut = b.getStock() <= 0;
                        if (aOut != bOut) return aOut ? -1 : 1;
                        double ra = (double) a.getStock() / Math.max(a.getLowStockThreshold(), 1);
                        double rb = (double) b.getStock() / Math.max(b.getLowStockThreshold(), 1);
                        int c = Double.compare(ra, rb);
                        return c != 0 ? c : a.getName().compareToIgnoreCase(b.getName());
                    });
                    lowStock.postValue(list);
                }));

        registrations.add(listen("open", openLists, true));
        registrations.add(listen("done", doneLists, false));
    }

    private ListenerRegistration listen(String status, MutableLiveData<List<RestockList>> target,
                                        boolean byCreated) {
        return db.collection("restockLists").whereEqualTo("status", status)
                .addSnapshotListener((snapshot, e) -> {
                    if (e != null || snapshot == null) {
                        error.postValue("Could not load restock lists. Check your connection and Firestore rules.");
                        return;
                    }
                    List<RestockList> list = new ArrayList<>();
                    for (DocumentSnapshot doc : snapshot.getDocuments()) {
                        RestockList l = doc.toObject(RestockList.class);
                        if (l != null) list.add(l);
                    }
                    Collections.sort(list, (a, b) -> {
                        Date da = byCreated ? a.getCreatedAt() : a.getCompletedAt();
                        Date db2 = byCreated ? b.getCreatedAt() : b.getCompletedAt();
                        if (da == null && db2 == null) return 0;
                        if (da == null) return -1;   // just written locally = newest
                        if (db2 == null) return 1;
                        return db2.compareTo(da);
                    });
                    target.postValue(list);
                });
    }

    public LiveData<List<Product>> getLowStock() { return lowStock; }
    public LiveData<List<RestockList>> getOpenLists() { return openLists; }
    public LiveData<List<RestockList>> getDoneLists() { return doneLists; }
    public LiveData<String> getError() { return error; }

    @Override
    protected void onCleared() {
        for (ListenerRegistration r : registrations) r.remove();
        registrations.clear();
    }
}
