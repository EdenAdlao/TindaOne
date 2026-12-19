package com.group5.tindaone.ui.products;

import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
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
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class PendingRequestsActivity extends AppCompatActivity implements PendingRequestAdapter.Listener {

    private ActivityPendingRequestsBinding b;
    private final CatalogRepository catalogRepository = new CatalogRepository();
    private PendingRequestAdapter adapter;
    private ListenerRegistration registration;
    private AppUser currentUser;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        b = ActivityPendingRequestsBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());

        b.btnBack.setOnClickListener(v -> finish());

        new AuthRepository().loadCurrentUser(new AuthRepository.Callback<AppUser>() {
            @Override public void onSuccess(AppUser result) {
                currentUser = result;
                boolean admin = currentUser.isAdmin();
                b.tvTitle.setText(admin ? "Pending Requests" : "My Product Requests");

                adapter = new PendingRequestAdapter(admin, PendingRequestsActivity.this);
                b.recycler.setLayoutManager(new LinearLayoutManager(PendingRequestsActivity.this));
                b.recycler.setAdapter(adapter);
                loadRequests();
            }
            @Override public void onError(String message) {
                Toast.makeText(PendingRequestsActivity.this, message, Toast.LENGTH_LONG).show();
            }
        });
    }

    private void loadRequests() {
        if (currentUser == null) return;
        com.google.firebase.firestore.Query query = FirebaseFirestore.getInstance().collection("requests");
        if (currentUser.isAdmin()) {
            query = query.whereEqualTo("status", "pending");
        } else {
            query = query.whereEqualTo("requestedBy", currentUser.getUid());
        }

        registration = query.addSnapshotListener((snapshot, e) -> {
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
            b.tvEmpty.setText(currentUser.isAdmin() ? "No pending product requests." : "You have no product requests.");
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
        if (currentUser == null) {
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
                    request.getId(), currentUser, callback
            );
        } else {
            catalogRepository.approveRequest(
                    request.getId(), request.getProductData(), currentUser, callback
            );
        }
    }

    @Override
    public void onDecline(PendingRequest request) {
        if (currentUser == null) return;
        new AlertDialog.Builder(this)
                .setTitle("Decline request?")
                .setMessage("This request from " + request.getRequestedByName() + " will be declined.")
                .setPositiveButton("Decline", (d, w) ->
                        catalogRepository.declineRequest(request.getId(), currentUser, new RepoCallback<Void>() {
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

    @Override
    public void onEdit(PendingRequest request) {
        Map<String, Object> data = request.getProductData();
        if (data == null) data = new HashMap<>();

        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        int pad = 32;
        layout.setPadding(pad, pad, pad, pad);

        final EditText etName = new EditText(this);
        etName.setHint("Product name");
        etName.setText(String.valueOf(data.get("name") != null ? data.get("name") : ""));
        layout.addView(etName);

        final EditText etCategory = new EditText(this);
        etCategory.setHint("Category");
        etCategory.setText(String.valueOf(data.get("category") != null ? data.get("category") : ""));
        layout.addView(etCategory);

        final EditText etPrice = new EditText(this);
        etPrice.setHint("Price");
        etPrice.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        etPrice.setText(String.valueOf(data.get("price") != null ? data.get("price") : ""));
        layout.addView(etPrice);

        final EditText etStock = new EditText(this);
        etStock.setHint("Starting stock");
        etStock.setInputType(InputType.TYPE_CLASS_NUMBER);
        etStock.setText(String.valueOf(data.get("stock") != null ? data.get("stock") : ""));
        layout.addView(etStock);

        Map<String, Object> finalData = data;
        new AlertDialog.Builder(this)
                .setTitle("Edit Product Request")
                .setView(layout)
                .setPositiveButton("Save", (d, w) -> {
                    finalData.put("name", etName.getText().toString().trim());
                    finalData.put("category", etCategory.getText().toString().trim());
                    try {
                        finalData.put("price", Double.parseDouble(etPrice.getText().toString().trim()));
                    } catch (NumberFormatException ignored) {}
                    try {
                        finalData.put("stock", Integer.parseInt(etStock.getText().toString().trim()));
                    } catch (NumberFormatException ignored) {}

                    catalogRepository.updateRequest(request.getId(), finalData, currentUser, new RepoCallback<Void>() {
                        @Override public void onSuccess(Void result) {
                            Toast.makeText(PendingRequestsActivity.this, "Request updated", Toast.LENGTH_SHORT).show();
                        }
                        @Override public void onError(String message) {
                            Toast.makeText(PendingRequestsActivity.this, message, Toast.LENGTH_LONG).show();
                        }
                    });
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    @Override
    public void onRemove(PendingRequest request) {
        new AlertDialog.Builder(this)
                .setTitle("Remove request?")
                .setMessage("Are you sure you want to cancel and remove this product request?")
                .setPositiveButton("Remove", (d, w) ->
                        catalogRepository.removeRequest(request.getId(), new RepoCallback<Void>() {
                            @Override public void onSuccess(Void result) {
                                Toast.makeText(PendingRequestsActivity.this, "Request removed", Toast.LENGTH_SHORT).show();
                            }
                            @Override public void onError(String message) {
                                Toast.makeText(PendingRequestsActivity.this, message, Toast.LENGTH_LONG).show();
                            }
                        }))
                .setNegativeButton("Cancel", null)
                .show();
    }
}
