package com.group5.tindaone.data;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.SetOptions;
import com.group5.tindaone.model.AppUser;
import com.group5.tindaone.model.Product;


import java.util.HashMap;
import java.util.Map;

public class ProductRepository {

    /** Simple callback used because Firestore calls are asynchronous. */
    public interface Callback<T> {
        void onSuccess(@Nullable T result);
        void onError(@NonNull Exception e);
    }

    private final FirebaseFirestore db = FirebaseFirestore.getInstance();
    private final FirebaseAuth auth = FirebaseAuth.getInstance();

    /** Loads the signed-in user's profile (name and role). Returns null if not signed in. */
    public void getCurrentUser(Callback<AppUser> callback) {
        FirebaseUser firebaseUser = auth.getCurrentUser();
        if (firebaseUser == null) {
            callback.onSuccess(null);
            return;
        }
        db.collection("users").document(firebaseUser.getUid()).get()
                .addOnSuccessListener(snap -> callback.onSuccess(snap.toObject(AppUser.class)))
                .addOnFailureListener(callback::onError);
    }

    /**
     * Finds a product by scanned barcode.
     * 1) Direct lookup: the barcode is the document ID (one fast read).
     * 2) Fallback: search the altBarcodes array (damaged-barcode / in-store labels).
     * Calls onSuccess(null) when nothing matches.
     */
    public void findByBarcode(String barcode, Callback<Product> callback) {
        db.collection("products").document(barcode).get()
                .addOnSuccessListener(snap -> {
                    if (snap.exists()) {
                        callback.onSuccess(snap.toObject(Product.class));
                        return;
                    }
                    db.collection("products")
                            .whereArrayContains("altBarcodes", barcode)
                            .limit(1)
                            .get()
                            .addOnSuccessListener(query -> {
                                if (query.isEmpty()) {
                                    callback.onSuccess(null);
                                } else {
                                    callback.onSuccess(
                                            query.getDocuments().get(0).toObject(Product.class));
                                }
                            })
                            .addOnFailureListener(callback::onError);
                })
                .addOnFailureListener(callback::onError);
    }

    /**
     * Adds delta (e.g. -1 or +10) to the stock using a transaction, so two operators
     * updating the same item at the same time cannot overwrite each other.
     * In the same transaction it also recalculates isLowStock, adds/removes the item
     * from the replenishment list, and writes an activity log entry.
     * Only changes fields a Tindera is allowed to change (stock, isLowStock,
     * updatedAt, updatedBy), matching the Firestore security rules.
     * NOTE: Firestore transactions need an internet connection.
     */
    public void adjustStock(String barcode, int delta, AppUser user, Callback<Product> callback) {
        DocumentReference productRef = db.collection("products").document(barcode);
        DocumentReference replenishmentRef = db.collection("replenishment").document(barcode);
        DocumentReference logRef = db.collection("activityLogs").document();

        db.runTransaction(transaction -> {
                    DocumentSnapshot snap = transaction.get(productRef);
                    Product product = snap.toObject(Product.class);
                    if (product == null) throw new IllegalStateException("Product not found");

                    int oldStock = product.getStock();
                    int newStock = Math.max(0, oldStock + delta);
                    boolean wasLow = oldStock <= product.getLowStockThreshold();
                    boolean isLow = newStock <= product.getLowStockThreshold();

                    Map<String, Object> productUpdate = new HashMap<>();
                    productUpdate.put("stock", newStock);
                    productUpdate.put("isLowStock", isLow);
                    productUpdate.put("updatedAt", FieldValue.serverTimestamp());
                    productUpdate.put("updatedBy", user.getUid());
                    transaction.update(productRef, productUpdate);

                    if (isLow) {
                        Map<String, Object> restock = new HashMap<>();
                        restock.put("productName", product.getName());
                        restock.put("currentStock", newStock);
                        restock.put("lowStockThreshold", product.getLowStockThreshold());
                        restock.put("suggestedQty", Math.max(product.getLowStockThreshold() * 2 - newStock, 1));
                        restock.put("status", "pending");
                        restock.put("addedAt", FieldValue.serverTimestamp());
                        transaction.set(replenishmentRef, restock, SetOptions.merge());
                    } else {
                        transaction.delete(replenishmentRef);
                    }

                    Map<String, Object> log = new HashMap<>();
                    log.put("userId", user.getUid());
                    log.put("userName", user.getName());
                    log.put("action", "stock_update");
                    log.put("barcode", barcode);
                    log.put("productName", product.getName());
                    log.put("field", "stock");
                    log.put("oldValue", oldStock);
                    log.put("newValue", newStock);
                    log.put("timestamp", FieldValue.serverTimestamp());
                    transaction.set(logRef, log);

                    // Alerts: out of stock and newly-low go to BOTH roles; "restocked" goes to the Tinderas
                    if (newStock == 0 && oldStock > 0) {
                        NotificationData.notifyBoth(transaction, "out_of_stock", "Out of Stock",
                                "'" + product.getName() + "' is out of stock.",
                                barcode, user.getUid());
                    } else if (isLow && !wasLow) {
                        NotificationData.notifyBoth(transaction, "low_stock", "Low Stock Warning",
                                "'" + product.getName() + "' is running low (only " + newStock + " left).",
                                barcode, user.getUid());
                    } else if (delta > 0) {
                        transaction.set(NotificationData.ref(NotificationData.TINDERA), NotificationData.make(
                                "restocked", "Item Restocked",
                                "'" + product.getName() + "' restocked. Current stock: " + newStock + ".",
                                barcode, user.getUid()));
                    }

                    product.setStock(newStock);
                    product.setIsLowStock(isLow);
                    return product;
                })
                .addOnSuccessListener(callback::onSuccess)
                .addOnFailureListener(callback::onError);
    }
}
