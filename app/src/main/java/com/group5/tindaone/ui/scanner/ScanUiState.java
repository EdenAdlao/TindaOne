package com.group5.tindaone.ui.scanner;

import com.group5.tindaone.model.Product;

/** What the scanner screen should currently show. */
public class ScanUiState {

    public enum Type { SCANNING, LOADING, FOUND, NOT_FOUND, ERROR }

    public final Type type;
    public final Product product;   // only for FOUND
    public final String barcode;    // only for NOT_FOUND
    public final String message;    // only for ERROR

    private ScanUiState(Type type, Product product, String barcode, String message) {
        this.type = type;
        this.product = product;
        this.barcode = barcode;
        this.message = message;
    }

    public static ScanUiState scanning() { return new ScanUiState(Type.SCANNING, null, null, null); }
    public static ScanUiState loading() { return new ScanUiState(Type.LOADING, null, null, null); }
    public static ScanUiState found(Product p) { return new ScanUiState(Type.FOUND, p, null, null); }
    public static ScanUiState notFound(String barcode) { return new ScanUiState(Type.NOT_FOUND, null, barcode, null); }
    public static ScanUiState error(String message) { return new ScanUiState(Type.ERROR, null, null, message); }
}
