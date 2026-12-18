package com.group5.tindaone.ui.restock;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.os.Bundle;
import android.text.InputType;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;
import com.group5.tindaone.R;
import com.group5.tindaone.data.ProductRepository;
import com.group5.tindaone.databinding.FragmentRestockBinding;
import com.group5.tindaone.model.AppUser;
import com.group5.tindaone.model.Product;
import com.group5.tindaone.model.RestockItem;
import com.group5.tindaone.ui.main.MainActivity;
import com.group5.tindaone.ui.main.MainViewModel;

import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Restock tab: live list of low-stock items (Admin and Tindera). */
public class RestockFragment extends Fragment implements RestockAdapter.Listener {

    private FragmentRestockBinding b;
    private final RestockAdapter adapter = new RestockAdapter(this);
    private final FirebaseFirestore db = FirebaseFirestore.getInstance();
    private ListenerRegistration registration;
    private List<RestockItem> items = new ArrayList<>();
    private AppUser user;

    private final ActivityResultLauncher<String> createPdf = registerForActivityResult(
            new ActivityResultContracts.CreateDocument("application/pdf"), uri -> {
                if (uri == null) return;
                try {
                    RestockPdf.write(requireContext(), uri, toBuy(), today());
                    toast("PDF saved");
                } catch (IOException | RuntimeException e) {
                    toast("Could not save the PDF.");
                }
            });

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        b = FragmentRestockBinding.inflate(inflater, container, false);
        return b.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        b.recycler.setLayoutManager(new LinearLayoutManager(requireContext()));
        b.recycler.setAdapter(adapter);

        b.btnBack.setOnClickListener(v -> {
            if (requireActivity() instanceof MainActivity) {
                ((MainActivity) requireActivity()).selectTab(R.id.nav_home);
            }
        });

        MainViewModel main = new ViewModelProvider(requireActivity()).get(MainViewModel.class);
        main.getUser().observe(getViewLifecycleOwner(), u -> user = u);

        b.btnCopy.setOnClickListener(v -> copyList());
        b.btnPdf.setOnClickListener(v -> savePdf());
    }

    @Override
    public void onStart() {
        super.onStart();
        registration = db.collection("replenishment").addSnapshotListener((snap, e) -> {
            if (b == null) return;
            if (e != null || snap == null) {
                b.tvEmpty.setText("Could not load the restock list. Check your connection.");
                b.tvEmpty.setVisibility(View.VISIBLE);
                return;
            }
            List<RestockItem> list = new ArrayList<>();
            for (DocumentSnapshot d : snap.getDocuments()) {
                RestockItem r = d.toObject(RestockItem.class);
                if (r == null) continue;
                r.setBarcode(d.getId());
                list.add(r);
            }
            // to-buy items first, then by name
            Collections.sort(list, (x, y) -> {
                if (x.isBought() != y.isBought()) return x.isBought() ? 1 : -1;
                return x.getProductName().compareToIgnoreCase(y.getProductName());
            });
            items = list;
            adapter.submit(list);

            int open = toBuy().size();
            b.tvSummary.setText(open + " to buy \u00B7 " + (list.size() - open) + " bought");
            b.tvEmpty.setText("Nothing to restock. All items are above their alert level.");
            b.tvEmpty.setVisibility(list.isEmpty() ? View.VISIBLE : View.GONE);
        });
    }

    @Override
    public void onStop() {
        super.onStop();
        if (registration != null) registration.remove();
    }

    // ---------------------------------------------------------- list actions

    @Override
    public void onToggleBought(RestockItem item) {
        boolean nowBought = !item.isBought();
        Map<String, Object> update = new HashMap<>();
        update.put("status", nowBought ? "bought" : "pending");
        update.put("boughtBy", nowBought && user != null ? user.getUid() : null);
        update.put("boughtAt", nowBought ? FieldValue.serverTimestamp() : null);
        db.collection("replenishment").document(item.getBarcode()).update(update)
                .addOnFailureListener(e -> {
                    toast("Could not update. Check your connection.");
                    adapter.submit(items);   // put the checkbox back
                });
    }

    @Override
    public void onAddStock(RestockItem item) {
        if (user == null) {
            toast("Still loading your profile. Try again.");
            return;
        }
        EditText input = new EditText(requireContext());
        input.setInputType(InputType.TYPE_CLASS_NUMBER);
        input.setText(String.valueOf(item.getSuggestedQty()));
        input.setSelectAllOnFocus(true);

        int pad = (int) (20 * getResources().getDisplayMetrics().density);
        FrameLayout box = new FrameLayout(requireContext());
        box.setPadding(pad, pad / 2, pad, 0);
        box.addView(input);

        new AlertDialog.Builder(requireContext())
                .setTitle(item.getProductName())
                .setMessage("How many did you receive?")
                .setView(box)
                .setPositiveButton("Add stock", (d, w) -> {
                    int qty;
                    try {
                        qty = Integer.parseInt(input.getText().toString().trim());
                    } catch (NumberFormatException e) {
                        qty = 0;
                    }
                    if (qty <= 0) {
                        toast("Enter a number above 0");
                        return;
                    }
                    addStock(item, qty);
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void addStock(RestockItem item, int qty) {
        new ProductRepository().adjustStock(item.getBarcode(), qty, user,
                new ProductRepository.Callback<Product>() {
                    @Override public void onSuccess(@Nullable Product updated) {
                        toast("Stock updated");
                    }
                    @Override public void onError(@NonNull Exception e) {
                        toast(e.getMessage() != null ? e.getMessage() : "Could not update the stock.");
                    }
                });
    }

    // ------------------------------------------------------ copy and PDF

    private List<RestockItem> toBuy() {
        List<RestockItem> open = new ArrayList<>();
        for (RestockItem r : items) if (!r.isBought()) open.add(r);
        return open;
    }

    private void copyList() {
        List<RestockItem> open = toBuy();
        if (open.isEmpty()) {
            toast("Nothing to buy right now.");
            return;
        }
        StringBuilder sb = new StringBuilder("TindaOne restock list - ").append(today()).append("\n\n");
        for (RestockItem r : open) {
            sb.append("[ ] ").append(r.getProductName())
                    .append(" - buy ").append(r.getSuggestedQty())
                    .append(" (stock ").append(r.getCurrentStock()).append(")\n");
        }
        ClipboardManager cm = (ClipboardManager)
                requireContext().getSystemService(Context.CLIPBOARD_SERVICE);
        cm.setPrimaryClip(ClipData.newPlainText("TindaOne restock list", sb.toString()));
        toast("List copied");
    }

    private void savePdf() {
        if (toBuy().isEmpty()) {
            toast("Nothing to buy right now.");
            return;
        }
        String date = new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
        createPdf.launch("TindaOne-restock-" + date + ".pdf");
    }

    private String today() {
        return new SimpleDateFormat("MMM d, yyyy", Locale.US).format(new Date());
    }

    private void toast(String message) {
        if (getContext() != null) Toast.makeText(getContext(), message, Toast.LENGTH_SHORT).show();
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        b = null;
    }
}