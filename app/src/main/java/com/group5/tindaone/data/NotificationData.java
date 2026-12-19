package com.group5.tindaone.data;

import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.Transaction;
import com.google.firebase.firestore.WriteBatch;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/** Builds notification documents. Each role reads its own collection. */
public final class NotificationData {

    public static final String ADMIN = "adminNotifications";
    public static final String TINDERA = "tinderaNotifications";

    private NotificationData() { }

    public static DocumentReference ref(String collection) {
        return FirebaseFirestore.getInstance().collection(collection).document();
    }

    public static Map<String, Object> make(String type, String title, String message,
                                           String barcode, String createdBy) {
        Map<String, Object> m = new HashMap<>();
        m.put("type", type);
        m.put("title", title);
        m.put("message", message);
        m.put("barcode", barcode);
        m.put("createdBy", createdBy);
        m.put("createdAt", FieldValue.serverTimestamp());
        return m;
    }

    /** If Admin did it, notify Tinderas. If Tindera did it, notify Admin. */
    public static String targetFor(boolean isAdmin) {
        return isAdmin ? TINDERA : ADMIN;
    }

    public static void post(Transaction tx, boolean isAdmin, String type, String title, String message, String barcode, String createdBy) {
        tx.set(ref(targetFor(isAdmin)), make(type, title, message, barcode, createdBy));
    }

    public static void post(WriteBatch batch, boolean isAdmin, String type, String title, String message, String barcode, String createdBy) {
        batch.set(ref(targetFor(isAdmin)), make(type, title, message, barcode, createdBy));
    }

    public static void post(boolean isAdmin, String type, String title, String message, String barcode, String createdBy) {
        FirebaseFirestore.getInstance().collection(targetFor(isAdmin))
                .add(make(type, title, message, barcode, createdBy));
    }

    /** Same alert for both Admin and Tindera (used for low / out of stock). */
    public static void notifyBoth(Transaction tx, String type, String title, String message,
                                  String barcode, String createdBy) {
        tx.set(ref(ADMIN), make(type, title, message, barcode, createdBy));
        tx.set(ref(TINDERA), make(type, title, message, barcode, createdBy));
    }

    public static String peso(double value) {
        return String.format(Locale.US, "\u20B1%.2f", value);
    }
}
