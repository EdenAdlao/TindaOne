package com.group5.tindaone.model;

import com.google.firebase.firestore.DocumentId;
import com.google.firebase.firestore.Exclude;

/** replenishment/{barcode} */
public class RestockItem {
    @DocumentId
    private String barcode = "";
    private String productName = "";
    private int currentStock;
    private int lowStockThreshold;
    private int suggestedQty;
    private String status = "pending";   // "pending" or "bought"

    public RestockItem() { }

    public String getBarcode() { return barcode; }
    public void setBarcode(String barcode) { this.barcode = barcode; }

    public String getProductName() { return productName; }
    public void setProductName(String productName) { this.productName = productName; }

    public int getCurrentStock() { return currentStock; }
    public void setCurrentStock(int currentStock) { this.currentStock = currentStock; }

    public int getLowStockThreshold() { return lowStockThreshold; }
    public void setLowStockThreshold(int lowStockThreshold) { this.lowStockThreshold = lowStockThreshold; }

    public int getSuggestedQty() { return suggestedQty; }
    public void setSuggestedQty(int suggestedQty) { this.suggestedQty = suggestedQty; }

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }

    @Exclude
    public boolean isBought() { return "bought".equals(status); }
}