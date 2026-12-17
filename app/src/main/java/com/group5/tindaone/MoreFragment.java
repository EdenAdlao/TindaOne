package com.group5.tindaone;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;

import com.group5.tindaone.databinding.FragmentMoreBinding;

/** Profile and log out. Admin-only items (activity log, manage users) are added later. */
public class MoreFragment extends Fragment {

    private FragmentMoreBinding b;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        b = FragmentMoreBinding.inflate(inflater, container, false);
        return b.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        MainViewModel main = new ViewModelProvider(requireActivity()).get(MainViewModel.class);
        main.getUser().observe(getViewLifecycleOwner(), user -> {
            if (user == null) return;
            b.tvName.setText(user.getName());
            b.tvEmail.setText(user.getEmail());
            b.tvRoleInfo.setText(user.isAdmin() ? "Role: Admin (store owner)" : "Role: Tindera (staff)");
        });

        b.btnLogout.setOnClickListener(v -> {
            new AuthRepository().signOut();
            Intent intent = new Intent(requireContext(), LoginActivity.class);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            startActivity(intent);
        });
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        b = null;
    }
}
