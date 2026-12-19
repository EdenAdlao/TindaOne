package com.group5.tindaone.ui.products;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.widget.EditText;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.content.FileProvider;
import androidx.print.PrintHelper;

import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.group5.tindaone.data.AuthRepository;
import com.group5.tindaone.databinding.ActivityAddProductBinding;
import com.google.mlkit.vision.barcode.common.Barcode;
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions;
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning;
import com.google.zxing.WriterException;
import com.group5.tindaone.model.AppUser;
import com.group5.tindaone.ui.scanner.BarcodeAnalyzer;
import com.group5.tindaone.util.BarcodeUtils;
import com.group5.tindaone.data.CatalogRepository;
import com.group5.tindaone.util.ImageUtils;
import com.group5.tindaone.model.Product;
import com.group5.tindaone.R;
import com.group5.tindaone.data.RepoCallback;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * One form for both roles.
 *  Admin  : saves straight to products/{barcode}.
 *  Tindera: sends a request for the Admin to review.
 * Pass EXTRA_BARCODE to prefill (and lock) the barcode, e.g. from the scanner.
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
                    Toast.makeText(this, "Could not read the photo.", Toast.LENGTH_LONG).show();
                }
            });

    private final ActivityResultLauncher<String> cameraPermission = registerForActivityResult(
            new ActivityResultContracts.RequestPermission(), granted -> {
                if (granted) launchCamera();
                else Toast.makeText(this, "Camera permission is needed to take a photo.", Toast.LENGTH_LONG).show();
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        b = ActivityAddProductBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());

        b.btnBack.setOnClickListener(v -> finish());
        b.btnTakePhoto.setOnClickListener(v -> onTakePhoto());
        b.btnChoosePhoto.setOnClickListener(v -> pickImage.launch("image/*"));
        b.btnScanBarcode.setOnClickListener(v -> scanBarcode());
        b.btnGenerate.setOnClickListener(v -> generateBarcode());
        b.btnPrintLabel.setOnClickListener(v -> printLabel());
        b.btnSavePng.setOnClickListener(v -> savePng());
        b.btnSave.setOnClickListener(v -> save());
        b.btnSave.setEnabled(false);   // enabled once we know the role

        b.toggleBarcode.addOnButtonCheckedListener((group, checkedId, isChecked) -> {
            if (isChecked) setNoBarcodeMode(checkedId == R.id.btnNoBarcode);
        });
        b.toggleBarcode.check(R.id.btnHasBarcode);

        loadCategories();

        editBarcode = getIntent().getStringExtra(EXTRA_EDIT_BARCODE);
        if (editBarcode != null && !editBarcode.isEmpty()) {
            b.etCategory.setText(""); // clear or keep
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

        new AuthRepository().loadCurrentUser(new AuthRepository.Callback<AppUser>() {
            @Override public void onSuccess(AppUser result) {
                user = result;
                boolean admin = user.isAdmin();
                if (editBarcode != null && !editBarcode.isEmpty()) {
                    if (admin) {
                        b.tvTitle.setText("Edit product");
                        b.btnSave.setText("Update product");
                    } else {
                        setupTinderaPriceChangeMode();
                    }
                } else {
                    b.tvTitle.setText(admin ? "Add product" : "Request product");
                    b.btnSave.setText(admin ? "Save product" : "Send request");
                }

                b.btnSave.setEnabled(true);
                setNoBarcodeMode(noBarcodeMode);
            }
            @Override public void onError(String message) {
                showError(message);
            }
        });
    }

    private void loadCategories() {
        List<String> categories = new ArrayList<>();
        categories.add("Beverages");
        categories.add("Noodles");
        categories.add("Canned Goods");
        categories.add("Snacks");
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
                        b.etCategory.setText(p.getCategory(), false);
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
                            try {
                                b.ivBarcode.setImageBitmap(BarcodeUtils.encode(generatedCode, 600, 200));
                            } catch (WriterException ignored) {}
                            b.ivBarcode.setVisibility(View.VISIBLE);
                            b.tvBarcodeNumber.setText(generatedCode);
                            b.tvBarcodeNumber.setVisibility(View.VISIBLE);
                            b.layoutLabelActions.setVisibility(View.VISIBLE);
                            b.btnGenerate.setVisibility(View.GONE);
                        }
                    }
                });
    }

    private void setupTinderaPriceChangeMode() {
        b.tvTitle.setText("Request price change");
        b.btnSave.setText("Send price-change request");

        // Tinderas may only change the product price.
        b.etName.setEnabled(false);
        b.etCategory.setEnabled(false);
        b.etAmount.setEnabled(false);
        b.etUnit.setEnabled(false);
        b.etStock.setEnabled(false);
        b.etPrice.setEnabled(true);
        b.etThreshold.setEnabled(false);
        b.etBarcode.setEnabled(false);

        // Hide controls unrelated to a price-change request.
        b.btnTakePhoto.setVisibility(View.GONE);
        b.btnChoosePhoto.setVisibility(View.GONE);
        b.btnScanBarcode.setVisibility(View.GONE);
        b.toggleBarcode.setVisibility(View.GONE);
        b.btnGenerate.setVisibility(View.GONE);
        b.layoutLabelActions.setVisibility(View.GONE);
    }

    // ------------------------------------------------------------- barcode

    private void setNoBarcodeMode(boolean noBarcode) {
        noBarcodeMode = noBarcode;
        boolean admin = user != null && user.isAdmin();
        b.sectionHas.setVisibility(noBarcode ? View.GONE : View.VISIBLE);
        b.sectionNo.setVisibility(noBarcode ? View.VISIBLE : View.GONE);
        b.layoutGenerate.setVisibility(admin ? View.VISIBLE : View.GONE);
        b.tvNoInfo.setVisibility(admin ? View.GONE : View.VISIBLE);
    }

    private void scanBarcode() {
        GmsBarcodeScannerOptions options = new GmsBarcodeScannerOptions.Builder()
                .setBarcodeFormats(Barcode.FORMAT_EAN_13, Barcode.FORMAT_EAN_8,
                        Barcode.FORMAT_UPC_A, Barcode.FORMAT_UPC_E, Barcode.FORMAT_CODE_128)
                .build();
        GmsBarcodeScanning.getClient(this, options).startScan()
                .addOnSuccessListener(barcode -> {
                    String raw = barcode.getRawValue();
                    if (raw != null) b.etBarcode.setText(BarcodeAnalyzer.normalize(raw));
                })
                .addOnFailureListener(e -> Toast.makeText(this,
                        "Could not scan. You can type the barcode instead.", Toast.LENGTH_LONG).show());
    }

    private void generateBarcode() {
        b.btnGenerate.setEnabled(false);
        repository.generateBarcode(new RepoCallback<String>() {
            @Override public void onSuccess(String code) {
                generatedCode = code;
                try {
                    b.ivBarcode.setImageBitmap(BarcodeUtils.encode(code, 600, 200));
                } catch (WriterException e) {
                    showError("Could not draw the barcode.");
                    return;
                }
                b.ivBarcode.setVisibility(View.VISIBLE);
                b.tvBarcodeNumber.setText(code);
                b.tvBarcodeNumber.setVisibility(View.VISIBLE);
                b.layoutLabelActions.setVisibility(View.VISIBLE);
                b.btnGenerate.setVisibility(View.GONE);   // one number per product
            }
            @Override public void onError(String message) {
                b.btnGenerate.setEnabled(true);
                showError(message);
            }
        });
    }

    private void printLabel() {
        if (generatedCode == null) return;
        try {
            Bitmap label = BarcodeUtils.buildLabel(text(b.etName), generatedCode);
            PrintHelper helper = new PrintHelper(this);
            helper.setScaleMode(PrintHelper.SCALE_MODE_FIT);
            helper.printBitmap("TindaOne label " + generatedCode, label);
        } catch (WriterException e) {
            showError("Could not create the label.");
        }
    }

    private void savePng() {
        if (generatedCode == null) return;
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            Toast.makeText(this, "Saving a PNG needs Android 10 or newer. Use Print / save PDF instead.",
                    Toast.LENGTH_LONG).show();
            return;
        }
        try {
            Bitmap label = BarcodeUtils.buildLabel(text(b.etName), generatedCode);
            boolean ok = BarcodeUtils.savePng(this, label, "TindaOne-" + generatedCode);
            Toast.makeText(this, ok ? "Saved to Pictures/TindaOne" : "Could not save the image.",
                    Toast.LENGTH_LONG).show();
        } catch (WriterException e) {
            showError("Could not create the label.");
        }
    }

    // --------------------------------------------------------------- photo

    private void onTakePhoto() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
                == PackageManager.PERMISSION_GRANTED) {
            launchCamera();
        } else {
            cameraPermission.launch(Manifest.permission.CAMERA);
        }
    }

    /** Opens the camera and saves the FULL-size photo (not the tiny preview) to a temp file. */
    private void launchCamera() {
        try {
            File dir = new File(getCacheDir(), "photos");
            if (!dir.exists() && !dir.mkdirs()) throw new IOException("Cannot create folder");
            File file = new File(dir, "product_" + System.currentTimeMillis() + ".jpg");
            photoUri = FileProvider.getUriForFile(this, getPackageName() + ".fileprovider", file);
            takePhoto.launch(photoUri);
        } catch (IOException | RuntimeException e) {
            Toast.makeText(this, "Could not open the camera.", Toast.LENGTH_LONG).show();
        }
    }

    private void setPhoto(Bitmap bitmap) {
        Bitmap thumb = ImageUtils.scaleDown(bitmap, ImageUtils.THUMB_MAX_SIDE);
        photoBase64 = ImageUtils.toBase64(thumb);
        b.ivPhoto.setImageBitmap(thumb);
        b.ivPhoto.setVisibility(View.VISIBLE);
        b.tvNoPhoto.setVisibility(View.GONE);
    }

    // ---------------------------------------------------------------- save

    private void save() {
        if (user == null || saving) return;

        b.tilBarcode.setError(null);
        b.tilName.setError(null);
        b.tilPrice.setError(null);
        b.tvError.setVisibility(View.GONE);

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
            if (generatedCode == null) {
                showError("Tap \"Generate Barcode\" first.");
                return;
            }
            barcode = generatedCode;
        } else {
            barcode = "";   // the Admin will generate one when approving
        }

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
        String unit = text(b.etUnit).isEmpty() ? "pc" : text(b.etUnit);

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

        setSaving(true);
        final String savedBarcode = barcode;
        if (editBarcode != null && !editBarcode.isEmpty()) {

            if (user.isAdmin()) {
                // Admin can update the product directly.
                repository.updateProduct(product, user, new RepoCallback<Void>() {
                    @Override
                    public void onSuccess(Void result) {
                        Toast.makeText(AddProductActivity.this,
                                "Product updated", Toast.LENGTH_SHORT).show();
                        finishWithResult(editBarcode);
                    }

                    @Override
                    public void onError(String message) {
                        setSaving(false);
                        showError(message);
                    }
                });

            } else {
                // Tindera must request approval for a price change.
                repository.submitPriceChangeRequest(
                        editBarcode,
                        price,
                        user,
                        new RepoCallback<Void>() {
                            @Override
                            public void onSuccess(Void result) {
                                Toast.makeText(AddProductActivity.this,
                                        "Price-change request sent to Admin",
                                        Toast.LENGTH_LONG).show();
                                finishWithResult(editBarcode);
                            }

                            @Override
                            public void onError(String message) {
                                setSaving(false);
                                showError(message);
                            }
                        }
                );
            }
        } else if (user.isAdmin()) {
            repository.createProduct(product, user, new RepoCallback<Product>() {
                @Override public void onSuccess(Product result) {
                    Toast.makeText(AddProductActivity.this, "Product saved", Toast.LENGTH_SHORT).show();
                    finishWithResult(savedBarcode);
                }
                @Override public void onError(String message) {
                    setSaving(false);
                    showError(message);
                }
            });
        } else {
            repository.submitRequest(product, user, new RepoCallback<Void>() {
                @Override public void onSuccess(Void result) {
                    Toast.makeText(AddProductActivity.this,
                            "Request sent to the Admin", Toast.LENGTH_LONG).show();
                    finishWithResult("");
                }
                @Override public void onError(String message) {
                    setSaving(false);
                    showError(message);
                }
            });
        }
    }

    private void finishWithResult(String barcode) {
        setResult(RESULT_OK, new Intent().putExtra(EXTRA_BARCODE, barcode));
        finish();
    }

    private void setSaving(boolean value) {
        saving = value;
        b.progress.setVisibility(value ? View.VISIBLE : View.GONE);
        b.btnSave.setEnabled(!value);
    }

    private void showError(String message) {
        b.tvError.setText(message);
        b.tvError.setVisibility(View.VISIBLE);
    }

    private static String text(EditText editText) {
        return editText.getText() == null ? "" : editText.getText().toString().trim();
    }

    private static int parseInt(String value, int fallback) {
        try {
            return Math.max(0, Integer.parseInt(value));
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static double parseDouble(String value, double fallback) {
        try {
            return Math.max(0.0, Double.parseDouble(value));
        } catch (NumberFormatException e) {
            return fallback;
        }
    }
}