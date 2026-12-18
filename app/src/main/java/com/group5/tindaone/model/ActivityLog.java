package com.group5.tindaone.model;

import com.google.firebase.firestore.ServerTimestamp;
import java.util.Date;

public class ActivityLog {
    private String id = "";
    private String userId = "";
    private String userName = "";
    private String action = "";
    private String productName = "";
    private Date timestamp;

    public ActivityLog() { }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }

    public String getUserId() { return userId; }
    public void setUserId(String userId) { this.userId = userId; }

    public String getUserName() { return userName; }
    public void setUserName(String userName) { this.userName = userName; }

    public String getAction() { return action; }
    public void setAction(String action) { this.action = action; }

    public String getProductName() { return productName; }
    public void setProductName(String productName) { this.productName = productName; }

    @ServerTimestamp
    public Date getTimestamp() { return timestamp; }
    public void setTimestamp(Date timestamp) { this.timestamp = timestamp; }
}
