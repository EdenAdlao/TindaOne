package com.group5.tindaone.data;

import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.Transaction;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.FirebaseFirestoreException;
import com.group5.tindaone.model.AppUser;
import com.group5.tindaone.model.Product;
import com.group5.tindaone.util.AppNotificationHelper;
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


        batch.commit()
                .addOnSuccessListener(v -> {
                    AppNotificationHelper.notifyNewProductRequest(product.getName(), tindera.getName());
                    callback.onSuccess(null);
                })
                .addOnFailureListener(e -> callback.onError(friendly(e)));
    }

    /** Tindera: submits a price change request. */
    public void submitPriceChangeRequest(String barcode, double newPrice, AppUser tindera, RepoCallback<Void> callback) {
        Map<String, Object> productData = new HashMap<>();
        productData.put("barcode", barcode);
        productData.put("price", newPrice);

        Map<String, Object> request = new HashMap<>();
        request.put("type", "price_change");
        request.put("requestedBy", tindera.getUid());
        request.put("requestedByName", tindera.getName());
        request.put("productData", productData);
        request.put("status", "pending");
        request.put("createdAt", FieldValue.serverTimestamp());

        db.collection("requests").document().set(request)
                .addOnSuccessListener(v -> {
                    AppNotificationHelper.notifyNewProductRequest("Price Update", tindera.getName());
                    callback.onSuccess(null);
                })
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
            return null;
        })
                .addOnSuccessListener(v -> {
                    AppNotificationHelper.notifyPriceChanged(product.getName());
                    callback.onSuccess(null);
                })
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

    public void approvePriceChangeRequest(String requestId, AppUser admin, RepoCallback<Void> callback) {
        DocumentReference requestRef = db.collection("requests").document(requestId);
        requestRef.get().addOnSuccessListener(snap -> {
            if (!snap.exists()) {
                callback.onError("Request not found.");
                return;
            }
            Map<String, Object> pd = (Map<String, Object>) snap.get("productData");
            if (pd == null) {
                callback.onError("Invalid request data.");
                return;
            }
            String barcode = (String) pd.get("barcode");
            double newPrice = pd.get("price") instanceof Number ? ((Number) pd.get("price")).doubleValue() : 0.0;

            db.collection("products").document(barcode)
                    .update("price", newPrice, "updatedAt", FieldValue.serverTimestamp(), "updatedBy", admin.getUid())
                    .addOnSuccessListener(v -> {
                        requestRef.update("status", "approved", "reviewedBy", admin.getUid(), "reviewedAt", FieldValue.serverTimestamp())
                                .addOnSuccessListener(v2 -> {
                                    AppNotificationHelper.notifyPriceChanged("Product");
                                    callback.onSuccess(null);
                                })
                                .addOnFailureListener(e -> callback.onError(friendly(e)));
                    })
                    .addOnFailureListener(e -> callback.onError(friendly(e)));
        }).addOnFailureListener(e -> callback.onError(friendly(e)));
    }

    public void declineRequest(String requestId, AppUser admin, RepoCallback<Void> callback) {
        db.collection("requests").document(requestId)
                .update("status", "declined", "reviewedBy", admin.getUid(), "reviewedAt", FieldValue.serverTimestamp())
                .addOnSuccessListener(v -> callback.onSuccess(null))
                .addOnFailureListener(e -> callback.onError(friendly(e)));
    }

    public void updateRequest(String requestId, Map<String, Object> productData, RepoCallback<Void> callback) {
        db.collection("requests").document(requestId)
                .update("productData", productData)
                .addOnSuccessListener(v -> callback.onSuccess(null))
                .addOnFailureListener(e -> callback.onError(friendly(e)));
    }

    public void removeRequest(String requestId, RepoCallback<Void> callback) {
        db.collection("requests").document(requestId).delete()
                .addOnSuccessListener(v -> callback.onSuccess(null))
                .addOnFailureListener(e -> callback.onError(friendly(e)));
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
            return null;
        })
                .addOnSuccessListener(v -> {
                    String productName = productData.get("name") != null ? String.valueOf(productData.get("name")) : "Product";
                    AppNotificationHelper.notifyProductApproved(productName);
                    callback.onSuccess(null);
                })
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
