package com.group5.tindaone.ui.main;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;

import com.google.android.material.badge.BadgeDrawable;
import com.group5.tindaone.R;
import com.group5.tindaone.data.AuthRepository;
import com.group5.tindaone.databinding.ActivityMainBinding;
import com.group5.tindaone.ui.login.LoginActivity;
import com.group5.tindaone.ui.products.ProductListFragment;
import com.group5.tindaone.ui.restock.RestockFragment;
import com.group5.tindaone.ui.scanner.ScannerActivity;
import com.group5.tindaone.util.NotificationCenter;

import java.util.ArrayList;
import java.util.List;

/** Shell with the bottom bar. Back button navigates tab history until Home, then closes the app. */
public class MainActivity extends AppCompatActivity {

    private ActivityMainBinding b;
    private MainViewModel viewModel;
    private final List<Integer> tabHistory = new ArrayList<>();
    private boolean isBackNavigating = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        if (!new AuthRepository().isSignedIn()) {
            goToLogin();
            return;
        }

        b = ActivityMainBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());

        viewModel = new ViewModelProvider(this).get(MainViewModel.class);
        viewModel.getAuthError().observe(this, message -> {
            if (message != null) {
                Toast.makeText(this, message, Toast.LENGTH_LONG).show();
                goToLogin();
            }
        });

        // start listening for alerts once the profile (role) is known
        viewModel.getUser().observe(this, user -> {
            if (user != null) NotificationCenter.get().start(getApplicationContext(), user);
        });

        // red number on the More tab = unread alerts
        NotificationCenter.get().getUnread().observe(this, count -> {
            if (count != null && count > 0) {
                BadgeDrawable badge = b.bottomNav.getOrCreateBadge(R.id.nav_more);
                badge.setVisible(true);
                badge.setNumber(count);
            } else {
                b.bottomNav.removeBadge(R.id.nav_more);
            }
        });

        if (Build.VERSION.SDK_INT >= 33
                && ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            askNotificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS);
        }

        b.fabScan.setOnClickListener(v ->
                startActivity(new Intent(this, ScannerActivity.class)));

        b.bottomNav.setOnItemSelectedListener(item -> {
            int newId = item.getItemId();
            int currentId = b.bottomNav.getSelectedItemId();
            if (!isBackNavigating && newId != currentId) {
                tabHistory.remove((Integer) newId);
                tabHistory.add(currentId);
            }
            showScreen(newId);
            return true;
        });

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (!tabHistory.isEmpty()) {
                    int prevTab = tabHistory.remove(tabHistory.size() - 1);
                    isBackNavigating = true;
                    b.bottomNav.setSelectedItemId(prevTab);
                    isBackNavigating = false;
                } else if (b.bottomNav.getSelectedItemId() != R.id.nav_home) {
                    isBackNavigating = true;
                    b.bottomNav.setSelectedItemId(R.id.nav_home);
                    isBackNavigating = false;
                } else {
                    setEnabled(false);
                    getOnBackPressedDispatcher().onBackPressed();
                }
            }
        });

        if (savedInstanceState == null) {
            b.bottomNav.setSelectedItemId(R.id.nav_home);
        }
    }

    private final ActivityResultLauncher<String> askNotificationPermission =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> { });

    public void navigateToTab(int menuId) {
        b.bottomNav.setSelectedItemId(menuId);
    }

    private void showScreen(int id) {
        Fragment fragment;
        if (id == R.id.nav_home) {
            fragment = new HomeFragment();
        } else if (id == R.id.nav_products) {
            fragment = new ProductListFragment();
        } else if (id == R.id.nav_restock) {
            fragment = new RestockFragment();
        } else {
            fragment = new MoreFragment();
        }
        getSupportFragmentManager().beginTransaction()
                .replace(R.id.container, fragment)
                .commit();
    }

    public void selectTab(int itemId) {
        b.bottomNav.setSelectedItemId(itemId);
    }

    private void goToLogin() {
        Intent intent = new Intent(this, LoginActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }
}
