package com.group5.tindaone.ui.products;

import android.graphics.Color;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.google.android.material.button.MaterialButton;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.Query;
import com.group5.tindaone.R;
import com.group5.tindaone.data.AuthRepository;
import com.group5.tindaone.data.CatalogRepository;
import com.group5.tindaone.data.RepoCallback;
import com.group5.tindaone.databinding.ActivityPendingRequestsBinding;
import com.group5.tindaone.model.AppUser;
import com.group5.tindaone.model.PendingRequest;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Admin: pending requests of all Tinderas.
 * Tindera: her own requests, split into Pending / Approved / Declined tabs.
 */
public class PendingRequestsActivity extends AppCompatActivity implements PendingRequestAdapter.Listener {

    private static final int TAB_PENDING = 0;
    private static final int TAB_APPROVED = 1;
    private static final int TAB_DECLINED = 2;

    private ActivityPendingRequestsBinding b;
    private final CatalogRepository catalogRepository = new CatalogRepository();
    private PendingRequestAdapter adapter;
    private ListenerRegistration registration;
    private AppUser currentUser;
    private final List<PendingRequest> all = new ArrayList<>();
    private int tab = TAB_PENDING;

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

                if (!admin) {
                    b.toggleRequests.setVisibility(View.VISIBLE);
                    b.toggleRequests.addOnButtonCheckedListener((group, checkedId, isChecked) -> {
                        if (!isChecked) return;
                        if (checkedId == R.id.btnTabApproved) tab = TAB_APPROVED;
                        else if (checkedId == R.id.btnTabDeclined) tab = TAB_DECLINED;
                        else tab = TAB_PENDING;
                        updateTabStyles(checkedId);
                        showTab();
                    });
                    b.toggleRequests.check(R.id.btnTabPending);
                    updateTabStyles(R.id.btnTabPending);
                }
                loadRequests();
            }
            @Override public void onError(String message) {
                Toast.makeText(PendingRequestsActivity.this, message, Toast.LENGTH_LONG).show();
            }
        });
    }

    private void updateTabStyles(int checkedId) {
        if (b == null) return;
        MaterialButton[] tabs = {b.btnTabPending, b.btnTabApproved, b.btnTabDeclined};
        for (MaterialButton tabBtn : tabs) {
            boolean active = tabBtn.getId() == checkedId;
            if (active) {
                tabBtn.setBackgroundColor(0xFF1F6F4A); // Darker green
                tabBtn.setTextColor(Color.WHITE);
            } else {
                tabBtn.setBackgroundColor(0xFFEAF2EE); // Soft mint tint
                tabBtn.setTextColor(0xFF1F6F4A); // Dark green text
            }
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        // The listener is removed in onStop, so start it again when we come back.
        if (currentUser != null && adapter != null) loadRequests();
    }

    private void loadRequests() {
        if (currentUser == null) return;
        if (registration != null) registration.remove();

        Query query = FirebaseFirestore.getInstance().collection("requests");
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
            List<DocumentSnapshot> docs = new ArrayList<>(snapshot.getDocuments());
            Collections.sort(docs, (x, y) -> Long.compare(millis(y), millis(x)));   // newest first

            all.clear();
            for (DocumentSnapshot doc : docs) {
                PendingRequest req = doc.toObject(PendingRequest.class);
                if (req != null) {
                    req.setId(doc.getId());
                    all.add(req);
                }
            }
            showTab();
        });
    }

    private static long millis(DocumentSnapshot d) {
        Date t = d.getDate("createdAt");
        return t == null ? Long.MAX_VALUE : t.getTime();   // null = just created on this phone
    }

    private void showTab() {
        if (adapter == null || currentUser == null) return;

        if (currentUser.isAdmin()) {
            adapter.submit(all);
            b.tvEmpty.setText("No pending product requests.");
            b.tvEmpty.setVisibility(all.isEmpty() ? View.VISIBLE : View.GONE);
            return;
        }

        int pending = 0, approved = 0, declined = 0;
        List<PendingRequest> shown = new ArrayList<>();
        for (PendingRequest r : all) {
            String s = r.getStatus();
            if ("approved".equals(s)) {
                approved++;
                if (tab == TAB_APPROVED) shown.add(r);
            } else if ("declined".equals(s) || "rejected".equals(s)) {
                declined++;
                if (tab == TAB_DECLINED) shown.add(r);
            } else {
                pending++;
                if (tab == TAB_PENDING) shown.add(r);
            }
        }

        b.btnTabPending.setText("Pending (" + pending + ")");
        b.btnTabApproved.setText("Approved (" + approved + ")");
        b.btnTabDeclined.setText("Declined (" + declined + ")");

        adapter.submit(shown);
        String empty = tab == TAB_APPROVED ? "No approved requests yet."
                : tab == TAB_DECLINED ? "No declined requests."
                : "You have no pending requests.";
        b.tvEmpty.setText(empty);
        b.tvEmpty.setVisibility(shown.isEmpty() ? View.VISIBLE : View.GONE);
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (registration != null) registration.remove();
        registration = null;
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
                Toast.makeText(PendingRequestsActivity.this, "Request Approved", Toast.LENGTH_SHORT).show();
            }

            @Override
            public void onError(String message) {
                Toast.makeText(PendingRequestsActivity.this, message, Toast.LENGTH_LONG).show();
            }
        };

        if ("price_change".equals(request.getType())) {
            catalogRepository.approvePriceChangeRequest(request.getId(), currentUser, callback);
        } else {
            catalogRepository.approveRequest(request.getId(), request.getProductData(), currentUser, callback);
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
                                Toast.makeText(PendingRequestsActivity.this, "Request Declined", Toast.LENGTH_SHORT).show();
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
        if (currentUser == null) return;
        if ("price_change".equals(request.getType())) {
            editPriceChange(request);
            return;
        }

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

                    saveEdit(request, finalData);
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    /** A price-change request only has a product and a new price, so only the price can be edited. */
    private void editPriceChange(PendingRequest request) {
        Map<String, Object> data = request.getProductData() != null
                ? new HashMap<>(request.getProductData()) : new HashMap<>();

        final EditText etNewPrice = new EditText(this);
        etNewPrice.setHint("New price");
        etNewPrice.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        Object current = data.get("newPrice");
        etNewPrice.setText(current == null ? "" : String.valueOf(current));

        LinearLayout layout = new LinearLayout(this);
        layout.setPadding(32, 32, 32, 32);
        layout.addView(etNewPrice);

        Object name = data.get("productName");
        new AlertDialog.Builder(this)
                .setTitle("Edit Price Request")
                .setMessage(name == null ? "" : String.valueOf(name))
                .setView(layout)
                .setPositiveButton("Save", (d, w) -> {
                    double price;
                    try {
                        price = Double.parseDouble(etNewPrice.getText().toString().trim());
                        if (price < 0) throw new NumberFormatException();
                    } catch (NumberFormatException e) {
                        Toast.makeText(this, "Enter a valid price, e.g. 15.50", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    data.put("newPrice", price);
                    saveEdit(request, data);
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void saveEdit(PendingRequest request, Map<String, Object> data) {
        catalogRepository.updateRequest(request.getId(), data, currentUser, new RepoCallback<Void>() {
            @Override public void onSuccess(Void result) {
                Toast.makeText(PendingRequestsActivity.this, "Request Updated", Toast.LENGTH_SHORT).show();
                loadRequests();
            }
            @Override public void onError(String message) {
                Toast.makeText(PendingRequestsActivity.this, message, Toast.LENGTH_LONG).show();
            }
        });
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
