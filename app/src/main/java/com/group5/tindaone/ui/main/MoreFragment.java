package com.group5.tindaone.ui.main;

import android.content.Intent;
import android.os.Bundle;
import android.text.InputType;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;

import com.google.firebase.auth.AuthCredential;
import com.google.firebase.auth.EmailAuthProvider;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.group5.tindaone.R;
import com.group5.tindaone.data.AuthRepository;
import com.group5.tindaone.databinding.FragmentMoreBinding;
import com.group5.tindaone.ui.login.LoginActivity;
import com.group5.tindaone.ui.notifications.NotificationsActivity;
import com.group5.tindaone.ui.products.PendingRequestsActivity;
import com.group5.tindaone.ui.users.ActivityLogsActivity;
import com.group5.tindaone.ui.users.ManageUsersActivity;
import com.group5.tindaone.util.NotificationCenter;

import java.util.ArrayList;
import java.util.List;

/** Profile, shortcuts (notifications, requests, logs, users) and log out. */
public class MoreFragment extends Fragment {

    private static final String ACTION_NOTIFICATIONS = "Notifications";
    private static final String ACTION_MANAGE_TINDERAS = "Manage Tinderas";
    private static final String ACTION_REVIEW_REQUESTS = "Review Pending Requests";
    private static final String ACTION_MY_REQUESTS = "My Product Requests";
    private static final String ACTION_ACTIVITY_LOGS = "Activity Logs";
    private static final String ACTION_MY_ACTIVITY = "My Activity";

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
            b.tvRoleInfo.setText(user.isAdmin()
                    ? "Role: Admin (Store Owner)"
                    : "Role: Tindera (Staff)");

            // The list of shortcuts depends on the role
            List<String> actions = new ArrayList<>();
            actions.add(ACTION_NOTIFICATIONS);
            if (user.isAdmin()) {
                actions.add(ACTION_MANAGE_TINDERAS);
                actions.add(ACTION_REVIEW_REQUESTS);
            } else {
                actions.add(ACTION_MY_REQUESTS);
            }
            actions.add(user.isAdmin() ? ACTION_ACTIVITY_LOGS : ACTION_MY_ACTIVITY);

            ArrayAdapter<String> adapter = new ArrayAdapter<>(requireContext(),
                    R.layout.item_more_action, R.id.tvActionTitle, actions);
            b.listViewActions.setAdapter(adapter);
            b.listViewActions.setVisibility(View.VISIBLE);
            b.listViewActions.setOnItemClickListener((parent, v, position, id) ->
                    openAction(actions.get(position)));
        });

        b.btnLogout.setOnClickListener(v -> new AlertDialog.Builder(requireContext())
                .setTitle("Log out?")
                .setMessage("Are you sure you want to log out of TindaOne?")
                .setPositiveButton("Log out", (dialog, which) -> performLogout())
                .setNegativeButton("Cancel", null)
                .show());
    }

    private void openAction(String action) {
        if (action.equals(ACTION_MANAGE_TINDERAS)) {
            promptAdminPassword();
            return;
        }

        Class<?> target = null;
        switch (action) {
            case ACTION_NOTIFICATIONS:
                target = NotificationsActivity.class;
                break;
            case ACTION_REVIEW_REQUESTS:
            case ACTION_MY_REQUESTS:
                target = PendingRequestsActivity.class;
                break;
            case ACTION_ACTIVITY_LOGS:
            case ACTION_MY_ACTIVITY:
                target = ActivityLogsActivity.class;
                break;
        }
        if (target != null) {
            startActivity(new Intent(requireContext(), target));
        }
    }

    private void promptAdminPassword() {
        EditText input = new EditText(requireContext());
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        input.setHint("Enter your account password");

        int pad = (int) (24 * getResources().getDisplayMetrics().density);
        FrameLayout box = new FrameLayout(requireContext());
        box.setPadding(pad, 8, pad, 0);
        box.addView(input);

        new AlertDialog.Builder(requireContext())
                .setTitle("Admin Authentication Required")
                .setMessage("Please enter your account password to access Manage Tinderas.")
                .setView(box)
                .setPositiveButton("Verify", (d, w) -> {
                    String pwd = input.getText().toString().trim();
                    if (pwd.isEmpty()) {
                        Toast.makeText(requireContext(), "Password cannot be empty", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    verifyAdminPassword(pwd);
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void verifyAdminPassword(String password) {
        FirebaseUser currentUser = FirebaseAuth.getInstance().getCurrentUser();
        if (currentUser == null || currentUser.getEmail() == null) {
            Toast.makeText(requireContext(), "Session expired. Please log in again.", Toast.LENGTH_SHORT).show();
            return;
        }

        AuthCredential credential = EmailAuthProvider.getCredential(currentUser.getEmail(), password);
        currentUser.reauthenticate(credential)
                .addOnSuccessListener(authResult -> {
                    startActivity(new Intent(requireContext(), ManageUsersActivity.class));
                })
                .addOnFailureListener(e -> {
                    Toast.makeText(requireContext(), "Incorrect password. Access denied.", Toast.LENGTH_LONG).show();
                });
    }

    private void performLogout() {
        // Stop the alert listener first, so the next person to log in on this
        // phone does not receive the previous person's alerts.
        NotificationCenter.get().stop();
        new AuthRepository().signOut();

        Intent intent = new Intent(requireContext(), LoginActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        b = null;
    }
}
