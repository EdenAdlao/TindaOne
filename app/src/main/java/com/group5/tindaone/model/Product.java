package com.group5.tindaone.model;

import com.google.firebase.firestore.PropertyName;
import com.google.firebase.firestore.ServerTimestamp;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/**
 * products/{barcode}
 * The @PropertyName annotations are required: without them Firestore would save
 * the boolean "isLowStock" as "lowStock", which breaks queries and security rules.
 * Firestore needs the public no-argument constructor and public getters/setters.
 */
public class Product {
    private String barcode = "";
    private List<String> altBarcodes = new ArrayList<>();
    private String name = "";
    private String category = "";
    private double amount;
    private String unit = "pc";
    private double price;
    private int stock;
    private int lowStockThreshold;
    private boolean isLowStock;
    private boolean isManuallyRestocked;
    private boolean isActive = true;
    private boolean isBarcodeGenerated;
    private Date updatedAt;
    private String updatedBy = "";
    private String imageBase64 = "";   // small JPEG thumbnail, Base64 text

    public Product() { }

    public String getBarcode() { return barcode; }
    public void setBarcode(String barcode) { this.barcode = barcode; }

    public List<String> getAltBarcodes() { return altBarcodes; }
    public void setAltBarcodes(List<String> altBarcodes) { this.altBarcodes = altBarcodes; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public String getCategory() { return category; }
    public void setCategory(String category) { this.category = category; }

    public double getAmount() { return amount; }
    public void setAmount(double amount) { this.amount = amount; }

    public String getUnit() { return unit; }
    public void setUnit(String unit) { this.unit = unit; }

    public double getPrice() { return price; }
    public void setPrice(double price) { this.price = price; }

    public int getStock() { return stock; }
    public void setStock(int stock) { this.stock = stock; }

    public int getLowStockThreshold() { return lowStockThreshold; }
    public void setLowStockThreshold(int lowStockThreshold) { this.lowStockThreshold = lowStockThreshold; }

    @PropertyName("isLowStock")
    public boolean getIsLowStock() { return isLowStock; }
    @PropertyName("isLowStock")
    public void setIsLowStock(boolean lowStock) { this.isLowStock = lowStock; }

    @PropertyName("isManuallyRestocked")
    public boolean getIsManuallyRestocked() { return isManuallyRestocked; }
    @PropertyName("isManuallyRestocked")
    public void setIsManuallyRestocked(boolean manuallyRestocked) { this.isManuallyRestocked = manuallyRestocked; }

    @PropertyName("isActive")
    public boolean getIsActive() { return isActive; }
    @PropertyName("isActive")
    public void setIsActive(boolean active) { this.isActive = active; }

    @PropertyName("isBarcodeGenerated")
    public boolean getIsBarcodeGenerated() { return isBarcodeGenerated; }
    @PropertyName("isBarcodeGenerated")
    public void setIsBarcodeGenerated(boolean generated) { this.isBarcodeGenerated = generated; }

    @ServerTimestamp
    public Date getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Date updatedAt) { this.updatedAt = updatedAt; }

    public String getUpdatedBy() { return updatedBy; }
    public void setUpdatedBy(String updatedBy) { this.updatedBy = updatedBy; }

    public String getImageBase64() { return imageBase64; }
    public void setImageBase64(String imageBase64) { this.imageBase64 = imageBase64; }
}
