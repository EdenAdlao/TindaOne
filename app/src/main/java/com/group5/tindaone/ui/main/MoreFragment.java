
package com.group5.tindaone.ui.main;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;

import com.group5.tindaone.R;
import com.group5.tindaone.data.AuthRepository;
import com.group5.tindaone.data.LocalAppNotificationRepository;
import com.group5.tindaone.data.RepoCallback;
import com.group5.tindaone.databinding.FragmentMoreBinding;
import com.group5.tindaone.ui.login.LoginActivity;
import com.group5.tindaone.ui.logs.ActivityLogActivity;
import com.group5.tindaone.ui.notifications.AppNotificationsActivity;
import com.group5.tindaone.ui.products.PendingRequestsActivity;
import com.group5.tindaone.ui.users.ManageUsersActivity;
import com.group5.tindaone.util.NotificationCenter;

import java.util.ArrayList;
import java.util.List;

/**
 * Profile and log out.
 * Admin-only items (activity log, manage users, pending requests) are here.
 */
public class MoreFragment extends Fragment {

    private FragmentMoreBinding b;

    @Nullable
    @Override
    public View onCreateView(
            @NonNull LayoutInflater inflater,
            @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState) {

        b = FragmentMoreBinding.inflate(inflater, container, false);
        return b.getRoot();
    }

    @Override
    public void onViewCreated(
            @NonNull View view,
            @Nullable Bundle savedInstanceState) {
        loadProfileAndActions();

        b.btnLogout.setOnClickListener(v ->
                new AlertDialog.Builder(requireContext())
                        .setTitle("Log out?")
                        .setMessage("Are you sure you want to log out of TindaOne?")
                        .setPositiveButton(
                                "Log out",
                                (dialog, which) -> performLogout()
                        )
                        .setNegativeButton("Cancel", null)
                        .show()
        );
    }

    private void loadProfileAndActions() {
        MainViewModel main =
                new ViewModelProvider(requireActivity()).get(MainViewModel.class);

        main.getUser().observe(getViewLifecycleOwner(), user -> {

            if (user == null) return;

            b.tvName.setText(user.getName());
            b.tvEmail.setText(user.getEmail());

            b.tvRoleInfo.setText(
                    user.isAdmin()
                            ? "Role: Admin (store owner)"
                            : "Role: Tindera (staff)"
            );

            String role = user.isAdmin() ? "Admin" : "Tindera";
            new LocalAppNotificationRepository(requireContext()).getUnreadCount(role, new RepoCallback<Integer>() {
                @Override public void onSuccess(Integer unreadCount) {
                    if (getContext() == null) return;
                    List<String> actions = new ArrayList<>();

                    if (user.isAdmin()) {
                        actions.add("Manage Tinderas");
                        actions.add("Review pending requests");
                        actions.add("Activity log");
                    } else {
                        actions.add("My product requests");
                        actions.add("My activity");
                    }

                    String notifTitle = unreadCount != null && unreadCount > 0 ?
                            "Notifications (" + unreadCount + " unread)" : "Notifications";
                    actions.add(notifTitle);

                    ArrayAdapter<String> adapter = new ArrayAdapter<>(
                            requireContext(),
                            R.layout.item_more_action,
                            R.id.tvActionTitle,
                            actions
                    );

                    b.listViewActions.setAdapter(adapter);
                    b.listViewActions.setVisibility(View.VISIBLE);

                    b.listViewActions.setOnItemClickListener(
                            (parent, v, position, id) -> {

                                String action = actions.get(position);

                                if ("Manage Tinderas".equals(action)) {

                                    startActivity(new Intent(
                                            requireContext(),
                                            ManageUsersActivity.class
                                    ));

                                } else if ("Review pending requests".equals(action) || "My product requests".equals(action)) {

                                    startActivity(new Intent(
                                            requireContext(),
                                            PendingRequestsActivity.class
                                    ));

                                } else if ("Activity log".equals(action)) {

                                    startActivity(new Intent(
                                            requireContext(),
                                            ActivityLogActivity.class
                                    ));

                                } else if ("My activity".equals(action)) {

                                    startActivity(
                                            new Intent(
                                                    requireContext(),
                                                    ActivityLogActivity.class
                                            ).putExtra(
                                                    ActivityLogActivity.EXTRA_MINE,
                                                    true
                                            )
                                    );
                                } else if (action.startsWith("Notifications")) {
                                    startActivity(new Intent(
                                            requireContext(),
                                            AppNotificationsActivity.class
                                    ));
                                }
                            }
                    );
                }
                @Override public void onError(String message) {}
            });
        });
    }

    @Override
    public void onResume() {
        super.onResume();
        loadProfileAndActions();
    }

    private void performLogout() {

        new AuthRepository().signOut();

        Intent intent = new Intent(
                requireContext(),
                LoginActivity.class
        );

        intent.addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK |
                        Intent.FLAG_ACTIVITY_CLEAR_TASK
        );

        startActivity(intent);
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        b = null;
    }
}
