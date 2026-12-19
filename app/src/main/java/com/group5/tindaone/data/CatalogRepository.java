package com.group5.tindaone.data;

import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.FirebaseFirestoreException;
import com.google.firebase.firestore.WriteBatch;
import com.group5.tindaone.model.AppUser;
import com.group5.tindaone.model.Product;
import com.group5.tindaone.util.BarcodeUtils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;

/** Products, in-store barcodes, and Tindera requests. Every alert goes through Firestore. */
public class CatalogRepository {

    private final FirebaseFirestore db = FirebaseFirestore.getInstance();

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

    /** Admin: creates products/{barcode}. */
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

    /** Tindera: sends a request. The ADMIN gets the alert (adminNotifications). */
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

        WriteBatch batch = db.batch();
        batch.set(requestRef, request);
        batch.set(logRef, log);
        NotificationData.post(batch, false, "new_request", "New Product Request",
                tindera.getName() + " submitted a request for new product '"
                        + product.getName() + "'.",
                product.getBarcode(), tindera.getUid());

        batch.commit()
                .addOnSuccessListener(v -> callback.onSuccess(null))
                .addOnFailureListener(e -> callback.onError(friendly(e)));
    }

    /** Admin: updates a product. Tinderas are notified if the price changed. */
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
                    double oldPrice = oldProduct != null ? oldProduct.getPrice() : product.getPrice();
                    int oldStock = oldProduct != null ? oldProduct.getStock() : product.getStock();
                    boolean low = oldStock <= product.getLowStockThreshold();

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
                        NotificationData.post(transaction, true, "price_changed", "Price Updated",
                                "'" + product.getName() + "' price changed from "
                                        + NotificationData.peso(oldPrice) + " to "
                                        + NotificationData.peso(product.getPrice()) + ".",
                                barcode, admin.getUid());
                    }
                    return null;
                })
                .addOnSuccessListener(v -> callback.onSuccess(null))
                .addOnFailureListener(e -> callback.onError(friendly(e)));
    }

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

    public void approveRequest(String requestId, Map<String, Object> productData,
                               AppUser admin, RepoCallback<Void> callback) {
        if ("price_change".equals(productData.get("requestType"))) {
            executePriceApprove(requestId, productData, admin, callback);
            return;
        }
        String barcode = (String) productData.get("barcode");
        if (barcode == null || barcode.isEmpty()) {
            generateBarcode(new RepoCallback<String>() {
                @Override public void onSuccess(String generatedBarcode) {
                    productData.put("barcode", generatedBarcode);
                    executeApprove(requestId, productData, admin, callback);
                }
                @Override public void onError(String message) { callback.onError(message); }
            });
        } else {
            executeApprove(requestId, productData, admin, callback);
        }
    }

    /** Admin approves a price change: the product price is updated, and TINDERAS are told. */
    private void executePriceApprove(String requestId, Map<String, Object> productData,
                                     AppUser admin, RepoCallback<Void> callback) {
        String barcode = (String) productData.get("barcode");
        double newPrice = productData.get("price") instanceof Number
                ? ((Number) productData.get("price")).doubleValue() : 0.0;
        DocumentReference productRef = db.collection("products").document(barcode);
        DocumentReference requestRef = db.collection("requests").document(requestId);
        DocumentReference logRef = db.collection("activityLogs").document();

        db.runTransaction(transaction -> {
                    DocumentSnapshot snap = transaction.get(productRef);
                    Product product = snap.toObject(Product.class);
                    if (product == null) throw new IllegalStateException("Product does not exist.");
                    double oldPrice = product.getPrice();

                    Map<String, Object> productUpdate = new HashMap<>();
                    productUpdate.put("price", newPrice);
                    productUpdate.put("updatedAt", FieldValue.serverTimestamp());
                    productUpdate.put("updatedBy", admin.getUid());
                    transaction.update(productRef, productUpdate);

                    Map<String, Object> requestUpdate = new HashMap<>();
                    requestUpdate.put("status", "approved");
                    requestUpdate.put("reviewedBy", admin.getUid());
                    requestUpdate.put("reviewedAt", FieldValue.serverTimestamp());
                    transaction.update(requestRef, requestUpdate);

                    Map<String, Object> log = new HashMap<>();
                    log.put("userId", admin.getUid());
                    log.put("userName", admin.getName());
                    log.put("action", "product_updated");
                    log.put("barcode", barcode);
                    log.put("productName", product.getName());
                    log.put("field", "price");
                    log.put("oldValue", oldPrice);
                    log.put("newValue", newPrice);
                    log.put("timestamp", FieldValue.serverTimestamp());
                    transaction.set(logRef, log);

                    NotificationData.post(transaction, true, "price_changed", "Price Updated",
                            "'" + product.getName() + "' price changed from "
                                    + NotificationData.peso(oldPrice) + " to "
                                    + NotificationData.peso(newPrice) + ".",
                            barcode, admin.getUid());
                    return null;
                })
                .addOnSuccessListener(v -> callback.onSuccess(null))
                .addOnFailureListener(e -> callback.onError(friendly(e)));
    }

    /** Admin approves a price-change request. Reads the request itself, then updates the price. */
    public void approvePriceChangeRequest(String requestId, AppUser admin,
                                          RepoCallback<Void> callback) {
        DocumentReference requestRef = db.collection("requests").document(requestId);
        DocumentReference logRef = db.collection("activityLogs").document();

        db.runTransaction(transaction -> {
                    // all reads first
                    DocumentSnapshot reqSnap = transaction.get(requestRef);
                    if (!reqSnap.exists()) throw new IllegalStateException("Request no longer exists.");
                    if (!"pending".equals(reqSnap.getString("status"))) {
                        throw new IllegalStateException("This request was already handled.");
                    }
                    Map<String, Object> data = (Map<String, Object>) reqSnap.get("productData");
                    if (data == null || data.get("barcode") == null) {
                        throw new IllegalStateException("Request has no product.");
                    }
                    String barcode = String.valueOf(data.get("barcode"));
                    double newPrice = data.get("price") instanceof Number
                            ? ((Number) data.get("price")).doubleValue() : 0.0;

                    DocumentReference productRef = db.collection("products").document(barcode);
                    Product product = transaction.get(productRef).toObject(Product.class);
                    if (product == null) throw new IllegalStateException("Product does not exist.");
                    double oldPrice = product.getPrice();

                    // then writes
                    Map<String, Object> productUpdate = new HashMap<>();
                    productUpdate.put("price", newPrice);
                    productUpdate.put("updatedAt", FieldValue.serverTimestamp());
                    productUpdate.put("updatedBy", admin.getUid());
                    transaction.update(productRef, productUpdate);

                    Map<String, Object> requestUpdate = new HashMap<>();
                    requestUpdate.put("status", "approved");
                    requestUpdate.put("reviewedBy", admin.getUid());
                    requestUpdate.put("reviewedAt", FieldValue.serverTimestamp());
                    transaction.update(requestRef, requestUpdate);

                    Map<String, Object> log = new HashMap<>();
                    log.put("userId", admin.getUid());
                    log.put("userName", admin.getName());
                    log.put("action", "product_updated");
                    log.put("barcode", barcode);
                    log.put("productName", product.getName());
                    log.put("field", "price");
                    log.put("oldValue", oldPrice);
                    log.put("newValue", newPrice);
                    log.put("timestamp", FieldValue.serverTimestamp());
                    transaction.set(logRef, log);

                    NotificationData.post(transaction, true, "price_changed", "Price Updated",
                            "'" + product.getName() + "' price changed from "
                                    + NotificationData.peso(oldPrice) + " to "
                                    + NotificationData.peso(newPrice) + ".",
                            barcode, admin.getUid());
                    return null;
                })
                .addOnSuccessListener(v -> callback.onSuccess(null))
                .addOnFailureListener(e -> callback.onError(friendly(e)));
    }

    /** Admin approves: the TINDERAS get the alert (tinderaNotifications). */
    private void executeApprove(String requestId, Map<String, Object> productData,
                                AppUser admin, RepoCallback<Void> callback) {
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
                    Object name = productData.get("name");

                    Map<String, Object> data = new HashMap<>();
                    data.put("barcode", barcode);
                    data.put("altBarcodes", new ArrayList<String>());
                    data.put("name", name);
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
                    log.put("productName", name);
                    log.put("field", "request");
                    log.put("oldValue", "pending");
                    log.put("newValue", "approved");
                    log.put("timestamp", FieldValue.serverTimestamp());
                    transaction.set(logRef, log);

                    NotificationData.post(transaction, true, "product_approved", "Product Approved",
                            "'" + name + "' has been approved and added to the store.",
                            barcode, admin.getUid());
                    return null;
                })
                .addOnSuccessListener(v -> callback.onSuccess(null))
                .addOnFailureListener(e -> callback.onError(friendly(e)));
    }

    public void declineRequest(String requestId, AppUser admin, RepoCallback<Void> callback) {
        DocumentReference requestRef = db.collection("requests").document(requestId);
        Map<String, Object> requestUpdate = new HashMap<>();
        requestUpdate.put("status", "declined");
        requestUpdate.put("reviewedBy", admin.getUid());
        requestUpdate.put("reviewedAt", FieldValue.serverTimestamp());

        requestRef.update(requestUpdate)
                .addOnSuccessListener(v -> callback.onSuccess(null))
                .addOnFailureListener(e -> callback.onError(friendly(e)));
    }

    public void removeRequest(String requestId, RepoCallback<Void> callback) {
        db.collection("requests").document(requestId).delete()
                .addOnSuccessListener(v -> callback.onSuccess(null))
                .addOnFailureListener(e -> callback.onError(friendly(e)));
    }

    /** Tindera edits a pending request: the ADMIN is told. Note the new AppUser parameter. */
    public void updateRequest(String requestId, Map<String, Object> productData,
                              AppUser tindera, RepoCallback<Void> callback) {
        DocumentReference requestRef = db.collection("requests").document(requestId);
        Map<String, Object> update = new HashMap<>();
        update.put("productData", productData);

        WriteBatch batch = db.batch();
        batch.update(requestRef, update);
        Object name = productData.get("name") != null ? productData.get("name") : productData.get("productName");
        NotificationData.post(batch, false, "general_request", "Product Request Updated",
                tindera.getName() + " edited their request for '" + name + "'.",
                String.valueOf(productData.get("barcode")), tindera.getUid());

        batch.commit()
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

    /** Tindera: asks the Admin to change a product's price. The ADMIN gets the alert. */
    public void submitPriceChangeRequest(String barcode, double newPrice, AppUser tindera,
                                         RepoCallback<Void> callback) {
        DocumentReference productRef = db.collection("products").document(barcode);
        DocumentReference requestRef = db.collection("requests").document();
        DocumentReference logRef = db.collection("activityLogs").document();

        db.runTransaction(transaction -> {
                    DocumentSnapshot snap = transaction.get(productRef);
                    Product product = snap.toObject(Product.class);
                    if (product == null) throw new IllegalStateException("Product does not exist.");

                    Map<String, Object> productData = new HashMap<>();
                    productData.put("requestType", "price_change");
                    productData.put("barcode", barcode);
                    productData.put("name", product.getName());
                    productData.put("price", newPrice);          // shown in the request list
                    productData.put("oldPrice", product.getPrice());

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

                    Map<String, Object> log = new HashMap<>();
                    log.put("userId", tindera.getUid());
                    log.put("userName", tindera.getName());
                    log.put("action", "product_request");
                    log.put("barcode", barcode);
                    log.put("productName", product.getName());
                    log.put("field", "price");
                    log.put("oldValue", product.getPrice());
                    log.put("newValue", newPrice);
                    log.put("timestamp", FieldValue.serverTimestamp());
                    transaction.set(logRef, log);

                    NotificationData.post(transaction, false, "general_request", "Price Change Request",
                            tindera.getName() + " requested a price change for '" + product.getName()
                                    + "': " + NotificationData.peso(product.getPrice()) + " to "
                                    + NotificationData.peso(newPrice) + ".",
                            barcode, tindera.getUid());
                    return null;
                })
                .addOnSuccessListener(v -> callback.onSuccess(null))
                .addOnFailureListener(e -> callback.onError(friendly(e)));
    }
}