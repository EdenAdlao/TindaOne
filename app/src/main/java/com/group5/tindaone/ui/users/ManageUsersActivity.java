package com.group5.tindaone.ui.users;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;
import com.group5.tindaone.data.AuthRepository;
import com.group5.tindaone.data.RepoCallback;
import com.group5.tindaone.data.UserAdminRepository;
import com.group5.tindaone.databinding.ActivityManageUsersBinding;
import com.group5.tindaone.model.AppUser;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Admin: list Tinderas, add one, deactivate/reactivate, and permanently delete accounts. */
public class ManageUsersActivity extends AppCompatActivity implements UserAdapter.Listener {

    private ActivityManageUsersBinding b;
    private final UserAdminRepository repository = new UserAdminRepository();
    private UserAdapter adapter;
    private ListenerRegistration registration;
    private AppUser admin;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        b = ActivityManageUsersBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());

        adapter = new UserAdapter(this);
        b.recycler.setLayoutManager(new LinearLayoutManager(this));
        b.recycler.setAdapter(adapter);

        b.btnBack.setOnClickListener(v -> finish());
        b.btnAddTindera.setOnClickListener(v ->
                startActivity(new Intent(this, AddTinderaActivity.class)));

        new AuthRepository().loadCurrentUser(new AuthRepository.Callback<AppUser>() {
            @Override public void onSuccess(AppUser result) { admin = result; }
            @Override public void onError(String message) {
                Toast.makeText(ManageUsersActivity.this, message, Toast.LENGTH_LONG).show();
            }
        });
    }

    @Override
    protected void onStart() {
        super.onStart();
        registration = FirebaseFirestore.getInstance().collection("users")
                .whereEqualTo("role", "tindera")
                .addSnapshotListener((snapshot, e) -> {
                    if (e != null || snapshot == null) {
                        b.tvEmpty.setText("Could not load accounts. Check your connection and Firestore rules.");
                        b.tvEmpty.setVisibility(View.VISIBLE);
                        return;
                    }
                    List<AppUser> list = new ArrayList<>();
                    for (DocumentSnapshot doc : snapshot.getDocuments()) {
                        AppUser user = doc.toObject(AppUser.class);
                        if (user != null) list.add(user);
                    }
                    Collections.sort(list, (x, y) -> x.getName().compareToIgnoreCase(y.getName()));
                    adapter.submit(list);
                    b.tvEmpty.setText("No Tinderas yet. Tap \"+ Add Tindera\" to create the first account.");
                    b.tvEmpty.setVisibility(list.isEmpty() ? View.VISIBLE : View.GONE);
                });
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (registration != null) registration.remove();
    }

    @Override
    public void onToggleActive(AppUser user) {
        if (admin == null) {
            Toast.makeText(this, "Still loading your profile. Try again.", Toast.LENGTH_SHORT).show();
            return;
        }
        boolean makeActive = !user.getIsActive();
        if (makeActive) {
            changeActive(user, true);
        } else {
            new AlertDialog.Builder(this)
                    .setTitle("Deactivate " + user.getName() + "?")
                    .setMessage("They will not be able to log in until you reactivate the account.")
                    .setPositiveButton("Deactivate", (d, w) -> changeActive(user, false))
                    .setNegativeButton("Cancel", null)
                    .show();
        }
    }

    private void changeActive(AppUser user, boolean active) {
        repository.setActive(admin, user, active, new RepoCallback<Void>() {
            @Override public void onSuccess(Void result) {
                Toast.makeText(ManageUsersActivity.this,
                        active ? "Account Reactivated" : "Account deactivated", Toast.LENGTH_SHORT).show();
            }
            @Override public void onError(String message) {
                Toast.makeText(ManageUsersActivity.this, message, Toast.LENGTH_LONG).show();
            }
        });
    }

    @Override
    public void onDelete(AppUser user) {
        new AlertDialog.Builder(this)
                .setTitle("Delete " + user.getName() + " permanently?")
                .setMessage("This account and its data will be permanently deleted. This action cannot be undone.")
                .setPositiveButton("Delete", (d, w) ->
                        repository.deleteUser(admin, user, new RepoCallback<Void>() {
                            @Override public void onSuccess(Void result) {
                                Toast.makeText(ManageUsersActivity.this, "Account permanently deleted", Toast.LENGTH_SHORT).show();
                            }
                            @Override public void onError(String message) {
                                Toast.makeText(ManageUsersActivity.this, message, Toast.LENGTH_LONG).show();
                            }
                        }))
                .setNegativeButton("Cancel", null)
                .show();
    }
}
