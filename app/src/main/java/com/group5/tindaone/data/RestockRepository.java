package com.group5.tindaone.data;

import android.util.Log;

import com.google.firebase.firestore.CollectionReference;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.FirebaseFirestoreException;
import com.google.firebase.firestore.SetOptions;
import com.google.firebase.firestore.WriteBatch;
import com.group5.tindaone.model.AppUser;
import com.group5.tindaone.model.Product;
import com.group5.tindaone.model.RestockItem;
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

    private static final String TAG = "RestockRepository";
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

    // ------------------------------------------------------ finish list with batch stock update (ALL READS FIRST)

    public void finishListWithStockUpdate(String listId, String listName, List<RestockItem> items, AppUser user, RepoCallback<Void> callback) {
        DocumentReference listRef = lists().document(listId);
        DocumentReference logRef = db.collection("activityLogs").document();

        db.runTransaction(transaction -> {
                    // 1. ALL READS FIRST (Firestore requirement: all reads before writes)
                    Map<String, DocumentSnapshot> productSnaps = new HashMap<>();
                    for (RestockItem item : items) {
                        DocumentReference prodRef = db.collection("products").document(item.getBarcode());
                        productSnaps.put(item.getBarcode(), transaction.get(prodRef));
                    }

                    // 2. ALL WRITES AFTER
                    int boughtCount = 0;
                    for (RestockItem item : items) {
                        DocumentReference itemRef = listRef.collection("items").document(item.getBarcode());
                        DocumentReference prodRef = db.collection("products").document(item.getBarcode());
                        int qty = item.getQtyToBuy();
                        boolean isBought = item.getBought();

                        Map<String, Object> itemUpdate = new HashMap<>();
                        itemUpdate.put("bought", isBought);
                        itemUpdate.put("boughtQty", isBought ? qty : 0);
                        itemUpdate.put("qtyToBuy", qty);
                        transaction.set(itemRef, itemUpdate, SetOptions.merge());

                        if (isBought) boughtCount++;

                        DocumentSnapshot prodSnap = productSnaps.get(item.getBarcode());
                        Product product = (prodSnap != null && prodSnap.exists())
                                ? prodSnap.toObject(Product.class) : null;
                        if (product == null) continue;

                        if (isBought) {
                            int oldStock = product.getStock();
                            int newStock = oldStock + qty;

                            Map<String, Object> prodUpdate = new HashMap<>();
                            prodUpdate.put("stock", newStock);
                            prodUpdate.put("isLowStock", newStock <= product.getLowStockThreshold());
                            prodUpdate.put("isManuallyRestocked", false);   // the item leaves the Low stock tab
                            prodUpdate.put("updatedAt", FieldValue.serverTimestamp());
                            prodUpdate.put("updatedBy", user.getUid());
                            transaction.update(prodRef, prodUpdate);

                            // every stock change is logged
                            Map<String, Object> stockLog = log(user, "stock_update", product.getName(),
                                    "stock", oldStock, newStock);
                            stockLog.put("barcode", item.getBarcode());
                            transaction.set(db.collection("activityLogs").document(), stockLog);
                        } else if (product.getIsManuallyRestocked()) {
                            Map<String, Object> prodUpdate = new HashMap<>();
                            prodUpdate.put("isManuallyRestocked", false);
                            prodUpdate.put("updatedAt", FieldValue.serverTimestamp());
                            prodUpdate.put("updatedBy", user.getUid());
                            transaction.update(prodRef, prodUpdate);
                        }
                    }

                    Map<String, Object> listUpdate = new HashMap<>();
                    listUpdate.put("status", "done");
                    listUpdate.put("boughtCount", boughtCount);
                    listUpdate.put("completedAt", FieldValue.serverTimestamp());
                    listUpdate.put("finishedBy", user.getUid());
                    transaction.update(listRef, listUpdate);

                    transaction.set(logRef, log(user, "list_finished", listName, "list", "open", "done"));

                    if (boughtCount > 0) {
                        // Tinderas are told what was restocked
                        transaction.set(NotificationData.ref(NotificationData.TINDERA), NotificationData.make(
                                "restocked", "Items Restocked",
                                user.getName() + " restocked " + boughtCount
                                        + (boughtCount == 1 ? " item" : " items")
                                        + " from '" + listName + "'.",
                                null, user.getUid()));
                        // and the Admin is told when a Tindera finished the list
                        if (!user.isAdmin()) {
                            NotificationData.post(transaction, false, "list_finished", "Restock List Finished",
                                    user.getName() + " finished restock list '" + listName + "'", null, user.getUid());
                        }
                    } else {
                        NotificationData.post(transaction, user.isAdmin(), "list_finished", "Restock List Finished",
                                user.getName() + " finished restock list '" + listName + "'", null, user.getUid());
                    }
                    return null;
                })
                .addOnSuccessListener(v -> callback.onSuccess(null))
                .addOnFailureListener(e -> callback.onError(friendly(e)));
    }

    // ------------------------------------------------------ finish / delete

    public void submitRestockFinishRequest(String listId, String listName, List<RestockItem> items, AppUser tindera, RepoCallback<Void> callback) {
        Map<String, Object> productData = new HashMap<>();
        productData.put("listId", listId);
        productData.put("listName", listName);
        productData.put("requestType", "restock_finish");

        List<Map<String, Object>> serializedItems = new ArrayList<>();
        for (RestockItem item : items) {
            Map<String, Object> im = new HashMap<>();
            im.put("barcode", item.getBarcode());
            im.put("name", item.getName());
            im.put("category", item.getCategory());
            im.put("qtyToBuy", item.getQtyToBuy());
            im.put("bought", item.getBought());
            im.put("boughtQty", item.getBoughtQty());
            serializedItems.add(im);
        }
        productData.put("items", serializedItems);

        Map<String, Object> request = new HashMap<>();
        request.put("type", "restock_finish");
        request.put("requestedBy", tindera.getUid());
        request.put("requestedByName", tindera.getName());
        request.put("productData", productData);
        request.put("status", "pending");
        request.put("createdAt", FieldValue.serverTimestamp());

        DocumentReference requestRef = db.collection("requests").document();
        DocumentReference logRef = db.collection("activityLogs").document();

        Map<String, Object> log = new HashMap<>();
        log.put("userId", tindera.getUid());
        log.put("userName", tindera.getName());
        log.put("action", "restock_finish_request");
        log.put("productName", listName);
        log.put("field", "request");
        log.put("oldValue", null);
        log.put("newValue", "pending");
        log.put("timestamp", FieldValue.serverTimestamp());

        WriteBatch batch = db.batch();
        batch.set(requestRef, request);
        batch.set(logRef, log);
        NotificationData.post(batch, false, "restock_finish_request", "Restock Finish Request",
                tindera.getName() + " requested confirmation to finish restock list '" + listName + "'.",
                null, tindera.getUid());

        batch.commit()
                .addOnSuccessListener(v -> callback.onSuccess(null))
                .addOnFailureListener(e -> callback.onError(friendly(e)));
    }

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
        NotificationData.post(batch, user.isAdmin(), "list_finished", "Restock List Finished",
                user.getName() + " finished restock list '" + listName + "'", null, user.getUid());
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
                    NotificationData.post(batch, user.isAdmin(), "list_deleted", "Restock List Deleted",
                            user.getName() + " deleted restock list '" + listName + "'", null, user.getUid());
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
        Log.e(TAG, "Restock transaction failed", e);
        if (e instanceof IllegalStateException && e.getMessage() != null) return e.getMessage();
        if (e instanceof FirebaseFirestoreException) {
            FirebaseFirestoreException fe = (FirebaseFirestoreException) e;
            return "Firestore (" + fe.getCode() + "): " + fe.getMessage();
        }
        return e.getMessage() != null ? e.getMessage() : "Something went wrong. Please try again.";
    }
}
