package com.group5.tindaone.ui.products;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.widget.EditText;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.content.FileProvider;
import androidx.print.PrintHelper;

import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.group5.tindaone.R;
import com.group5.tindaone.data.AuthRepository;
import com.group5.tindaone.data.CatalogRepository;
import com.group5.tindaone.data.RepoCallback;
import com.group5.tindaone.databinding.ActivityAddProductBinding;
import com.group5.tindaone.model.AppUser;
import com.group5.tindaone.model.Product;
import com.group5.tindaone.ui.scanner.BarcodeAnalyzer;
import com.group5.tindaone.ui.scanner.ScannerActivity;
import com.group5.tindaone.util.BarcodeUtils;
import com.group5.tindaone.util.ImageUtils;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Single form for both Admin ("Add Product") and Tindera ("Request Product").
 *
 *  Admin  : saves straight to products/{barcode}.
 *  Tindera: saves a pending doc in requests (Admin reviews & approves it).
 *
 * Pass EXTRA_BARCODE to prefill (and lock) the barcode, e.g. from the scanner.
 * Pass EXTRA_EDIT_BARCODE to edit an existing product.
 */
public class AddProductActivity extends AppCompatActivity {

    public static final String EXTRA_BARCODE = "barcode";
    public static final String EXTRA_EDIT_BARCODE = "edit_barcode";

    private ActivityAddProductBinding b;
    private final CatalogRepository repository = new CatalogRepository();

    private AppUser user;
    private boolean noBarcodeMode = false;
    private String generatedCode;     // set after "Generate Barcode"
    private String photoBase64;       // optional thumbnail
    private boolean saving = false;
    private String editBarcode;
    private Uri photoUri;             // where the camera saves the full-size photo

    private final ActivityResultLauncher<Intent> scanBarcodeLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() == RESULT_OK && result.getData() != null) {
                    String barcode = result.getData().getStringExtra(EXTRA_BARCODE);
                    if (barcode != null && !barcode.isEmpty()) {
                        b.etBarcode.setText(BarcodeAnalyzer.normalize(barcode));
                    }
                }
            });

    // Launchers are declared in this order because cameraPermission uses takePhoto.
    private final ActivityResultLauncher<String> pickImage = registerForActivityResult(
            new ActivityResultContracts.GetContent(), uri -> {
                if (uri == null) return;
                try {
                    setPhoto(ImageUtils.decodeScaled(getContentResolver(), uri, ImageUtils.THUMB_MAX_SIDE));
                } catch (IOException | RuntimeException e) {
                    Toast.makeText(this, "Could not read that image.", Toast.LENGTH_LONG).show();
                }
            });

    private final ActivityResultLauncher<Uri> takePhoto = registerForActivityResult(
            new ActivityResultContracts.TakePicture(), saved -> {
                if (!saved || photoUri == null) return;
                try {
                    setPhoto(ImageUtils.decodeScaled(getContentResolver(), photoUri, ImageUtils.THUMB_MAX_SIDE));
                } catch (IOException | RuntimeException e) {
                    Toast.makeText(this, "Could not read that photo.", Toast.LENGTH_LONG).show();
                }
            });

    private final ActivityResultLauncher<String> cameraPermission = registerForActivityResult(
            new ActivityResultContracts.RequestPermission(), granted -> {
                if (granted) {
                    photoUri = createPhotoUri();
                    if (photoUri != null) takePhoto.launch(photoUri);
                } else {
                    Toast.makeText(this, "Camera permission is needed to take a photo.", Toast.LENGTH_LONG).show();
                }
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        b = ActivityAddProductBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());

        b.btnBack.setOnClickListener(v -> finish());
        b.btnScanBarcode.setOnClickListener(v -> scanBarcode());
        b.btnGenerate.setOnClickListener(v -> generateBarcode());
        b.btnPrintLabel.setOnClickListener(v -> printLabel());
        b.btnSavePng.setOnClickListener(v -> saveLabelPng());

        b.btnTakePhoto.setOnClickListener(v -> launchCamera());
        b.btnChoosePhoto.setOnClickListener(v -> pickImage.launch("image/*"));

        b.etName.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                if (generatedCode != null && !generatedCode.isEmpty()) {
                    updateGeneratedBarcodeView();
                }
            }
            @Override public void afterTextChanged(Editable s) {}
        });

        b.toggleBarcode.addOnButtonCheckedListener((group, checkedId, isChecked) -> {
            if (isChecked) setNoBarcodeMode(checkedId == R.id.btnNoBarcode);
        });
        b.toggleBarcode.check(R.id.btnHasBarcode);

        editBarcode = getIntent().getStringExtra(EXTRA_EDIT_BARCODE);
        if (editBarcode != null && !editBarcode.isEmpty()) {
            b.tvTitle.setText("Edit Product");
            b.btnSave.setText("Update Product");
            b.etBarcode.setText(editBarcode);
            b.etBarcode.setEnabled(false);
            b.btnScanBarcode.setVisibility(View.GONE);
            b.toggleBarcode.setVisibility(View.GONE);
            loadProductForEdit(editBarcode);
        } else {
            String prefilled = getIntent().getStringExtra(EXTRA_BARCODE);
            if (prefilled != null && !prefilled.isEmpty()) {
                b.etBarcode.setText(prefilled);
                b.etBarcode.setEnabled(false);               // locked: it came from a scan
                b.btnScanBarcode.setVisibility(View.GONE);
                b.btnNoBarcode.setEnabled(false);
            }
        }

        b.btnSave.setOnClickListener(v -> save());

        new AuthRepository().loadCurrentUser(new AuthRepository.Callback<AppUser>() {
            @Override public void onSuccess(AppUser result) {
                user = result;
                boolean admin = user != null && user.isAdmin();
                if (editBarcode != null && !editBarcode.isEmpty()) {
                    if (admin) {
                        b.tvTitle.setText("Edit Product");
                        b.btnSave.setText("Update Product");
                    } else {
                        setupTinderaPriceChangeMode();
                    }
                } else {
                    b.tvTitle.setText(admin ? "Add Product" : "Request Product");
                    b.btnSave.setText(admin ? "Save Product" : "Send Request");
                }
                loadExistingCategories();
                setNoBarcodeMode(noBarcodeMode);
            }
            @Override public void onError(String message) {
                Toast.makeText(AddProductActivity.this, message, Toast.LENGTH_LONG).show();
            }
        });
    }

    private void setupTinderaPriceChangeMode() {
        b.tvTitle.setText("Request Price Change");
        b.btnSave.setText("Send Price-change Request");

        // Tinderas may only change the product price.
        b.etName.setEnabled(false);
        b.etCategory.setEnabled(false);
        b.etAmount.setEnabled(false);
        b.etUnit.setEnabled(false);
        b.etStock.setEnabled(false);
        b.etThreshold.setEnabled(false);
        b.btnTakePhoto.setEnabled(false);
        b.btnChoosePhoto.setEnabled(false);
    }

    private void loadExistingCategories() {
        List<String> categories = new ArrayList<>();
        categories.add("Beverages");
        categories.add("Snacks");
        categories.add("Canned Goods");
        categories.add("Condiments");
        categories.add("Personal Care");
        categories.add("Household");
        categories.add("Baking");
        categories.add("Frozen");

        FirebaseFirestore.getInstance().collection("products").get()
                .addOnSuccessListener(snapshot -> {
                    for (DocumentSnapshot doc : snapshot.getDocuments()) {
                        Product p = doc.toObject(Product.class);
                        if (p != null && p.getCategory() != null && !p.getCategory().trim().isEmpty()) {
                            String cat = p.getCategory().trim();
                            boolean found = false;
                            for (String c : categories) {
                                if (c.equalsIgnoreCase(cat)) {
                                    found = true;
                                    break;
                                }
                            }
                            if (!found) categories.add(cat);
                        }
                    }
                    Collections.sort(categories, String.CASE_INSENSITIVE_ORDER);
                    android.widget.ArrayAdapter<String> adapter = new android.widget.ArrayAdapter<>(
                            this, android.R.layout.simple_dropdown_item_1line, categories);
                    b.etCategory.setAdapter(adapter);
                });
    }

    private void loadProductForEdit(String barcode) {
        FirebaseFirestore.getInstance().collection("products").document(barcode).get()
                .addOnSuccessListener(snap -> {
                    Product p = snap.toObject(Product.class);
                    if (p != null) {
                        b.etName.setText(p.getName());
                        b.etCategory.setText(p.getCategory());
                        if (p.getAmount() > 0) {
                            b.etAmount.setText(p.getAmount() == (int) p.getAmount() ? String.valueOf((int) p.getAmount()) : String.valueOf(p.getAmount()));
                        }
                        b.etUnit.setText(p.getUnit());
                        b.etPrice.setText(String.valueOf(p.getPrice()));
                        b.etStock.setText(String.valueOf(p.getStock()));
                        b.etThreshold.setText(String.valueOf(p.getLowStockThreshold()));
                        if (p.getImageBase64() != null && !p.getImageBase64().isEmpty()) {
                            photoBase64 = p.getImageBase64();
                            Bitmap bmp = ImageUtils.fromBase64(photoBase64);
                            if (bmp != null) {
                                b.ivPhoto.setImageBitmap(bmp);
                                b.ivPhoto.setVisibility(View.VISIBLE);
                                b.tvNoPhoto.setVisibility(View.GONE);
                            }
                        }
                        if (p.getIsBarcodeGenerated()) {
                            setNoBarcodeMode(true);
                            generatedCode = p.getBarcode();
                            updateGeneratedBarcodeView();
                        }
                    }
                });
    }

    private void setNoBarcodeMode(boolean noBarcode) {
        noBarcodeMode = noBarcode;
        boolean admin = user != null && user.isAdmin();
        b.sectionHas.setVisibility(noBarcode ? View.GONE : View.VISIBLE);
        b.sectionNo.setVisibility(noBarcode ? View.VISIBLE : View.GONE);
        b.layoutGenerate.setVisibility(admin ? View.VISIBLE : View.GONE);
        b.tvNoInfo.setVisibility(admin ? View.GONE : View.VISIBLE);
    }

    // ------------------------------------------------------------- barcode

    private void scanBarcode() {
        Intent intent = new Intent(this, ScannerActivity.class);
        intent.putExtra(ScannerActivity.EXTRA_PICKER_MODE, true);
        scanBarcodeLauncher.launch(intent);
    }

    private void generateBarcode() {
        b.btnGenerate.setEnabled(false);
        repository.generateBarcode(new RepoCallback<String>() {
            @Override public void onSuccess(String code) {
                generatedCode = code;
                b.btnGenerate.setEnabled(true);
                updateGeneratedBarcodeView();
            }

            @Override public void onError(String message) {
                b.btnGenerate.setEnabled(true);
                showError(message);
            }
        });
    }

    private void updateGeneratedBarcodeView() {
        if (generatedCode == null || generatedCode.isEmpty()) return;
        String name = text(b.etName).isEmpty() ? "Product Name" : text(b.etName);
        try {
            Bitmap label = BarcodeUtils.buildLabel(name, generatedCode);
            if (label != null) {
                b.tvBarcodeProductName.setText(name);
                b.tvBarcodeProductName.setVisibility(View.VISIBLE);
                b.ivBarcode.setImageBitmap(label);
                b.ivBarcode.setVisibility(View.VISIBLE);
                b.tvBarcodeNumber.setText(generatedCode);
                b.tvBarcodeNumber.setVisibility(View.VISIBLE);
                b.layoutLabelActions.setVisibility(View.VISIBLE);
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private void printLabel() {
        if (generatedCode == null || generatedCode.isEmpty()) return;
        try {
            Bitmap label = BarcodeUtils.buildLabel(text(b.etName), generatedCode);
            PrintHelper helper = new PrintHelper(this);
            helper.setScaleMode(PrintHelper.SCALE_MODE_FIT);
            helper.printBitmap("TindaOne-" + generatedCode, label);
        } catch (Exception e) {
            showError("Could not prepare the barcode for printing.");
        }
    }

    private void saveLabelPng() {
        if (generatedCode == null || generatedCode.isEmpty()) return;
        try {
            Bitmap label = BarcodeUtils.buildLabel(text(b.etName), generatedCode);
            boolean ok = BarcodeUtils.savePng(this, label, "TindaOne-" + generatedCode);
            Toast.makeText(this, ok ? "Saved barcode image to Pictures/TindaOne"
                            : "Could not save the barcode image.",
                    Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            showError("Could not save the image.");
        }
    }

    // --------------------------------------------------------------- photo

    private void launchCamera() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && ContextCompat.checkSelfPermission(
                this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            cameraPermission.launch(Manifest.permission.CAMERA);
            return;
        }
        photoUri = createPhotoUri();
        if (photoUri != null) takePhoto.launch(photoUri);
    }

    private Uri createPhotoUri() {
        try {
            File dir = new File(getCacheDir(), "photos");
            if (!dir.exists() && !dir.mkdirs()) return null;
            File file = File.createTempFile("photo_", ".jpg", dir);
            return FileProvider.getUriForFile(this, getPackageName() + ".fileprovider", file);
        } catch (IOException | IllegalArgumentException e) {
            Toast.makeText(this, "Could not open camera photo file.", Toast.LENGTH_SHORT).show();
            return null;
        }
    }

    private void setPhoto(Bitmap bitmap) {
        if (bitmap == null) {
            photoBase64 = null;
            b.ivPhoto.setImageBitmap(null);
            b.ivPhoto.setVisibility(View.GONE);
            b.tvNoPhoto.setVisibility(View.VISIBLE);
            return;
        }
        photoBase64 = ImageUtils.toBase64(bitmap);
        b.ivPhoto.setImageBitmap(bitmap);
        b.ivPhoto.setVisibility(View.VISIBLE);
        b.tvNoPhoto.setVisibility(View.GONE);
    }

    // ---------------------------------------------------------------- save

    private void save() {
        if (user == null || saving) return;

        b.tilName.setError(null);
        b.tilPrice.setError(null);
        b.tilBarcode.setError(null);

        String name = text(b.etName);
        if (name.isEmpty()) {
            b.tilName.setError("Enter the product name");
            return;
        }

        double price;
        try {
            price = Double.parseDouble(text(b.etPrice));
            if (price < 0) throw new NumberFormatException();
        } catch (NumberFormatException e) {
            b.tilPrice.setError("Enter a valid price, e.g. 15.50");
            return;
        }

        double amount = parseDouble(text(b.etAmount), 0.0);
        int stock = parseInt(text(b.etStock), 0);
        int threshold = parseInt(text(b.etThreshold), 5);
        String unit = text(b.etUnit).isEmpty() ? "g" : text(b.etUnit);

        String barcode;
        if (editBarcode != null && !editBarcode.isEmpty()) {
            barcode = editBarcode;
        } else if (!noBarcodeMode) {
            barcode = BarcodeAnalyzer.normalize(text(b.etBarcode));
            if (!barcode.matches("[A-Za-z0-9-]{4,}")) {
                b.tilBarcode.setError("Scan or type the barcode (letters, numbers, dash)");
                return;
            }
        } else if (user.isAdmin()) {
            if (generatedCode == null || generatedCode.isEmpty()) {
                showError("Tap \"Generate Barcode\" first.");
                return;
            }
            barcode = generatedCode;
        } else {
            barcode = "";   // the Admin will generate one when approving
        }

        Product product = new Product();
        product.setBarcode(barcode);
        product.setName(name);
        product.setCategory(text(b.etCategory));
        product.setAmount(amount);
        product.setUnit(unit);
        product.setPrice(price);
        product.setStock(stock);
        product.setLowStockThreshold(threshold);
        product.setIsBarcodeGenerated(noBarcodeMode);
        product.setImageBase64(photoBase64);

        saving = true;
        b.btnSave.setEnabled(false);

        final String savedBarcode = barcode;
        if (editBarcode != null && !editBarcode.isEmpty()) {
            if (user.isAdmin()) {
                repository.updateProduct(product, user, new RepoCallback<Void>() {
                    @Override public void onSuccess(Void result) {
                        Toast.makeText(AddProductActivity.this,
                                "Product Updated", Toast.LENGTH_SHORT).show();
                        finishWithResult(editBarcode);
                    }
                    @Override public void onError(String message) {
                        saving = false;
                        b.btnSave.setEnabled(true);
                        showError(message);
                    }
                });
            } else {
                repository.submitPriceChangeRequest(
                        editBarcode,
                        price,
                        user,
                        new RepoCallback<Void>() {
                            @Override public void onSuccess(Void result) {
                                Toast.makeText(AddProductActivity.this,
                                        "Price-change request submitted for approval.",
                                        Toast.LENGTH_LONG).show();
                                finishWithResult(editBarcode);
                            }
                            @Override public void onError(String message) {
                                saving = false;
                                b.btnSave.setEnabled(true);
                                showError(message);
                            }
                        });
            }
        } else if (user.isAdmin()) {
            repository.createProduct(product, user, new RepoCallback<Product>() {
                @Override public void onSuccess(Product result) {
                    Toast.makeText(AddProductActivity.this, "Product Saved", Toast.LENGTH_SHORT).show();
                    finishWithResult(savedBarcode);
                }
                @Override public void onError(String message) {
                    saving = false;
                    b.btnSave.setEnabled(true);
                    showError(message);
                }
            });
        } else {
            repository.submitRequest(product, user, new RepoCallback<Void>() {
                @Override public void onSuccess(Void result) {
                    Toast.makeText(AddProductActivity.this,
                            "Request submitted! The Admin will review it.",
                            Toast.LENGTH_LONG).show();
                    finishWithResult(savedBarcode);
                }
                @Override public void onError(String message) {
                    saving = false;
                    b.btnSave.setEnabled(true);
                    showError(message);
                }
            });
        }
    }

    private void finishWithResult(String barcode) {
        setResult(RESULT_OK, new Intent().putExtra(EXTRA_BARCODE, barcode));
        finish();
    }

    private static String text(EditText et) {
        return et == null ? "" : et.getText().toString().trim();
    }

    private static double parseDouble(String s, double fallback) {
        try {
            return Double.parseDouble(s);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static int parseInt(String s, int fallback) {
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private void showError(String message) {
        new AlertDialog.Builder(this)
                .setTitle("Could not save")
                .setMessage(message)
                .setPositiveButton("OK", null)
                .show();
    }
}
