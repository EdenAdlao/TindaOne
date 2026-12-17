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

import com.group5.tindaone.databinding.FragmentHomeBinding;
import com.group5.tindaone.model.AppUser;
import com.group5.tindaone.ui.products.PendingRequestsActivity;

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
        b.cardStatFourth.setVisibility(admin ? View.VISIBLE : View.GONE);

        b.cardStatThird.setOnClickListener(v -> {
            AppUser currentUser = main.getUser().getValue();
            if (currentUser != null && currentUser.isAdmin()) {
                startActivity(new Intent(requireContext(), PendingRequestsActivity.class));
            } else {
                Toast.makeText(requireContext(), "Your requests are pending admin review.", Toast.LENGTH_SHORT).show();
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
