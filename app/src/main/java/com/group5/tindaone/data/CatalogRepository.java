package com.group5.tindaone.data;

import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.Transaction;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.FirebaseFirestoreException;
import com.group5.tindaone.model.AppUser;
import com.group5.tindaone.model.Product;
import com.group5.tindaone.util.BarcodeUtils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/** Creating products (Admin), generating in-store barcodes (Admin), and Tindera product requests. */
public class CatalogRepository {

    private final FirebaseFirestore db = FirebaseFirestore.getInstance();

    /**
     * Reserves the next in-store barcode number. A transaction guarantees two phones
     * can never receive the same number. Creates counters/barcode if it does not exist.
     */
    public void generateBarcode(RepoCallback<String> callback) {
        DocumentReference counterRef = db.collection("counters").document("barcode");
        db.runTransaction(transaction -> {
            DocumentSnapshot snap = transaction.get(counterRef);
            Long last = snap.getLong("lastNumber");
            long next = (last == null ? 0L : last) + 1;
            Map<String, Object> data = new HashMap<>();
            data.put("lastNumber", next);
            transaction.set(counterRef, data);
            return BarcodeUtils.buildInStoreCode(next);
        })
                .addOnSuccessListener(callback::onSuccess)
                .addOnFailureListener(e -> callback.onError(friendly(e)));
    }

    /** Admin: creates products/{barcode}. Refuses to overwrite an existing product. */
    public void createProduct(Product product, AppUser admin, RepoCallback<Product> callback) {
        final String barcode = product.getBarcode();
        DocumentReference productRef = db.collection("products").document(barcode);
        DocumentReference logRef = db.collection("activityLogs").document();

        db.runTransaction(transaction -> {
            if (transaction.get(productRef).exists()) {
                throw new IllegalStateException("A product with this barcode already exists.");
            }
            boolean low = product.getStock() <= product.getLowStockThreshold();

            Map<String, Object> data = new HashMap<>();
            data.put("barcode", barcode);
            data.put("altBarcodes", new ArrayList<String>());
            data.put("name", product.getName());
            data.put("category", product.getCategory());
            data.put("amount", product.getAmount());
            data.put("unit", product.getUnit());
            data.put("price", product.getPrice());
            data.put("stock", product.getStock());
            data.put("lowStockThreshold", product.getLowStockThreshold());
            data.put("isLowStock", low);
            data.put("isActive", true);
            data.put("isBarcodeGenerated", product.getIsBarcodeGenerated());
            if (product.getImageBase64() != null && !product.getImageBase64().isEmpty()) {
                data.put("imageBase64", product.getImageBase64());
            }
            data.put("createdAt", FieldValue.serverTimestamp());
            data.put("updatedAt", FieldValue.serverTimestamp());
            data.put("updatedBy", admin.getUid());
            transaction.set(productRef, data);

            Map<String, Object> log = new HashMap<>();
            log.put("userId", admin.getUid());
            log.put("userName", admin.getName());
            log.put("action", "product_added");
            log.put("barcode", barcode);
            log.put("productName", product.getName());
            log.put("field", "product");
            log.put("oldValue", null);
            log.put("newValue", product.getName());
            log.put("timestamp", FieldValue.serverTimestamp());
            transaction.set(logRef, log);
            return product;
        })
                .addOnSuccessListener(callback::onSuccess)
                .addOnFailureListener(e -> callback.onError(friendly(e)));
    }

    /** Tindera: sends a new-product request for the Admin to review. */
    public void submitRequest(Product product, AppUser tindera, RepoCallback<Void> callback) {
        Map<String, Object> productData = new HashMap<>();
        productData.put("barcode", product.getBarcode());
        productData.put("needsBarcode", product.getBarcode().isEmpty());
        productData.put("name", product.getName());
        productData.put("category", product.getCategory());
        productData.put("amount", product.getAmount());
        productData.put("unit", product.getUnit());
        productData.put("price", product.getPrice());
        productData.put("stock", product.getStock());
        productData.put("lowStockThreshold", product.getLowStockThreshold());
        if (product.getImageBase64() != null && !product.getImageBase64().isEmpty()) {
            productData.put("imageBase64", product.getImageBase64());
        }

        Map<String, Object> request = new HashMap<>();
        request.put("type", "new_product");
        request.put("requestedBy", tindera.getUid());
        request.put("requestedByName", tindera.getName());
        request.put("productData", productData);
        request.put("status", "pending");
        request.put("reviewedBy", null);
        request.put("reviewedAt", null);
        request.put("createdAt", FieldValue.serverTimestamp());

        DocumentReference requestRef = db.collection("requests").document();
        DocumentReference logRef = db.collection("activityLogs").document();

        Map<String, Object> log = new HashMap<>();
        log.put("userId", tindera.getUid());
        log.put("userName", tindera.getName());
        log.put("action", "product_request");
        log.put("productName", product.getName());
        log.put("field", "request");
        log.put("oldValue", null);
        log.put("newValue", product.getName());
        log.put("timestamp", FieldValue.serverTimestamp());

        com.google.firebase.firestore.WriteBatch batch = db.batch();
        batch.set(requestRef, request);
        batch.set(logRef, log);

        batch.set(NotificationData.ref(NotificationData.ADMIN), NotificationData.make(
                "new_product_request", "New product request",
                tindera.getName() + " requested to add " + product.getName() + ".",
                product.getBarcode(), tindera.getUid()));

        batch.commit()
                .addOnSuccessListener(v -> callback.onSuccess(null))
                .addOnFailureListener(e -> callback.onError(friendly(e)));
    }

    /** Admin: updates an existing product. */
    public void updateProduct(Product product, AppUser admin, RepoCallback<Void> callback) {
        final String barcode = product.getBarcode();
        DocumentReference productRef = db.collection("products").document(barcode);
        DocumentReference logRef = db.collection("activityLogs").document();

        db.runTransaction(transaction -> {
            DocumentSnapshot snap = transaction.get(productRef);
            if (!snap.exists()) {
                throw new IllegalStateException("Product does not exist.");
            }
            Product oldProduct = snap.toObject(Product.class);
            String oldName = oldProduct != null ? oldProduct.getName() : "";
            int oldStock = oldProduct != null ? oldProduct.getStock() : product.getStock();
            boolean low = oldStock <= product.getLowStockThreshold();
                    double oldPrice = oldProduct != null ? oldProduct.getPrice() : product.getPrice();

            Map<String, Object> data = new HashMap<>();
            data.put("name", product.getName());
            data.put("category", product.getCategory());
            data.put("amount", product.getAmount());
            data.put("unit", product.getUnit());
            data.put("price", product.getPrice());
            data.put("lowStockThreshold", product.getLowStockThreshold());
            data.put("isLowStock", low);
            if (product.getImageBase64() != null) {
                data.put("imageBase64", product.getImageBase64());
            }
            data.put("updatedAt", FieldValue.serverTimestamp());
            data.put("updatedBy", admin.getUid());
            transaction.update(productRef, data);

            Map<String, Object> log = new HashMap<>();
            log.put("userId", admin.getUid());
            log.put("userName", admin.getName());
            log.put("action", "product_updated");
            log.put("barcode", barcode);
            log.put("productName", product.getName());
            log.put("field", "product");
            log.put("oldValue", oldName);
            log.put("newValue", product.getName());
            log.put("timestamp", FieldValue.serverTimestamp());
            transaction.set(logRef, log);
                    if (Double.compare(oldPrice, product.getPrice()) != 0) {
                        transaction.set(NotificationData.ref(NotificationData.TINDERA), NotificationData.make(
                                "price_changed", "Price changed",
                                product.getName() + ": " + NotificationData.peso(oldPrice)
                                        + " \u2192 " + NotificationData.peso(product.getPrice()),
                                barcode, admin.getUid()));
                    }
            return null;
        })
                .addOnSuccessListener(v -> callback.onSuccess(null))
                .addOnFailureListener(e -> callback.onError(friendly(e)));
    }

    /** Admin: removes/deactivates a product by setting isActive = false. */
    public void removeProduct(String barcode, AppUser admin, RepoCallback<Void> callback) {
        DocumentReference productRef = db.collection("products").document(barcode);
        DocumentReference logRef = db.collection("activityLogs").document();

        db.runTransaction(transaction -> {
            DocumentSnapshot snap = transaction.get(productRef);
            if (!snap.exists()) {
                throw new IllegalStateException("Product does not exist.");
            }
            Product product = snap.toObject(Product.class);
            String productName = product != null ? product.getName() : barcode;

            Map<String, Object> data = new HashMap<>();
            data.put("isActive", false);
            data.put("updatedAt", FieldValue.serverTimestamp());
            data.put("updatedBy", admin.getUid());
            transaction.update(productRef, data);

            Map<String, Object> log = new HashMap<>();
            log.put("userId", admin.getUid());
            log.put("userName", admin.getName());
            log.put("action", "product_removed");
            log.put("barcode", barcode);
            log.put("productName", productName);
            log.put("field", "isActive");
            log.put("oldValue", true);
            log.put("newValue", false);
            log.put("timestamp", FieldValue.serverTimestamp());
            transaction.set(logRef, log);
            return null;
        })
                .addOnSuccessListener(v -> callback.onSuccess(null))
                .addOnFailureListener(e -> callback.onError(friendly(e)));
    }

    /** Admin: approves a product request, creating the product and updating the request status. */
    public void approveRequest(String requestId, Map<String, Object> productData, AppUser admin, RepoCallback<Void> callback) {
        String barcode = (String) productData.get("barcode");
        if (barcode == null || barcode.isEmpty()) {
            generateBarcode(new RepoCallback<String>() {
                @Override public void onSuccess(String generatedBarcode) {
                    productData.put("barcode", generatedBarcode);
                    executeApprove(requestId, productData, admin, callback);
                }
                @Override public void onError(String message) {
                    callback.onError(message);
                }
            });
        } else {
            executeApprove(requestId, productData, admin, callback);
        }
    }

    private void executeApprove(String requestId, Map<String, Object> productData, AppUser admin, RepoCallback<Void> callback) {
        String barcode = (String) productData.get("barcode");
        DocumentReference productRef = db.collection("products").document(barcode);
        DocumentReference requestRef = db.collection("requests").document(requestId);
        DocumentReference logRef = db.collection("activityLogs").document();

        db.runTransaction(transaction -> {
            if (transaction.get(productRef).exists()) {
                throw new IllegalStateException("A product with this barcode already exists.");
            }
            double price = productData.get("price") instanceof Number ? ((Number) productData.get("price")).doubleValue() : 0.0;
            int stock = productData.get("stock") instanceof Number ? ((Number) productData.get("stock")).intValue() : 0;
            int threshold = productData.get("lowStockThreshold") instanceof Number ? ((Number) productData.get("lowStockThreshold")).intValue() : 5;
            boolean low = stock <= threshold;

            Map<String, Object> data = new HashMap<>();
            data.put("barcode", barcode);
            data.put("altBarcodes", new ArrayList<String>());
            data.put("name", productData.get("name"));
            data.put("category", productData.get("category") != null ? productData.get("category") : "");
            data.put("amount", productData.get("amount") instanceof Number ? ((Number) productData.get("amount")).doubleValue() : 0.0);
            data.put("unit", productData.get("unit") != null ? productData.get("unit") : "pc");
            data.put("price", price);
            data.put("stock", stock);
            data.put("lowStockThreshold", threshold);
            data.put("isLowStock", low);
            data.put("isActive", true);
            data.put("isBarcodeGenerated", productData.get("needsBarcode") != null && (boolean) productData.get("needsBarcode"));
            if (productData.get("imageBase64") != null) {
                data.put("imageBase64", productData.get("imageBase64"));
            }
            data.put("createdAt", FieldValue.serverTimestamp());
            data.put("updatedAt", FieldValue.serverTimestamp());
            data.put("updatedBy", admin.getUid());
            transaction.set(productRef, data);

            Map<String, Object> requestUpdate = new HashMap<>();
            requestUpdate.put("status", "approved");
            requestUpdate.put("reviewedBy", admin.getUid());
            requestUpdate.put("reviewedAt", FieldValue.serverTimestamp());
            transaction.update(requestRef, requestUpdate);

            Map<String, Object> log = new HashMap<>();
            log.put("userId", admin.getUid());
            log.put("userName", admin.getName());
            log.put("action", "product_approved");
            log.put("barcode", barcode);
            log.put("productName", productData.get("name"));
            log.put("field", "request");
            log.put("oldValue", "pending");
            log.put("newValue", "approved");
            log.put("timestamp", FieldValue.serverTimestamp());
            transaction.set(logRef, log);
            transaction.set(NotificationData.ref(NotificationData.TINDERA), NotificationData.make(
                    "product_approved", "New product added",
                    productData.get("name") + " is now in the product list.",
                    barcode, admin.getUid()));
            return null;
        })
                .addOnSuccessListener(v -> callback.onSuccess(null))
                .addOnFailureListener(e -> callback.onError(friendly(e)));
    }


    /** Tindera: submits a request to change an existing product's price. */
    public void submitPriceChangeRequest(
            String barcode,
            double newPrice,
            AppUser tindera,
            RepoCallback<Void> callback
    ) {
        if (barcode == null || barcode.trim().isEmpty() || newPrice < 0) {
            callback.onError("Invalid product or price.");
            return;
        }

        DocumentReference productRef = db.collection("products").document(barcode);
        DocumentReference requestRef = db.collection("requests").document();

        db.runTransaction(transaction -> {
                    DocumentSnapshot productSnap = transaction.get(productRef);

                    if (!productSnap.exists()) {
                        throw new IllegalStateException("Product does not exist.");
                    }

                    Number currentPriceValue = (Number) productSnap.get("price");
                    double currentPrice = currentPriceValue != null
                            ? currentPriceValue.doubleValue() : 0.0;

                    if (currentPrice == newPrice) {
                        throw new IllegalStateException("The new price is the same as the current price.");
                    }

                    Map<String, Object> productData = new HashMap<>();
                    productData.put("barcode", barcode);
                    productData.put("productName", productSnap.getString("name"));
                    productData.put("currentPrice", currentPrice);
                    productData.put("newPrice", newPrice);

                    Map<String, Object> request = new HashMap<>();
                    request.put("type", "price_change");
                    request.put("requestedBy", tindera.getUid());
                    request.put("requestedByName", tindera.getName());
                    request.put("productData", productData);
                    request.put("status", "pending");
                    request.put("reviewedBy", null);
                    request.put("reviewedAt", null);
                    request.put("createdAt", FieldValue.serverTimestamp());

                    transaction.set(requestRef, request);
                    transaction.set(NotificationData.ref(NotificationData.ADMIN), NotificationData.make(
                            "price_change_request", "Price change request",
                            tindera.getName() + " asked to change " + productSnap.getString("name")
                                    + " from " + NotificationData.peso(currentPrice)
                                    + " to " + NotificationData.peso(newPrice) + ".",
                            barcode, tindera.getUid()));
                    return null;
                }).addOnSuccessListener(v -> callback.onSuccess(null))
                .addOnFailureListener(e -> callback.onError(friendly(e)));
    }

    /** Tindera: edits their own pending price-change request. */
    public void updatePendingPriceChangeRequest(
            String requestId,
            double newPrice,
            AppUser tindera,
            RepoCallback<Void> callback
    ) {
        DocumentReference requestRef = db.collection("requests").document(requestId);

        db.runTransaction(transaction -> {
                    DocumentSnapshot requestSnap = transaction.get(requestRef);

                    if (!requestSnap.exists()) {
                        throw new IllegalStateException("Request not found.");
                    }

                    if (!tindera.getUid().equals(requestSnap.getString("requestedBy"))) {
                        throw new IllegalStateException("You can only edit your own requests.");
                    }

                    if (!"pending".equals(requestSnap.getString("status"))) {
                        throw new IllegalStateException("Only pending requests can be edited.");
                    }

                    if (!"price_change".equals(requestSnap.getString("type"))) {
                        throw new IllegalStateException("This is not a price-change request.");
                    }

                    Map<String, Object> productData =
                            (Map<String, Object>) requestSnap.get("productData");

                    if (productData == null) {
                        throw new IllegalStateException("Request product data is missing.");
                    }

                    String barcode = (String) productData.get("barcode");
                    if (barcode == null || barcode.trim().isEmpty()) {
                        throw new IllegalStateException("Product barcode is missing.");
                    }

                    DocumentReference productRef = db.collection("products").document(barcode);
                    DocumentSnapshot productSnap = transaction.get(productRef);

                    if (!productSnap.exists()) {
                        throw new IllegalStateException("Product no longer exists.");
                    }

                    Number currentPriceValue = (Number) productSnap.get("price");
                    double currentPrice = currentPriceValue != null
                            ? currentPriceValue.doubleValue() : 0.0;

                    if (newPrice < 0 || newPrice == currentPrice) {
                        throw new IllegalStateException("Enter a different valid price.");
                    }

                    Map<String, Object> updatedData = new HashMap<>();
                    updatedData.put("barcode", barcode);
                    updatedData.put("productName", productSnap.getString("name"));
                    updatedData.put("currentPrice", currentPrice);
                    updatedData.put("newPrice", newPrice);

                    transaction.update(requestRef, "productData", updatedData);
                    return null;
                }).addOnSuccessListener(v -> callback.onSuccess(null))
                .addOnFailureListener(e -> callback.onError(friendly(e)));
    }

    /** Tindera: removes their own pending request. */
    public void removePendingRequest(
            String requestId,
            AppUser tindera,
            RepoCallback<Void> callback
    ) {
        DocumentReference requestRef = db.collection("requests").document(requestId);

        db.runTransaction(transaction -> {
                    DocumentSnapshot requestSnap = transaction.get(requestRef);

                    if (!requestSnap.exists()) {
                        throw new IllegalStateException("Request not found.");
                    }

                    if (!tindera.getUid().equals(requestSnap.getString("requestedBy"))) {
                        throw new IllegalStateException("You can only remove your own requests.");
                    }

                    if (!"pending".equals(requestSnap.getString("status"))) {
                        throw new IllegalStateException("Only pending requests can be removed.");
                    }

                    transaction.delete(requestRef);
                    return null;
                }).addOnSuccessListener(v -> callback.onSuccess(null))
                .addOnFailureListener(e -> callback.onError(friendly(e)));
    }

    /** Admin: approves a price-change request and logs the actual price change. */
    public void approvePriceChangeRequest(
            String requestId,
            AppUser admin,
            RepoCallback<Void> callback
    ) {
        DocumentReference requestRef = db.collection("requests").document(requestId);
        DocumentReference logRef = db.collection("activityLogs").document();

        db.runTransaction(transaction -> {
                    DocumentSnapshot requestSnap = transaction.get(requestRef);

                    if (!requestSnap.exists()) {
                        throw new IllegalStateException("Request not found.");
                    }

                    if (!"pending".equals(requestSnap.getString("status"))) {
                        throw new IllegalStateException("This request has already been reviewed.");
                    }

                    if (!"price_change".equals(requestSnap.getString("type"))) {
                        throw new IllegalStateException("This is not a price-change request.");
                    }

                    Map<String, Object> productData =
                            (Map<String, Object>) requestSnap.get("productData");

                    if (productData == null) {
                        throw new IllegalStateException("Request product data is missing.");
                    }

                    String barcode = (String) productData.get("barcode");
                    Object newPriceValue = productData.get("newPrice");

                    if (barcode == null || !(newPriceValue instanceof Number)) {
                        throw new IllegalStateException("The requested price information is invalid.");
                    }

                    double newPrice = ((Number) newPriceValue).doubleValue();

                    if (newPrice < 0) {
                        throw new IllegalStateException("The requested price is invalid.");
                    }

                    DocumentReference productRef = db.collection("products").document(barcode);
                    DocumentSnapshot productSnap = transaction.get(productRef);

                    if (!productSnap.exists()) {
                        throw new IllegalStateException("Product no longer exists.");
                    }

                    Number oldPriceValue = (Number) productSnap.get("price");
                    double oldPrice = oldPriceValue != null ? oldPriceValue.doubleValue() : 0.0;
                    String productName = productSnap.getString("name");

                    transaction.update(productRef,
                            "price", newPrice,
                            "updatedAt", FieldValue.serverTimestamp(),
                            "updatedBy", admin.getUid());

                    Map<String, Object> requestUpdate = new HashMap<>();
                    requestUpdate.put("status", "approved");
                    requestUpdate.put("reviewedBy", admin.getUid());
                    requestUpdate.put("reviewedAt", FieldValue.serverTimestamp());
                    transaction.update(requestRef, requestUpdate);

                    Map<String, Object> log = new HashMap<>();
                    log.put("userId", admin.getUid());
                    log.put("userName", admin.getName());
                    log.put("action", "price_change_approved");
                    log.put("barcode", barcode);
                    log.put("productName", productName != null ? productName : barcode);
                    log.put("field", "price");
                    log.put("oldValue", oldPrice);
                    log.put("newValue", newPrice);
                    log.put("timestamp", FieldValue.serverTimestamp());
                    transaction.set(logRef, log);
                    transaction.set(NotificationData.ref(NotificationData.TINDERA), NotificationData.make(
                            "price_changed", "Price changed",
                            (productName != null ? productName : barcode) + ": "
                                    + NotificationData.peso(oldPrice) + " \u2192 " + NotificationData.peso(newPrice),
                            barcode, admin.getUid()));

                    return null;
                }).addOnSuccessListener(v -> callback.onSuccess(null))
                .addOnFailureListener(e -> callback.onError(friendly(e)));
    }

    /** Admin: rejects a pending product or price-change request. */
    public void declineRequest(
            String requestId,
            AppUser admin,
            RepoCallback<Void> callback
    ) {
        DocumentReference requestRef = db.collection("requests").document(requestId);
        DocumentReference logRef = db.collection("activityLogs").document();

        db.runTransaction(transaction -> {
                    DocumentSnapshot requestSnap = transaction.get(requestRef);

                    if (!requestSnap.exists()) {
                        throw new IllegalStateException("Request not found.");
                    }

                    if (!"pending".equals(requestSnap.getString("status"))) {
                        throw new IllegalStateException("This request has already been reviewed.");
                    }

                    Map<String, Object> requestUpdate = new HashMap<>();
                    requestUpdate.put("status", "rejected");
                    requestUpdate.put("reviewedBy", admin.getUid());
                    requestUpdate.put("reviewedAt", FieldValue.serverTimestamp());
                    transaction.update(requestRef, requestUpdate);

                    Map<String, Object> log = new HashMap<>();
                    log.put("userId", admin.getUid());
                    log.put("userName", admin.getName());
                    log.put("action", "request_rejected");
                    log.put("barcode", null);
                    log.put("productName", requestSnap.getString("type"));
                    log.put("field", "request");
                    log.put("oldValue", "pending");
                    log.put("newValue", "rejected");
                    log.put("timestamp", FieldValue.serverTimestamp());
                    transaction.set(logRef, log);

                    return null;
                }).addOnSuccessListener(v -> callback.onSuccess(null))
                .addOnFailureListener(e -> callback.onError(friendly(e)));
    }

    /** Tindera: removes/cancels their product request. */
    public void removeRequest(String requestId, RepoCallback<Void> callback) {
        db.collection("requests").document(requestId).delete()
                .addOnSuccessListener(v -> callback.onSuccess(null))
                .addOnFailureListener(e -> callback.onError(friendly(e)));
    }

    /** Tindera: updates their pending product request data. */
    public void updateRequest(String requestId, Map<String, Object> productData, RepoCallback<Void> callback) {
        Map<String, Object> update = new HashMap<>();
        update.put("productData", productData);
        db.collection("requests").document(requestId).update(update)
                .addOnSuccessListener(v -> callback.onSuccess(null))
                .addOnFailureListener(e -> callback.onError(friendly(e)));
    }

    private static String friendly(Exception e) {
        if (e instanceof IllegalStateException && e.getMessage() != null) return e.getMessage();
        if (e instanceof FirebaseFirestoreException) {
            switch (((FirebaseFirestoreException) e).getCode()) {
                case PERMISSION_DENIED:
                    return "You don't have permission to do this. Check your Firestore rules.";
                case UNAVAILABLE:
                    return "No internet connection. This action needs internet.";
                default:
                    break;
            }
        }
        return "Something went wrong. Please try again.";
    }
}