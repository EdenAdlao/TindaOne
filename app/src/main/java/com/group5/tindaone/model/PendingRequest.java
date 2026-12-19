package com.group5.tindaone.model;

import java.util.Map;

public class PendingRequest {

    private String id = "";
    private String type = "";
    private String requestedBy = "";
    private String requestedByName = "";
    private Map<String, Object> productData;
    private String status = "";

    public PendingRequest() {
        // Required empty constructor for Firestore
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getType() {
        return type;
    }

    public void setType(String type) {
        this.type = type;
    }

    public String getRequestedBy() {
        return requestedBy;
    }

    public void setRequestedBy(String requestedBy) {
        this.requestedBy = requestedBy;
    }

    public String getRequestedByName() {
        return requestedByName;
    }

    public void setRequestedByName(String requestedByName) {
        this.requestedByName = requestedByName;
    }

    public Map<String, Object> getProductData() {
        return productData;
    }

    public void setProductData(Map<String, Object> productData) {
        this.productData = productData;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }


}