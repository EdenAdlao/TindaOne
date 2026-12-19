package com.group5.tindaone.model;

public class Notification {
    private String id;
    private String type; // product_approved, price_changed, restocked, low_stock, new_request, general_request
    private String title;
    private String message;
    private long timestamp;
    private boolean isRead;
    private String targetRole; // "Tindera" or "Admin"

    public Notification() {}

    public Notification(String id, String type, String title, String message, long timestamp, boolean isRead, String targetRole) {
        this.id = id;
        this.type = type;
        this.title = title;
        this.message = message;
        this.timestamp = timestamp;
        this.isRead = isRead;
        this.targetRole = targetRole;
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }

    public String getType() { return type; }
    public void setType(String type) { this.type = type; }

    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }

    public String getMessage() { return message; }
    public void setMessage(String message) { this.message = message; }

    public long getTimestamp() { return timestamp; }
    public void setTimestamp(long timestamp) { this.timestamp = timestamp; }

    public boolean isRead() { return isRead; }
    public void setRead(boolean read) { isRead = read; }

    public String getTargetRole() { return targetRole; }
    public void setTargetRole(String targetRole) { this.targetRole = targetRole; }
}
