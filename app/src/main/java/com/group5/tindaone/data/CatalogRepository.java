package com.group5.tindaone.data;

import com.google.firebase.firestore.CollectionReference;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.FirebaseFirestoreException;
import com.google.firebase.firestore.Query;
import com.google.firebase.firestore.WriteBatch;
import com.group5.tindaone.model.AppUser;
import com.group5.tindaone.model.Product;
import com.group5.tindaone.model.RestockItem;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Products catalog, barcode generation, and Tindera product/price/restock-finish requests. */
public class CatalogRepository {

    private final FirebaseFirestore db = FirebaseFirestore.getInstance();

    private CollectionReference products() { return db.collection("products"); }

    private static String friendly(Exception e) {
        if (e instanceof IllegalStateException && e.getMessage() != null) return e.getMessage();
        if (e instanceof FirebaseFirestoreException) {
            switch (((FirebaseFirestoreException) e).getCode()) {
                case PERMISSION_DENIED:
                    return "Not allowed. You might need admin privileges for this action.";
                case UNAVAILABLE:
                    return "No internet connection. This action needs internet.";
                default:
                    break;
            }
        }
        return "Something went wrong. Please try again.";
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

                    NotificationData.post(transaction, admin.isAdmin(), "new_product_added", "New Product Added",
                            admin.getName() + " added new product '" + product.getName() + "'.", barcode, admin.getUid());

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

    /** Tindera: submits a price change request. */
    public void submitPriceChangeRequest(String barcode, double newPrice, AppUser tindera, RepoCallback<Void> callback) {
        Map<String, Object> productData = new HashMap<>();
        productData.put("barcode", barcode);
        productData.put("price", newPrice);
        productData.put("requestType", "price_change");

        Map<String, Object> request = new HashMap<>();
        request.put("type", "price_change");
        request.put("requestedBy", tindera.getUid());
        request.put("requestedByName", tindera.getName());
        request.put("productData", productData);
        request.put("status", "pending");
        request.put("createdAt", FieldValue.serverTimestamp());

        db.collection("requests").document().set(request)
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

                    NotificationData.post(transaction, admin.isAdmin(), "product_removed", "Product Removed",
                            admin.getName() + " removed product '" + productName + "'.", barcode, admin.getUid());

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
        if ("restock_finish".equals(productData.get("requestType")) || productData.get("listId") != null) {
            executeRestockFinishApprove(requestId, productData, admin, callback);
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

    private void executeRestockFinishApprove(String requestId, Map<String, Object> productData,
                                             AppUser admin, RepoCallback<Void> callback) {
        String listId = (String) productData.get("listId");
        String listName = (String) productData.get("listName");
        List<Map<String, Object>> rawItems = (List<Map<String, Object>>) productData.get("items");
        List<RestockItem> items = new ArrayList<>();
        if (rawItems != null) {
            for (Map<String, Object> rm : rawItems) {
                RestockItem it = new RestockItem();
                it.setBarcode((String) rm.get("barcode"));
                it.setName((String) rm.get("name"));
                it.setCategory((String) rm.get("category"));
                it.setQtyToBuy(rm.get("qtyToBuy") instanceof Number ? ((Number) rm.get("qtyToBuy")).intValue() : 1);
                it.setBought(rm.get("bought") instanceof Boolean && (Boolean) rm.get("bought"));
                it.setBoughtQty(rm.get("boughtQty") instanceof Number ? ((Number) rm.get("boughtQty")).intValue() : 0);
                items.add(it);
            }
        }

        RestockRepository restockRepo = new RestockRepository();
        restockRepo.finishListWithStockUpdate(listId, listName, items, admin, new RepoCallback<Void>() {
            @Override public void onSuccess(Void result) {
                db.collection("requests").document(requestId)
                        .update("status", "approved", "reviewedBy", admin.getUid(), "reviewedAt", FieldValue.serverTimestamp())
                        .addOnSuccessListener(v -> callback.onSuccess(null))
                        .addOnFailureListener(e -> callback.onError(friendly(e)));
            }
            @Override public void onError(String message) {
                callback.onError(message);
            }
        });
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

                    DocumentSnapshot prodSnap = transaction.get(productRef);
                    double oldPrice = prodSnap.exists() && prodSnap.get("price") instanceof Number
                            ? ((Number) prodSnap.get("price")).doubleValue() : 0.0;
                    String productName = prodSnap.exists() && prodSnap.getString("name") != null
                            ? prodSnap.getString("name") : "Product";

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
                    log.put("productName", productName);
                    log.put("field", "price");
                    log.put("oldValue", oldPrice);
                    log.put("newValue", newPrice);
                    log.put("timestamp", FieldValue.serverTimestamp());
                    transaction.set(logRef, log);

                    NotificationData.post(transaction, true, "price_changed", "Price Updated",
                            "'" + productName + "' price changed from "
                                    + NotificationData.peso(oldPrice) + " to "
                                    + NotificationData.peso(newPrice) + ".",
                            barcode, admin.getUid());
                    return null;
                })
                .addOnSuccessListener(v -> callback.onSuccess(null))
                .addOnFailureListener(e -> callback.onError(friendly(e)));
    }

    public void declineRequest(String requestId, AppUser admin, RepoCallback<Void> callback) {
        DocumentReference requestRef = db.collection("requests").document(requestId);
        DocumentReference logRef = db.collection("activityLogs").document();

        db.runTransaction(transaction -> {
            DocumentSnapshot reqSnap = transaction.get(requestRef);
            if (!reqSnap.exists()) throw new IllegalStateException("Request not found.");
            String requestedBy = reqSnap.getString("requestedBy");
            Map<String, Object> pd = (Map<String, Object>) reqSnap.get("productData");
            String pName = pd != null && pd.get("name") != null ? String.valueOf(pd.get("name")) : "Product";

            Map<String, Object> requestUpdate = new HashMap<>();
            requestUpdate.put("status", "declined");
            requestUpdate.put("reviewedBy", admin.getUid());
            requestUpdate.put("reviewedAt", FieldValue.serverTimestamp());
            transaction.update(requestRef, requestUpdate);

            Map<String, Object> log = new HashMap<>();
            log.put("userId", admin.getUid());
            log.put("userName", admin.getName());
            log.put("action", "request_declined");
            log.put("productName", pName);
            log.put("field", "request");
            log.put("oldValue", "pending");
            log.put("newValue", "declined");
            log.put("timestamp", FieldValue.serverTimestamp());
            transaction.set(logRef, log);

            if (requestedBy != null) {
                FirebaseFirestore.getInstance().collection(NotificationData.TINDERA)
                        .add(NotificationData.make("product_declined", "Request Declined",
                                "Your request for '" + pName + "' was declined by the administrator.",
                                null, admin.getUid()));
            }
            return null;
        })
                .addOnSuccessListener(v -> callback.onSuccess(null))
                .addOnFailureListener(e -> callback.onError(friendly(e)));
    }

    public void updateRequest(String requestId, Map<String, Object> productData, AppUser user, RepoCallback<Void> callback) {
        DocumentReference requestRef = db.collection("requests").document(requestId);
        DocumentReference logRef = db.collection("activityLogs").document();

        db.runTransaction(transaction -> {
            DocumentSnapshot reqSnap = transaction.get(requestRef);
            if (!reqSnap.exists()) throw new IllegalStateException("Request not found.");

            transaction.update(requestRef, "productData", productData);

            Map<String, Object> log = new HashMap<>();
            log.put("userId", user.getUid());
            log.put("userName", user.getName());
            log.put("action", "request_updated");
            log.put("productName", productData.get("name") != null ? String.valueOf(productData.get("name")) : "Product");
            log.put("field", "request");
            log.put("oldValue", "edited");
            log.put("newValue", "updated");
            log.put("timestamp", FieldValue.serverTimestamp());
            transaction.set(logRef, log);
            return null;
        })
                .addOnSuccessListener(v -> callback.onSuccess(null))
                .addOnFailureListener(e -> callback.onError(friendly(e)));
    }

    public void removeRequest(String requestId, RepoCallback<Void> callback) {
        db.collection("requests").document(requestId).delete()
                .addOnSuccessListener(v -> callback.onSuccess(null))
                .addOnFailureListener(e -> callback.onError(friendly(e)));
    }

    public void generateBarcode(RepoCallback<String> callback) {
        products().orderBy("barcode", Query.Direction.DESCENDING).limit(1).get()
                .addOnSuccessListener(snapshot -> {
                    long next = 1000000000L;
                    for (DocumentSnapshot doc : snapshot.getDocuments()) {
                        String b = doc.getString("barcode");
                        if (b != null && b.matches("\\d{10}")) {
                            long parsed = Long.parseLong(b);
                            if (parsed >= next) {
                                next = parsed + 1;
                            }
                        }
                    }
                    callback.onSuccess(String.valueOf(next));
                })
                .addOnFailureListener(e -> callback.onError(friendly(e)));
    }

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
            data.put("unit", productData.get("unit") != null ? productData.get("unit") : "g");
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
            log.put("action", "product_added");
            log.put("barcode", barcode);
            log.put("productName", name);
            log.put("field", "request");
            log.put("oldValue", "pending");
            log.put("newValue", "approved");
            log.put("timestamp", FieldValue.serverTimestamp());
            transaction.set(logRef, log);

            NotificationData.post(transaction, admin.isAdmin(), "new_product_added", "New Product Added",
                    admin.getName() + " added new product '" + name + "'.", barcode, admin.getUid());

            return null;
        })
                .addOnSuccessListener(v -> callback.onSuccess(null))
                .addOnFailureListener(e -> callback.onError(friendly(e)));
    }
}
