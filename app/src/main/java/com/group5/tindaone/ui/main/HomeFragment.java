package com.group5.tindaone.ui.main;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;

import com.group5.tindaone.R;
import com.group5.tindaone.databinding.FragmentHomeBinding;
import com.group5.tindaone.model.AppUser;
import com.group5.tindaone.ui.products.PendingRequestsActivity;
import com.group5.tindaone.ui.users.ManageUsersActivity;

import com.google.firebase.firestore.DocumentSnapshot;
import com.group5.tindaone.databinding.ItemDashPanelBinding;
import com.group5.tindaone.databinding.ItemDashRowBinding;
import com.group5.tindaone.ui.logs.ActivityLogActivity;
import com.group5.tindaone.util.LogFormat;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Map;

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

        showDashboardPanels(home, user);
    }

    private static String format(Integer n) {
        return (n == null || n < 0) ? "-" : String.valueOf(n);
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        b = null;
    }

    @SuppressWarnings("unchecked")
    private void showDashboardPanels(HomeViewModel home, AppUser user) {
        boolean admin = user.isAdmin();
        b.sectionAdmin.setVisibility(View.VISIBLE);
        b.sectionAdmin.removeAllViews();

        ItemDashPanelBinding activities = addPanel("Recent activity", "No activity yet.",
                v -> startActivity(new Intent(requireContext(), ActivityLogActivity.class)
                        .putExtra(ActivityLogActivity.EXTRA_MINE, !admin)));
        ItemDashPanelBinding requests = addPanel("Recent requests", "No requests yet.",
                v -> startActivity(new Intent(requireContext(), PendingRequestsActivity.class)));
        ItemDashPanelBinding lowStock = addPanel("Low in stock", "Nothing is running low.",
                v -> ((MainActivity) requireActivity()).selectTab(R.id.nav_restock));

        home.getRecentActivities().observe(getViewLifecycleOwner(), docs -> {
            List<DocumentSnapshot> sorted = new ArrayList<>(docs);
            Collections.sort(sorted, (x, y) -> Long.compare(millisLog(y), millisLog(x)));
            List<String[]> rows = new ArrayList<>();
            for (int i = 0; i < Math.min(5, sorted.size()); i++) {
                DocumentSnapshot d = sorted.get(i);
                rows.add(new String[]{LogFormat.title(d), LogFormat.detail(d)});
            }
            fill(activities, rows);
        });

        home.getRecentRequests().observe(getViewLifecycleOwner(), docs -> {
            List<DocumentSnapshot> sorted = new ArrayList<>(docs);
            Collections.sort(sorted, (x, y) -> Long.compare(millisReq(y), millisReq(x)));
            List<String[]> rows = new ArrayList<>();
            for (int i = 0; i < Math.min(5, sorted.size()); i++) {
                DocumentSnapshot d = sorted.get(i);
                Map<String, Object> data = (Map<String, Object>) d.get("productData");
                String name = data != null && data.get("name") != null
                        ? String.valueOf(data.get("name")) : "Product";
                boolean priceChange = "price_change".equals(d.getString("type"));
                String who = d.getString("requestedByName");
                String status = d.getString("status");
                String sec = admin ? ((who == null ? "Staff" : who) + " \u00B7 " + (status == null ? "pending" : status))
                        : (status == null ? "pending" : status);
                rows.add(new String[]{
                        (priceChange ? "Price change: " : "New product: ") + name,
                        sec});
            }
            fill(requests, rows);
        });

        home.getLowStockItems().observe(getViewLifecycleOwner(), docs -> {
            List<DocumentSnapshot> sorted = new ArrayList<>(docs);
            Collections.sort(sorted, (x, y) -> Long.compare(millisProd(y), millisProd(x)));
            List<String[]> rows = new ArrayList<>();
            for (int i = 0; i < Math.min(5, sorted.size()); i++) {
                DocumentSnapshot d = sorted.get(i);
                rows.add(new String[]{
                        String.valueOf(d.get("name")),
                        "Stock " + d.get("stock") + " \u00B7 alert at " + d.get("lowStockThreshold")});
            }
            fill(lowStock, rows);
        });
    }

    private static long millisLog(DocumentSnapshot d) {
        Date t = d.getDate("timestamp");
        return t == null ? 0L : t.getTime();
    }

    private static long millisReq(DocumentSnapshot d) {
        Date t = d.getDate("createdAt");
        return t == null ? 0L : t.getTime();
    }

    private static long millisProd(DocumentSnapshot d) {
        Date t = d.getDate("updatedAt");
        return t == null ? 0L : t.getTime();
    }

    private ItemDashPanelBinding addPanel(String title, String emptyText, View.OnClickListener onMore) {
        ItemDashPanelBinding p = ItemDashPanelBinding.inflate(getLayoutInflater(), b.sectionAdmin, false);
        p.tvTitle.setText(title);
        p.tvEmpty.setText(emptyText);
        p.tvViewMore.setOnClickListener(onMore);
        b.sectionAdmin.addView(p.getRoot());
        return p;
    }

    private void fill(ItemDashPanelBinding p, List<String[]> rows) {
        p.list.removeAllViews();
        p.tvEmpty.setVisibility(rows.isEmpty() ? View.VISIBLE : View.GONE);
        for (String[] r : rows) {
            ItemDashRowBinding row = ItemDashRowBinding.inflate(getLayoutInflater(), p.list, false);
            row.tvPrimary.setText(r[0]);
            row.tvSecondary.setText(r[1]);
            p.list.addView(row.getRoot());
        }
    }
}
