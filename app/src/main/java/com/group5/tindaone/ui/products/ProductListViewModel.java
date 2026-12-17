package com.group5.tindaone.ui.products;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;

import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;
import com.group5.tindaone.model.Product;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Live list of active products. Updates on every phone as soon as anyone changes a product. */
public class ProductListViewModel extends ViewModel {

    private final MutableLiveData<List<Product>> products = new MutableLiveData<>(new ArrayList<>());
    private final MutableLiveData<String> error = new MutableLiveData<>();
    private final ListenerRegistration registration;

    public ProductListViewModel() {
        registration = FirebaseFirestore.getInstance().collection("products")
                .whereEqualTo("isActive", true)
                .addSnapshotListener((snapshot, e) -> {
                    if (e != null || snapshot == null) {
                        error.postValue("Could not load products. Check your connection and Firestore rules.");
                        return;
                    }
                    error.postValue(null);
                    List<Product> list = new ArrayList<>();
                    for (DocumentSnapshot doc : snapshot.getDocuments()) {
                        Product p = doc.toObject(Product.class);
                        if (p == null) continue;
                        if (p.getBarcode() == null || p.getBarcode().isEmpty()) p.setBarcode(doc.getId());
                        list.add(p);
                    }
                    Collections.sort(list, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
                    products.postValue(list);
                });
    }

    public LiveData<List<Product>> getProducts() { return products; }
    public LiveData<String> getError() { return error; }

    @Override
    protected void onCleared() {
        registration.remove();
    }
}
