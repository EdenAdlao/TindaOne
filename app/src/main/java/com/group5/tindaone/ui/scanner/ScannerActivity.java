package com.group5.tindaone.ui.scanner;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.os.Build;
import android.os.Bundle;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.camera.core.Camera;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.ImageAnalysis;
import androidx.camera.core.Preview;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.lifecycle.ViewModelProvider;

import com.google.common.util.concurrent.ListenableFuture;
import com.group5.tindaone.R;
import com.group5.tindaone.databinding.ActivityScannerBinding;
import com.group5.tindaone.model.AppUser;
import com.group5.tindaone.model.Product;
import com.group5.tindaone.ui.products.AddProductActivity;

import java.util.Locale;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

public class ScannerActivity extends AppCompatActivity {

    public static final String EXTRA_PICKER_MODE = "picker_mode";

    private ActivityScannerBinding b;
    private ScannerViewModel viewModel;

    private final ExecutorService analysisExecutor = Executors.newSingleThreadExecutor();
    private Camera camera;
    private boolean torchOn = false;
    private boolean cameraPermissionGranted = false;
    private boolean pickerMode = false;
    private final AtomicBoolean picked = new AtomicBoolean(false);

    private AppUser currentUser;
    private ScanUiState.Type lastType;
    private Runnable primaryAction;   // what the main panel button does in the current state
    private ToneGenerator toneGenerator;

    private final ActivityResultLauncher<String> permissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
                cameraPermissionGranted = granted;
                if (granted) startCamera();
                render(viewModel.getState().getValue());
            });

    // Opens the Add Product / Request Product form. After saving, look the product up again.
    private final ActivityResultLauncher<Intent> addProductLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() == RESULT_OK) {
                    viewModel.scanAgain();
                    Intent data = result.getData();
                    String barcode = data == null ? null
                            : data.getStringExtra(AddProductActivity.EXTRA_BARCODE);
                    if (barcode != null && !barcode.isEmpty()) {
                        viewModel.onBarcodeDetected(barcode);
                    }
                }
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        b = ActivityScannerBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());

        pickerMode = getIntent().getBooleanExtra(EXTRA_PICKER_MODE, false);

        // Handle window insets so system bars do not cover UI elements
        ViewCompat.setOnApplyWindowInsetsListener(b.getRoot(), (v, windowInsets) -> {
            Insets insets = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars());
            b.topBar.setPadding(insets.left + 16, insets.top + 16, insets.right + 16, 0);
            ViewGroup.MarginLayoutParams params = (ViewGroup.MarginLayoutParams) b.panel.getLayoutParams();
            params.bottomMargin = insets.bottom + 12;
            params.leftMargin = insets.left + 12;
            params.rightMargin = insets.right + 12;
            b.panel.setLayoutParams(params);
            return WindowInsetsCompat.CONSUMED;
        });

        viewModel = new ViewModelProvider(this).get(ScannerViewModel.class);

        viewModel.getState().observe(this, this::onStateChanged);
        viewModel.getUser().observe(this, user -> {
            currentUser = user;
            render(viewModel.getState().getValue()); // button text depends on the role
        });

        b.btnBack.setOnClickListener(v -> finish());
        b.btnTorch.setOnClickListener(v -> toggleTorch());
        b.btnMinus1.setOnClickListener(v -> viewModel.adjustStock(-1));
        b.btnPlus1.setOnClickListener(v -> viewModel.adjustStock(1));
        b.btnPlus10.setOnClickListener(v -> viewModel.adjustStock(5));
        b.btnScanAgain.setOnClickListener(v -> viewModel.scanAgain());
        b.btnPrimary.setOnClickListener(v -> {
            if (primaryAction != null) primaryAction.run();
        });

        cameraPermissionGranted = ContextCompat.checkSelfPermission(
                this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED;
        if (cameraPermissionGranted) {
            startCamera();
        } else {
            permissionLauncher.launch(Manifest.permission.CAMERA);
        }
    }

    // ---------------------------------------------------------------- camera

    private void startCamera() {
        ListenableFuture<ProcessCameraProvider> future = ProcessCameraProvider.getInstance(this);
        future.addListener(() -> {
            try {
                ProcessCameraProvider provider = future.get();

                Preview preview = new Preview.Builder().build();
                preview.setSurfaceProvider(b.previewView.getSurfaceProvider());

                ImageAnalysis analysis = new ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build();
                analysis.setAnalyzer(analysisExecutor,
                        new BarcodeAnalyzer(rawBarcode -> {
                            if (pickerMode) {
                                String normalized = BarcodeAnalyzer.normalize(rawBarcode);
                                if (normalized != null && !normalized.isEmpty() && picked.compareAndSet(false, true)) {
                                    runOnUiThread(() -> {
                                        playBeepSound();
                                        triggerVibration();
                                        Intent resultData = new Intent();
                                        resultData.putExtra(AddProductActivity.EXTRA_BARCODE, normalized);
                                        setResult(RESULT_OK, resultData);
                                        finish();
                                    });
                                    return;
                                }
                            }
                            viewModel.onBarcodeDetected(rawBarcode);
                        }));

                provider.unbindAll();
                camera = provider.bindToLifecycle(
                        this, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis);
            } catch (ExecutionException | InterruptedException e) {
                Toast.makeText(this, "Could not start the camera.", Toast.LENGTH_LONG).show();
            }
        }, ContextCompat.getMainExecutor(this));
    }

    private void toggleTorch() {
        if (camera == null || !camera.getCameraInfo().hasFlashUnit()) {
            Toast.makeText(this, "Flashlight not available", Toast.LENGTH_SHORT).show();
            return;
        }
        torchOn = !torchOn;
        camera.getCameraControl().enableTorch(torchOn);
        b.btnTorch.setText(torchOn ? "ON" : "OFF");
    }

    // ------------------------------------------------------------ UI state

    private void onStateChanged(ScanUiState s) {
        if (pickerMode) return;

        if (s != null && s.type != lastType) {
            if (s.type == ScanUiState.Type.FOUND) {
                playBeepSound();
                triggerVibration();
            } else if (s.type == ScanUiState.Type.NOT_FOUND) {
                triggerVibration();
            }
        }
        lastType = s != null ? s.type : null;
        render(s);
    }

    private void playBeepSound() {
        try {
            if (toneGenerator == null) {
                toneGenerator = new ToneGenerator(AudioManager.STREAM_MUSIC, 100);
            }
            toneGenerator.startTone(ToneGenerator.TONE_PROP_BEEP, 150);
        } catch (Exception ignored) {
        }
    }

    private void triggerVibration() {
        try {
            Vibrator vibrator = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
            if (vibrator != null && vibrator.hasVibrator()) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vibrator.vibrate(VibrationEffect.createOneShot(150, VibrationEffect.DEFAULT_AMPLITUDE));
                } else {
                    vibrator.vibrate(150);
                }
            } else {
                b.getRoot().performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            }
        } catch (Exception ignored) {
            b.getRoot().performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        }
    }

    private void render(ScanUiState s) {
        if (s == null) return;

        if (pickerMode) {
            b.panel.setVisibility(View.GONE);
            b.tvMessage.setVisibility(View.VISIBLE);
            b.tvMessage.setText("Point camera at barcode to scan");
            return;
        }

        b.tvMessage.setVisibility(View.GONE);
        b.tvSuccessBanner.setVisibility(View.GONE);
        b.progress.setVisibility(View.GONE);
        b.productGroup.setVisibility(View.GONE);
        b.btnPrimary.setVisibility(View.GONE);
        b.btnScanAgain.setVisibility(View.GONE);
        primaryAction = null;

        if (!cameraPermissionGranted) {
            b.viewfinder.setBackgroundResource(R.drawable.bg_viewfinder);
            showMessage("Camera permission is needed to scan barcodes.");
            showPrimary("Allow camera",
                    () -> permissionLauncher.launch(Manifest.permission.CAMERA));
            return;
        }

        switch (s.type) {
            case SCANNING:
                b.viewfinder.setBackgroundResource(R.drawable.bg_viewfinder);
                showMessage("Point the camera at a barcode");
                break;

            case LOADING:
                b.viewfinder.setBackgroundResource(R.drawable.bg_viewfinder);
                b.progress.setVisibility(View.VISIBLE);
                break;

            case FOUND:
                Product p = s.product;
                b.viewfinder.setBackgroundResource(R.drawable.bg_viewfinder_success);
                b.tvSuccessBanner.setVisibility(View.VISIBLE);
                b.productGroup.setVisibility(View.VISIBLE);
                b.tvName.setText(p.getName());
                b.tvPrice.setText(String.format(Locale.US, "\u20B1%.2f", p.getPrice()));
                b.tvStock.setText("Stock: " + p.getStock() + " units");
                b.tvLowStock.setVisibility(p.getIsLowStock() ? View.VISIBLE : View.GONE);
                b.btnScanAgain.setVisibility(View.VISIBLE);
                break;

            case NOT_FOUND:
                b.viewfinder.setBackgroundResource(R.drawable.bg_viewfinder);
                showMessage("Product not found\nBarcode: " + s.barcode);
                if (currentUser != null && currentUser.isAdmin()) {
                    showPrimary("Add as new product", () -> openAddProduct(s.barcode));
                } else {
                    showPrimary("Request to add this product", () -> openProductRequest(s.barcode));
                }
                b.btnScanAgain.setText("Scan again");
                b.btnScanAgain.setVisibility(View.VISIBLE);
                break;

            case ERROR:
                b.viewfinder.setBackgroundResource(R.drawable.bg_viewfinder);
                showMessage(s.message);
                b.btnScanAgain.setText("Try again");
                b.btnScanAgain.setVisibility(View.VISIBLE);
                break;
        }
        if (s.type == ScanUiState.Type.FOUND) b.btnScanAgain.setText("Scan next item");
    }

    private void showMessage(String text) {
        b.tvMessage.setText(text);
        b.tvMessage.setVisibility(View.VISIBLE);
    }

    private void showPrimary(String label, Runnable action) {
        b.btnPrimary.setText(label);
        b.btnPrimary.setVisibility(View.VISIBLE);
        primaryAction = action;
    }

    // ------------------------------------------------- hooks to your own screens

    private void openAddProduct(String barcode) {
        addProductLauncher.launch(new Intent(this, AddProductActivity.class)
                .putExtra(AddProductActivity.EXTRA_BARCODE, barcode));
    }

    private void openProductRequest(String barcode) {
        // Same form: for a Tindera it sends a request to the Admin instead of saving directly.
        addProductLauncher.launch(new Intent(this, AddProductActivity.class)
                .putExtra(AddProductActivity.EXTRA_BARCODE, barcode));
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        analysisExecutor.shutdown();
        if (toneGenerator != null) {
            toneGenerator.release();
            toneGenerator = null;
        }
    }
}
