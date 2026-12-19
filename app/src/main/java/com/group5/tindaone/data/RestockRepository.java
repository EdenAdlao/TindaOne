package com.group5.tindaone.data;

import com.google.firebase.firestore.CollectionReference;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.FirebaseFirestoreException;
import com.google.firebase.firestore.WriteBatch;
import com.group5.tindaone.model.AppUser;
import com.group5.tindaone.model.Product;
import com.group5.tindaone.model.RestockList;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Restock lists: create, edit quantities, tick items as bought (which updates product stock),
 * finish (archive) and delete.
 *
 * restockLists/{listId}                  list header (status "open" or "done")
 * restockLists/{listId}/items/{barcode}  one doc per item on the list
 * counters/restock_{yyyy-MM-dd}          per-day running number for "List 1, 2, 3"
 *
 * NOTE: transactions need an internet connection.
 */
public class RestockRepository {

    private final FirebaseFirestore db = FirebaseFirestore.getInstance();

    /** Default quantity to buy: restock up to double the alert level. */
    public static int suggestedQty(Product p) {
        return Math.max(p.getLowStockThreshold() * 2 - p.getStock(), 1);
    }

    private CollectionReference lists() { return db.collection("restockLists"); }

    private static String todayKey() {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
    }

    // ------------------------------------------------------------------ create

    /** Creates the list and its items in ONE transaction. The day counter guarantees unique numbers. */
    public void createList(List<Product> products, AppUser user, RepoCallback<String> callback) {
        if (products == null || products.isEmpty()) {
            callback.onError("Select at least one item.");
            return;
        }
        final String dateKey = todayKey();
        DocumentReference counterRef = db.collection("counters").document("restock_" + dateKey);
        DocumentReference listRef = lists().document();
        DocumentReference logRef = db.collection("activityLogs").document();

        db.runTransaction(transaction -> {
            DocumentSnapshot counter = transaction.get(counterRef);
            Long last = counter.getLong("lastNumber");
            long seq = (last == null ? 0L : last) + 1;

            Map<String, Object> counterData = new HashMap<>();
            counterData.put("lastNumber", seq);
            transaction.set(counterRef, counterData);

            List<String> barcodes = new ArrayList<>();
            for (Product p : products) barcodes.add(p.getBarcode());

            Map<String, Object> header = new HashMap<>();
            header.put("dateKey", dateKey);
            header.put("seq", seq);
            header.put("status", "open");
            header.put("createdBy", user.getUid());
            header.put("createdByName", user.getName());
            header.put("createdAt", FieldValue.serverTimestamp());
            header.put("completedAt", null);
            header.put("itemCount", products.size());
            header.put("boughtCount", 0);
            header.put("barcodes", barcodes);
            transaction.set(listRef, header);

            for (Product p : products) {
                Map<String, Object> item = new HashMap<>();
                item.put("barcode", p.getBarcode());
                item.put("name", p.getName());
                item.put("category", p.getCategory() == null ? "" : p.getCategory());
                item.put("qtyToBuy", suggestedQty(p));
                item.put("bought", false);
                item.put("boughtQty", 0);
                transaction.set(listRef.collection("items").document(p.getBarcode()), item);

                if (p.getIsManuallyRestocked()) {
                    transaction.update(db.collection("products").document(p.getBarcode()), "isManuallyRestocked", false);
                }
            }

            transaction.set(logRef, log(user, "list_created", RestockList.nameOf(dateKey, seq),
                    "list", null, products.size() + " items"));
            return listRef.getId();
        })
                .addOnSuccessListener(callback::onSuccess)
                .addOnFailureListener(e -> callback.onError(friendly(e)));
    }

    // -------------------------------------------------------------- edit items

    public void setQty(String listId, String barcode, int qty, RepoCallback<Void> callback) {
        lists().document(listId).collection("items").document(barcode)
                .update("qtyToBuy", qty)
                .addOnSuccessListener(v -> callback.onSuccess(null))
                .addOnFailureListener(e -> callback.onError(friendly(e)));
    }

    /** Removes an item that has NOT been bought yet from an open list. */
    public void removeItem(String listId, String barcode, RepoCallback<Void> callback) {
        DocumentReference listRef = lists().document(listId);
        WriteBatch batch = db.batch();
        batch.delete(listRef.collection("items").document(barcode));
        batch.update(listRef,
                "itemCount", FieldValue.increment(-1),
                "barcodes", FieldValue.arrayRemove(barcode));
        batch.commit()
                .addOnSuccessListener(v -> callback.onSuccess(null))
                .addOnFailureListener(e -> callback.onError(friendly(e)));
    }

    // ------------------------------------------------------- tick / untick

    /**
     * Marks an item as bought AND adds receivedQty to the product's stock, atomically.
     * Two operators tapping the same item cannot double-count: the second one is refused.
     */
    public void markBought(String listId, String barcode, int receivedQty, AppUser user,
                           RepoCallback<Void> callback) {
        DocumentReference listRef = lists().document(listId);
        DocumentReference itemRef = listRef.collection("items").document(barcode);
        DocumentReference productRef = db.collection("products").document(barcode);
        DocumentReference logRef = db.collection("activityLogs").document();

        db.runTransaction(transaction -> {
            DocumentSnapshot listSnap = transaction.get(listRef);
            DocumentSnapshot itemSnap = transaction.get(itemRef);
            DocumentSnapshot productSnap = transaction.get(productRef);

            if (!listSnap.exists() || !"open".equals(listSnap.getString("status"))) {
                throw new IllegalStateException("This list is already finished.");
            }
            if (!itemSnap.exists()) {
                throw new IllegalStateException("This item is no longer on the list.");
            }
            if (Boolean.TRUE.equals(itemSnap.getBoolean("bought"))) {
                throw new IllegalStateException("Someone already marked this item as bought.");
            }
            Product product = productSnap.exists() ? productSnap.toObject(Product.class) : null;
            if (product == null) {
                throw new IllegalStateException("This product no longer exists.");
            }

            int oldStock = product.getStock();
            int newStock = oldStock + receivedQty;
            boolean low = newStock <= product.getLowStockThreshold();

            Map<String, Object> productUpdate = new HashMap<>();
            productUpdate.put("stock", newStock);
            productUpdate.put("isLowStock", low);
            productUpdate.put("updatedAt", FieldValue.serverTimestamp());
            productUpdate.put("updatedBy", user.getUid());
            transaction.update(productRef, productUpdate);

            Map<String, Object> itemUpdate = new HashMap<>();
            itemUpdate.put("bought", true);
            itemUpdate.put("boughtQty", receivedQty);
            itemUpdate.put("boughtBy", user.getUid());
            itemUpdate.put("boughtAt", FieldValue.serverTimestamp());
            transaction.update(itemRef, itemUpdate);

            transaction.update(listRef, "boughtCount", FieldValue.increment(1));

            Map<String, Object> log = log(user, "restock_bought", product.getName(), "stock", oldStock, newStock);
            log.put("barcode", barcode);
            transaction.set(logRef, log);
            return null;
        })
                .addOnSuccessListener(v -> callback.onSuccess(null))
                .addOnFailureListener(e -> callback.onError(friendly(e)));
    }

    /** Undoes a tick: takes exactly the received quantity back out of stock (never below 0). */
    public void unmarkBought(String listId, String barcode, AppUser user, RepoCallback<Void> callback) {
        DocumentReference listRef = lists().document(listId);
        DocumentReference itemRef = listRef.collection("items").document(barcode);
        DocumentReference productRef = db.collection("products").document(barcode);
        DocumentReference logRef = db.collection("activityLogs").document();

        db.runTransaction(transaction -> {
            DocumentSnapshot listSnap = transaction.get(listRef);
            DocumentSnapshot itemSnap = transaction.get(itemRef);
            DocumentSnapshot productSnap = transaction.get(productRef);

            if (!listSnap.exists() || !"open".equals(listSnap.getString("status"))) {
                throw new IllegalStateException("This list is already finished.");
            }
            if (!itemSnap.exists() || !Boolean.TRUE.equals(itemSnap.getBoolean("bought"))) {
                throw new IllegalStateException("This item is not marked as bought.");
            }
            Product product = productSnap.exists() ? productSnap.toObject(Product.class) : null;
            if (product == null) {
                throw new IllegalStateException("This product no longer exists.");
            }

            Long q = itemSnap.getLong("boughtQty");
            int boughtQty = q == null ? 0 : q.intValue();
            int oldStock = product.getStock();
            int newStock = Math.max(0, oldStock - boughtQty);
            boolean low = newStock <= product.getLowStockThreshold();

            Map<String, Object> productUpdate = new HashMap<>();
            productUpdate.put("stock", newStock);
            productUpdate.put("isLowStock", low);
            productUpdate.put("updatedAt", FieldValue.serverTimestamp());
            productUpdate.put("updatedBy", user.getUid());
            transaction.update(productRef, productUpdate);

            Map<String, Object> itemUpdate = new HashMap<>();
            itemUpdate.put("bought", false);
            itemUpdate.put("boughtQty", 0);
            itemUpdate.put("boughtBy", "");
            itemUpdate.put("boughtAt", null);
            transaction.update(itemRef, itemUpdate);

            transaction.update(listRef, "boughtCount", FieldValue.increment(-1));

            Map<String, Object> log = log(user, "restock_unbought", product.getName(), "stock", oldStock, newStock);
            log.put("barcode", barcode);
            transaction.set(logRef, log);
            return null;
        })
                .addOnSuccessListener(v -> callback.onSuccess(null))
                .addOnFailureListener(e -> callback.onError(friendly(e)));
    }

    // ------------------------------------------------------ finish / delete

    /** Archives the list. After this the Firestore rules make it read-only. */
    public void finishList(String listId, String listName, AppUser user, RepoCallback<Void> callback) {
        DocumentReference listRef = lists().document(listId);
        DocumentReference logRef = db.collection("activityLogs").document();

        Map<String, Object> update = new HashMap<>();
        update.put("status", "done");
        update.put("completedAt", FieldValue.serverTimestamp());
        update.put("finishedBy", user.getUid());

        WriteBatch batch = db.batch();
        batch.update(listRef, update);
        batch.set(logRef, log(user, "list_finished", listName, "list", "open", "done"));
        batch.commit()
                .addOnSuccessListener(v -> callback.onSuccess(null))
                .addOnFailureListener(e -> callback.onError(friendly(e)));
    }

    /** Deletes an open list that has nothing bought yet (e.g. created by mistake). */
    public void deleteList(String listId, String listName, AppUser user, RepoCallback<Void> callback) {
        DocumentReference listRef = lists().document(listId);
        DocumentReference logRef = db.collection("activityLogs").document();

        listRef.collection("items").get()
                .addOnSuccessListener(snapshot -> {
                    WriteBatch batch = db.batch();
                    for (DocumentSnapshot d : snapshot.getDocuments()) batch.delete(d.getReference());
                    batch.delete(listRef);
                    batch.set(logRef, log(user, "list_deleted", listName, "list", null, null));
                    batch.commit()
                            .addOnSuccessListener(v -> callback.onSuccess(null))
                            .addOnFailureListener(e -> callback.onError(friendly(e)));
                })
                .addOnFailureListener(e -> callback.onError(friendly(e)));
    }

    // ---------------------------------------------------------------- helpers

    private static Map<String, Object> log(AppUser user, String action, String subject,
                                           String field, Object oldValue, Object newValue) {
        Map<String, Object> log = new HashMap<>();
        log.put("userId", user.getUid());
        log.put("userName", user.getName());
        log.put("action", action);
        log.put("productName", subject);   // for list actions this is the list name
        log.put("field", field);
        log.put("oldValue", oldValue);
        log.put("newValue", newValue);
        log.put("timestamp", FieldValue.serverTimestamp());
        return log;
    }

    private static String friendly(Exception e) {
        if (e instanceof IllegalStateException && e.getMessage() != null) return e.getMessage();
        if (e instanceof FirebaseFirestoreException) {
            switch (((FirebaseFirestoreException) e).getCode()) {
                case PERMISSION_DENIED:
                    return "Not allowed. The list may be finished, or check your Firestore rules.";
                case UNAVAILABLE:
                    return "No internet connection. This action needs internet.";
                default:
                    break;
            }
        }
        return "Something went wrong. Please try again.";
    }
}
