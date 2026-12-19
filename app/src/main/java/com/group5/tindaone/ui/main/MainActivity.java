package com.group5.tindaone.ui.main;

import android.content.Intent;
import android.os.Bundle;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;

import android.Manifest;
import android.content.pm.PackageManager;
import android.os.Build;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.core.content.ContextCompat;

import com.google.android.material.badge.BadgeDrawable;
import com.group5.tindaone.util.NotificationCenter;

import com.group5.tindaone.R;
import com.group5.tindaone.data.AuthRepository;
import com.group5.tindaone.databinding.ActivityMainBinding;
import com.group5.tindaone.ui.login.LoginActivity;
import com.group5.tindaone.ui.products.ProductListFragment;
import com.group5.tindaone.ui.restock.RestockFragment;
import com.group5.tindaone.ui.scanner.ScannerActivity;

/** Shell with the bottom bar. The center circular button opens the scanner. */
public class MainActivity extends AppCompatActivity {

    private ActivityMainBinding b;
    private MainViewModel viewModel;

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
        };

        b.fabScan.setOnClickListener(v ->
                startActivity(new Intent(this, ScannerActivity.class)));

        b.bottomNav.setOnItemSelectedListener(item -> {
            showScreen(item.getItemId());
            return true;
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
