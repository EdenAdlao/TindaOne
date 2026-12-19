package com.group5.tindaone.model;

import com.google.firebase.firestore.DocumentId;
import com.google.firebase.firestore.Exclude;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * restockLists/{listId}
 * The items live in the subcollection restockLists/{listId}/items/{barcode}.
 */
public class RestockList {
    @DocumentId
    private String id = "";
    private String dateKey = "";       // "2026-12-19"
    private long seq;                  // 1, 2, 3 ... within that day
    private String status = "open";    // "open" or "done"
    private String createdBy = "";
    private String createdByName = "";
    private Date createdAt;
    private Date completedAt;
    private int itemCount;
    private int boughtCount;
    // Lets the Low stock tab show "already on an open list" without reading every items subcollection.
    private List<String> barcodes = new ArrayList<>();

    public RestockList() { }

    public String getId() { return id != null ? id : ""; }
    public void setId(String id) { this.id = id; }

    public String getDateKey() { return dateKey; }
    public void setDateKey(String dateKey) { this.dateKey = dateKey; }

    public long getSeq() { return seq; }
    public void setSeq(long seq) { this.seq = seq; }

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }

    public String getCreatedBy() { return createdBy; }
    public void setCreatedBy(String createdBy) { this.createdBy = createdBy; }

    public String getCreatedByName() { return createdByName; }
    public void setCreatedByName(String createdByName) { this.createdByName = createdByName; }

    public Date getCreatedAt() { return createdAt; }
    public void setCreatedAt(Date createdAt) { this.createdAt = createdAt; }

    public Date getCompletedAt() { return completedAt; }
    public void setCompletedAt(Date completedAt) { this.completedAt = completedAt; }

    public int getItemCount() { return itemCount; }
    public void setItemCount(int itemCount) { this.itemCount = itemCount; }

    public int getBoughtCount() { return boughtCount; }
    public void setBoughtCount(int boughtCount) { this.boughtCount = boughtCount; }

    public List<String> getBarcodes() { return barcodes; }
    public void setBarcodes(List<String> barcodes) { this.barcodes = barcodes; }

    @Exclude
    public boolean isDone() { return "done".equals(status); }

    /** e.g. "Dec 19, 2026 · List 2" */
    public String displayName() { return nameOf(dateKey, seq); }

    public static String nameOf(String dateKey, long seq) {
        try {
            Date d = new SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(dateKey);
            return new SimpleDateFormat("MMM dd, yyyy", Locale.getDefault()).format(d) + " \u00B7 List " + seq;
        } catch (ParseException | NullPointerException e) {
            return "List " + seq;
        }
    }
}
