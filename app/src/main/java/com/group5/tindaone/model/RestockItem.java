package com.group5.tindaone.model;

import com.google.firebase.firestore.Exclude;

import java.util.Date;

/** restockLists/{listId}/items/{barcode}. qtyToBuy is a snapshot made when the list was created. */
public class RestockItem {
    private String barcode = "";
    private String name = "";
    private String category = "";
    private int qtyToBuy = 1;
    private boolean bought;
    private int boughtQty;
    private String boughtBy = "";
    private Date boughtAt;

    public RestockItem() { }

    public String getBarcode() { return barcode; }
    public void setBarcode(String barcode) { this.barcode = barcode; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    @Exclude
    public String getProductName() { return name; }

    public String getCategory() { return category; }
    public void setCategory(String category) { this.category = category; }

    public int getQtyToBuy() { return qtyToBuy; }
    public void setQtyToBuy(int qtyToBuy) { this.qtyToBuy = qtyToBuy; }

    public boolean getBought() { return bought; }
    public void setBought(boolean bought) { this.bought = bought; }

    @Exclude
    public boolean isBought() { return bought; }

    public int getBoughtQty() { return boughtQty; }
    public void setBoughtQty(int boughtQty) { this.boughtQty = boughtQty; }

    public String getBoughtBy() { return boughtBy; }
    public void setBoughtBy(String boughtBy) { this.boughtBy = boughtBy; }

    public Date getBoughtAt() { return boughtAt; }
    public void setBoughtAt(Date boughtAt) { this.boughtAt = boughtAt; }

    @Exclude
    public int getCurrentStock() { return 0; }

    @Exclude
    public int getSuggestedQty() { return qtyToBuy; }

    @Exclude
    public int getLowStockThreshold() { return 0; }
}