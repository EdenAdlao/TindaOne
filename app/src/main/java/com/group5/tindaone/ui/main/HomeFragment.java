package com.group5.tindaone.ui.main;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;

import com.group5.tindaone.R;
import com.group5.tindaone.databinding.FragmentHomeBinding;
import com.group5.tindaone.model.AppUser;
import com.group5.tindaone.ui.products.PendingRequestsActivity;
import com.group5.tindaone.ui.users.ManageUsersActivity;

/** Role-based dashboard: Admin sees oversight numbers, Tindera sees her own work. */
public class HomeFragment extends Fragment {

    private FragmentHomeBinding b;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        b = FragmentHomeBinding.inflate(inflater, container, false);
        return b.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        MainViewModel main = new ViewModelProvider(requireActivity()).get(MainViewModel.class);
        HomeViewModel home = new ViewModelProvider(requireActivity()).get(HomeViewModel.class);

        main.getUser().observe(getViewLifecycleOwner(), user -> {
            if (user != null) bind(user, home, main);
        });
    }

    private void bind(AppUser user, HomeViewModel home, MainViewModel main) {
        boolean admin = user.isAdmin();
        String name = user.getName() == null ? "" : user.getName().trim();
        String firstName = name.isEmpty() ? "there" : name.split(" ")[0];

        b.tvGreeting.setText(admin ? "Admin dashboard" : "Hi, " + firstName);
        b.tvRole.setText(admin ? "Admin" : "Tindera");
        b.lblStatThird.setText(admin ? "Pending requests" : "My pending requests");
        b.cardActiveTinderas.setVisibility(admin ? View.VISIBLE : View.GONE);

        // 1. Products card -> Products tab
        b.cardProducts.setOnClickListener(v -> {
            if (requireActivity() instanceof MainActivity) {
                ((MainActivity) requireActivity()).navigateToTab(R.id.nav_products);
            }
        });

        // 2. Low stock card -> Restock tab
        b.cardLowStock.setOnClickListener(v -> {
            if (requireActivity() instanceof MainActivity) {
                ((MainActivity) requireActivity()).navigateToTab(R.id.nav_restock);
            }
        });

        // 3. Pending requests card -> Pending Requests screen
        b.cardStatThird.setOnClickListener(v -> {
            AppUser currentUser = main.getUser().getValue();
            if (currentUser != null) {
                startActivity(new Intent(requireContext(), PendingRequestsActivity.class));
            }
        });

        // 4. Active Tinderas card -> Manage Users screen (Admin only)
        b.cardActiveTinderas.setOnClickListener(v -> {
            AppUser currentUser = main.getUser().getValue();
            if (currentUser != null && currentUser.isAdmin()) {
                startActivity(new Intent(requireContext(), ManageUsersActivity.class));
            }
        });

        home.start(user);
        home.getProducts().observe(getViewLifecycleOwner(), n -> b.tvStatProducts.setText(format(n)));
        home.getLowStock().observe(getViewLifecycleOwner(), n -> b.tvStatLow.setText(format(n)));
        home.getPendingRequests().observe(getViewLifecycleOwner(), n -> b.tvStatThird.setText(format(n)));
        home.getActiveTinderas().observe(getViewLifecycleOwner(), n -> b.tvStatFourth.setText(format(n)));
    }

    private static String format(Integer n) {
        return (n == null || n < 0) ? "-" : String.valueOf(n);
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        b = null;
    }
}
