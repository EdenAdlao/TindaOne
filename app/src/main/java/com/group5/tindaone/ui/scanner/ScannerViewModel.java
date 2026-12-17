package com.group5.tindaone.ui.scanner;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;

import com.group5.tindaone.data.ProductRepository;
import com.group5.tindaone.model.AppUser;
import com.group5.tindaone.model.Product;

import java.util.concurrent.atomic.AtomicBoolean;

public class ScannerViewModel extends ViewModel {

    private final ProductRepository repository = new ProductRepository();
    private final MutableLiveData<ScanUiState> state =
            new MutableLiveData<>(ScanUiState.scanning());
    private final MutableLiveData<AppUser> user = new MutableLiveData<>();

    // The camera delivers frames on a background thread. This flag guarantees that
    // only the FIRST detection is processed until the operator scans again.
    private final AtomicBoolean busy = new AtomicBoolean(false);

    public ScannerViewModel() {
        repository.getCurrentUser(new ProductRepository.Callback<AppUser>() {
            @Override public void onSuccess(@Nullable AppUser result) { user.postValue(result); }
            @Override public void onError(@NonNull Exception e) { /* role stays unknown */ }
        });
    }

    public LiveData<ScanUiState> getState() { return state; }
    public LiveData<AppUser> getUser() { return user; }

    /** Called by the camera analyzer (background thread) for every detected barcode. */
    public void onBarcodeDetected(String raw) {
        if (!busy.compareAndSet(false, true)) return;
        state.postValue(ScanUiState.loading());

        final String barcode = BarcodeAnalyzer.normalize(raw);
        repository.findByBarcode(barcode, new ProductRepository.Callback<Product>() {
            @Override
            public void onSuccess(@Nullable Product product) {
                if (product != null && product.getIsActive()) {
                    state.postValue(ScanUiState.found(product));
                } else {
                    state.postValue(ScanUiState.notFound(barcode));
                }
            }

            @Override
            public void onError(@NonNull Exception e) {
                state.postValue(ScanUiState.error(messageOf(e, "Could not look up the product.")));
            }
        });
    }

    /** Adjust stock of the product currently shown (-1 sold/used, +N restocked). */
    public void adjustStock(int delta) {
        ScanUiState current = state.getValue();
        if (current == null || current.type != ScanUiState.Type.FOUND) return;

        AppUser operator = user.getValue();
        if (operator == null) {
            state.setValue(ScanUiState.error("You are not signed in."));
            return;
        }

        repository.adjustStock(current.product.getBarcode(), delta, operator,
                new ProductRepository.Callback<Product>() {
                    @Override
                    public void onSuccess(@Nullable Product updated) {
                        if (updated != null) state.postValue(ScanUiState.found(updated));
                    }

                    @Override
                    public void onError(@NonNull Exception e) {
                        state.postValue(ScanUiState.error(messageOf(e, "Stock update failed.")));
                    }
                });
    }

    /** Back to the camera for the next item. */
    public void scanAgain() {
        busy.set(false);
        state.setValue(ScanUiState.scanning());
    }

    private static String messageOf(Exception e, String fallback) {
        return e.getMessage() != null ? e.getMessage() : fallback;
    }
}
