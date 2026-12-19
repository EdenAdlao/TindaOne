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
import com.group5.tindaone.util.AppNotificationHelper;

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
            // All reads must come before any writes in a Firestore transaction
            DocumentSnapshot snap = transaction.get(productRef);
            DocumentSnapshot replSnap = transaction.get(replenishmentRef);
            Product product = snap.toObject(Product.class);
            if (product == null) {
                throw new IllegalStateException("Product not found");
            }

            int oldStock = product.getStock();
            int newStock = Math.max(0, oldStock + delta);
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
                restock.put("suggestedQty",
                        Math.max(product.getLowStockThreshold() * 2 - newStock, 1));
                if (!replSnap.exists()) {            // only brand-new entries start as pending
                    restock.put("status", "pending");
                    restock.put("addedAt", FieldValue.serverTimestamp());
                }
                transaction.set(replenishmentRef, restock, SetOptions.merge());
            } else if (replSnap.exists()) {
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

            NotificationData.post(transaction, user.isAdmin(), "stock_update", "Stock Updated",
                    user.getName() + " updated stock for '" + product.getName() + "' to " + newStock, barcode, user.getUid());

            int threshold = product.getLowStockThreshold();
            String name = product.getName();
            if (newStock == 0 && oldStock > 0) {
                NotificationData.notifyBoth(transaction, "out_of_stock", "Out of stock",
                        name + " is out of stock.", barcode, user.getUid());
            } else if (newStock > 0 && newStock <= threshold && oldStock > threshold) {
                NotificationData.notifyBoth(transaction, "running_low", "Running low",
                        name + " is running low (" + newStock + " left).", barcode, user.getUid());
            } else if (oldStock <= threshold && newStock > threshold) {
                transaction.set(NotificationData.ref(NotificationData.TINDERA), NotificationData.make(
                        "restocked", "Item restocked",
                        name + " is back to " + newStock + " in stock.", barcode, user.getUid()));
            }

            product.setStock(newStock);
            product.setIsLowStock(isLow);
            return product;
        })
                .addOnSuccessListener(updatedProduct -> {
                    if (updatedProduct != null) {
                        if (updatedProduct.getIsLowStock()) {
                            AppNotificationHelper.notifyLowStock(updatedProduct.getName(), updatedProduct.getStock());
                        } else {
                            AppNotificationHelper.notifyRestocked(updatedProduct.getName(), updatedProduct.getStock());
                        }
                    }
                    callback.onSuccess(updatedProduct);
                })
                .addOnFailureListener(callback::onError);
    }
}
