package com.group5.tindaone.util;

import android.text.TextUtils;
import android.text.format.DateUtils;

import com.google.firebase.firestore.DocumentSnapshot;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/** Turns an activityLogs document into plain text for the dashboard and the log screen. */
public final class LogFormat {

    private LogFormat() { }

    /** e.g. "Maria changed stock" */
    public static String title(DocumentSnapshot d) {
        String who = d.getString("userName");
        if (who == null || who.trim().isEmpty()) who = "Someone";
        return who + " " + verb(d.getString("action"));
    }

    /** e.g. "Lucky Me Pancit Canton: 24 → 18 · 5 min. ago" */
    public static String detail(DocumentSnapshot d) {
        List<String> parts = new ArrayList<>();
        String product = d.getString("productName");
        if (product != null && !product.isEmpty()) {
            String field = d.getString("field");
            Object oldV = d.get("oldValue");
            Object newV = d.get("newValue");
            if (("stock".equals(field) || "price".equals(field)) && oldV != null && newV != null) {
                parts.add(product + ": " + oldV + " \u2192 " + newV);
            } else {
                parts.add(product);
            }
        }
        Date when = d.getDate("timestamp");   // null while the server time is still pending
        parts.add(when == null ? "just now"
                : DateUtils.getRelativeTimeSpanString(when.getTime(),
                System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString());
        return TextUtils.join(" \u00B7 ", parts);
    }

    private static String verb(String action) {
        if (action == null) return "made a change";
        switch (action) {
            case "stock_update": return "changed stock";
            case "price_update": return "changed a price";
            case "product_added": return "added a product";
            case "product_updated": return "edited a product";
            case "product_removed":
            case "product_deleted": return "removed a product";
            case "product_approved": return "approved a request";
            case "barcode_generated": return "generated a barcode";
            case "user_deactivated": return "deactivated an account";
            case "user_reactivated": return "reactivated an account";
            default: return action.replace('_', ' ');
        }
    }
}