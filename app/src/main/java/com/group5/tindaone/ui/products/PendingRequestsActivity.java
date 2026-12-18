package com.group5.tindaone.ui.products;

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
import com.group5.tindaone.data.CatalogRepository;
import com.group5.tindaone.data.RepoCallback;
import com.group5.tindaone.databinding.ActivityPendingRequestsBinding;
import com.group5.tindaone.model.AppUser;
import com.group5.tindaone.model.PendingRequest;

import java.util.ArrayList;
import java.util.List;

public class PendingRequestsActivity extends AppCompatActivity implements PendingRequestAdapter.Listener {

    private ActivityPendingRequestsBinding b;
    private final CatalogRepository catalogRepository = new CatalogRepository();
    private PendingRequestAdapter adapter;
    private ListenerRegistration registration;
    private AppUser admin;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        b = ActivityPendingRequestsBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());

        adapter = new PendingRequestAdapter(this);
        b.recycler.setLayoutManager(new LinearLayoutManager(this));
        b.recycler.setAdapter(adapter);

        b.btnBack.setOnClickListener(v -> finish());

        new AuthRepository().loadCurrentUser(new AuthRepository.Callback<AppUser>() {
            @Override public void onSuccess(AppUser result) { admin = result; }
            @Override public void onError(String message) {
                Toast.makeText(PendingRequestsActivity.this, message, Toast.LENGTH_LONG).show();
            }
        });
    }

    @Override
    protected void onStart() {
        super.onStart();
        registration = FirebaseFirestore.getInstance().collection("requests")
                .whereEqualTo("status", "pending")
                .addSnapshotListener((snapshot, e) -> {
                    if (e != null || snapshot == null) {
                        b.tvEmpty.setText("Could not load requests. Check your connection.");
                        b.tvEmpty.setVisibility(View.VISIBLE);
                        return;
                    }
                    List<PendingRequest> list = new ArrayList<>();
                    for (DocumentSnapshot doc : snapshot.getDocuments()) {
                        PendingRequest req = doc.toObject(PendingRequest.class);
                        if (req != null) {
                            req.setId(doc.getId());
                            list.add(req);
                        }
                    }
                    adapter.submit(list);
                    b.tvEmpty.setText("No pending product requests.");
                    b.tvEmpty.setVisibility(list.isEmpty() ? View.VISIBLE : View.GONE);
                });
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (registration != null) registration.remove();
    }


    @Override
    public void onApprove(PendingRequest request) {
        if (admin == null) {
            Toast.makeText(this, "Still loading your profile. Try again.", Toast.LENGTH_SHORT).show();
            return;
        }

        RepoCallback<Void> callback = new RepoCallback<Void>() {
            @Override
            public void onSuccess(Void result) {
                Toast.makeText(
                        PendingRequestsActivity.this,
                        "Request approved",
                        Toast.LENGTH_SHORT
                ).show();
            }

            @Override
            public void onError(String message) {
                Toast.makeText(
                        PendingRequestsActivity.this,
                        message,
                        Toast.LENGTH_LONG
                ).show();
            }
        };

        if ("price_change".equals(request.getType())) {
            catalogRepository.approvePriceChangeRequest(
                    request.getId(), admin, callback
            );
        } else {
            catalogRepository.approveRequest(
                    request.getId(), request.getProductData(), admin, callback
            );
        }
    }

    @Override
    public void onDecline(PendingRequest request) {
        if (admin == null) {
            Toast.makeText(this, "Still loading your profile. Try again.", Toast.LENGTH_SHORT).show();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("Decline request?")
                .setMessage("This request from " + request.getRequestedByName() + " will be declined.")
                .setPositiveButton("Decline", (d, w) ->
                        catalogRepository.declineRequest(request.getId(), admin, new RepoCallback<Void>() {
                            @Override public void onSuccess(Void result) {
                                Toast.makeText(PendingRequestsActivity.this, "Request declined", Toast.LENGTH_SHORT).show();
                            }
                            @Override public void onError(String message) {
                                Toast.makeText(PendingRequestsActivity.this, message, Toast.LENGTH_LONG).show();
                            }
                        }))
                .setNegativeButton("Cancel", null)
                .show();
    }
}
