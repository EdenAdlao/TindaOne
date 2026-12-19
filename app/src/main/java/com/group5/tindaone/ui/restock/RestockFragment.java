package com.group5.tindaone.ui.restock;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.group5.tindaone.R;
import com.group5.tindaone.data.RepoCallback;
import com.group5.tindaone.data.RestockRepository;
import com.group5.tindaone.databinding.FragmentRestockBinding;
import com.group5.tindaone.model.AppUser;
import com.group5.tindaone.model.Product;
import com.group5.tindaone.model.RestockList;
import com.group5.tindaone.ui.main.MainActivity;
import com.group5.tindaone.ui.main.MainViewModel;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Restock tab with three views:
 *  Low stock  - live low-stock products; tick several and tap "Create list".
 *  Open lists - lists being shopped; open one to tick what was bought. Supports multi-selection & deletion.
 *  Archive    - finished, read-only lists.
 */
public class RestockFragment extends Fragment {

    private static final int TAB_LOW = 0;
    private static final int TAB_OPEN = 1;
    private static final int TAB_ARCHIVE = 2;

    private FragmentRestockBinding b;
    private final RestockRepository repository = new RestockRepository();
    private LowStockAdapter lowAdapter;
    private RestockListAdapter listAdapter;

    private AppUser user;
    private int tab = TAB_LOW;
    private boolean creating = false;
    private String error;

    private List<Product> low = new ArrayList<>();
    private List<RestockList> open = new ArrayList<>();
    private List<RestockList> done = new ArrayList<>();
    private final Map<String, String> inOpenList = new HashMap<>();   // barcode -> open list name

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        b = FragmentRestockBinding.inflate(inflater, container, false);
        return b.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        lowAdapter = new LowStockAdapter((selected, total) -> updateCreateButton());
        listAdapter = new RestockListAdapter(new RestockListAdapter.Listener() {
            @Override
            public void onOpen(RestockList list) {
                openList(list.getId());
            }

            @Override
            public void onListLongClick(RestockList list) {
                listAdapter.setSelectionMode(true);
                listAdapter.toggleSelection(list.getId());
                updateListSelectionUi();
            }

            @Override
            public void onSelectionChanged() {
                updateListSelectionUi();
            }
        });
        b.recycler.setLayoutManager(new LinearLayoutManager(requireContext()));

        b.btnBack.setOnClickListener(v -> {
            if (requireActivity() instanceof MainActivity) {
                ((MainActivity) requireActivity()).selectTab(R.id.nav_home);
            }
        });

        MainViewModel main = new ViewModelProvider(requireActivity()).get(MainViewModel.class);
        main.getUser().observe(getViewLifecycleOwner(), u -> {
            user = u;
            updateCreateButton();
        });

        RestockViewModel vm = new ViewModelProvider(this).get(RestockViewModel.class);
        vm.getLowStock().observe(getViewLifecycleOwner(), list -> { low = list; refresh(); });
        vm.getOpenLists().observe(getViewLifecycleOwner(), list -> {
            open = list;
            inOpenList.clear();
            for (RestockList l : open) {
                for (String barcode : l.getBarcodes()) inOpenList.put(barcode, l.displayName());
            }
            refresh();
        });
        vm.getDoneLists().observe(getViewLifecycleOwner(), list -> { done = list; refresh(); });
        vm.getError().observe(getViewLifecycleOwner(), message -> { error = message; refresh(); });

        b.toggleTabs.addOnButtonCheckedListener((group, checkedId, isChecked) -> {
            if (!isChecked) return;
            listAdapter.setSelectionMode(false);
            if (checkedId == R.id.btnTabLow) tab = TAB_LOW;
            else if (checkedId == R.id.btnTabOpen) tab = TAB_OPEN;
            else tab = TAB_ARCHIVE;
            refresh();
        });
        b.toggleTabs.check(R.id.btnTabLow);

        b.cbSelectAll.setOnClickListener(v -> lowAdapter.selectAll(b.cbSelectAll.isChecked()));
        b.btnCreate.setOnClickListener(v -> onCreateClicked());

        b.btnCancelSelection.setOnClickListener(v -> listAdapter.setSelectionMode(false));

        b.btnDeleteSelected.setOnClickListener(v -> {
            List<RestockList> selected = listAdapter.getSelectedLists();
            if (selected.isEmpty()) return;
            if (user == null) {
                Toast.makeText(requireContext(), "User profile loading, please wait", Toast.LENGTH_SHORT).show();
                return;
            }
            new AlertDialog.Builder(requireContext())
                    .setTitle("Delete " + selected.size() + " list(s)?")
                    .setMessage("Are you sure you want to delete the selected open restock list(s)?")
                    .setPositiveButton("Delete", (dialog, which) -> {
                        for (RestockList l : selected) {
                            repository.deleteList(l.getId(), l.displayName(), user, new RepoCallback<Void>() {
                                @Override public void onSuccess(Void res) {}
                                @Override public void onError(String msg) {
                                    Toast.makeText(requireContext(), msg, Toast.LENGTH_SHORT).show();
                                }
                            });
                        }
                        Toast.makeText(requireContext(), "Deleted selected list(s)", Toast.LENGTH_SHORT).show();
                        listAdapter.setSelectionMode(false);
                    })
                    .setNegativeButton("Cancel", null)
                    .show();
        });
    }

    private void updateListSelectionUi() {
        if (b == null) return;
        boolean inSelection = tab == TAB_OPEN && listAdapter.isSelectionMode();
        int count = listAdapter.getSelectedIds().size();

        b.layoutSelectionActions.setVisibility(inSelection ? View.VISIBLE : View.GONE);
        b.tvSelectedCount.setText(count + " selected");
    }

    // ---------------------------------------------------------------- screen

    private void refresh() {
        if (b == null) return;

        b.btnTabLow.setText("Low stock (" + low.size() + ")");
        b.btnTabOpen.setText("Open (" + open.size() + ")");
        b.btnTabArchive.setText("Archive");

        boolean isLow = tab == TAB_LOW;
        b.btnCreate.setVisibility(isLow ? View.VISIBLE : View.GONE);
        b.cbSelectAll.setVisibility(isLow && !low.isEmpty() ? View.VISIBLE : View.GONE);

        String emptyText;
        int count;
        if (tab == TAB_LOW) {
            if (b.recycler.getAdapter() != lowAdapter) b.recycler.setAdapter(lowAdapter);
            lowAdapter.setInOpenList(inOpenList);
            lowAdapter.submit(low);
            int out = 0;
            for (Product p : low) if (p.getStock() <= 0) out++;
            b.tvSummary.setText(low.isEmpty() ? "Nothing needs restocking"
                    : low.size() + " items need restocking \u00B7 " + out + " out of stock");
            emptyText = "All stocked up! Items show up here when they run low.";
            count = low.size();
        } else if (tab == TAB_OPEN) {
            if (b.recycler.getAdapter() != listAdapter) b.recycler.setAdapter(listAdapter);
            listAdapter.submit(open);
            b.tvSummary.setText(open.size() == 1 ? "1 open list" : open.size() + " open lists");
            emptyText = "No open lists yet. Pick items on the Low stock tab and tap Create list.";
            count = open.size();
        } else {
            if (b.recycler.getAdapter() != listAdapter) b.recycler.setAdapter(listAdapter);
            listAdapter.submit(done);
            b.tvSummary.setText(done.size() == 1 ? "1 finished list" : done.size() + " finished lists");
            emptyText = "No finished lists yet. Finished lists are kept here, read-only.";
            count = done.size();
        }

        b.tvEmpty.setText(error != null ? error : emptyText);
        b.tvEmpty.setVisibility(error != null || count == 0 ? View.VISIBLE : View.GONE);
        updateCreateButton();
        updateListSelectionUi();
    }

    private void updateCreateButton() {
        if (b == null || lowAdapter == null) return;
        int n = lowAdapter.getSelectedCount();
        b.btnCreate.setText(n > 0 ? "Create list (" + n + ")" : "Create list");
        b.btnCreate.setEnabled(n > 0 && user != null && !creating);
        b.cbSelectAll.setChecked(n > 0 && n == low.size());
    }

    // ----------------------------------------------------------- create list

    private void onCreateClicked() {
        if (user == null || creating) return;
        List<Product> chosen = lowAdapter.getSelectedProducts();
        if (chosen.isEmpty()) return;

        List<Product> conflicts = new ArrayList<>();
        for (Product p : chosen) if (inOpenList.containsKey(p.getBarcode())) conflicts.add(p);
        if (conflicts.isEmpty()) {
            createList(chosen);
            return;
        }

        StringBuilder sb = new StringBuilder();
        for (Product p : conflicts) {
            sb.append("\u2022 ").append(p.getName())
                    .append(" (").append(inOpenList.get(p.getBarcode())).append(")\n");
        }
        sb.append("\nAdding them again may mean buying them twice.");
        List<Product> withoutConflicts = new ArrayList<>(chosen);
        withoutConflicts.removeAll(conflicts);

        AlertDialog.Builder dialog = new AlertDialog.Builder(requireContext())
                .setTitle("Already on an open list")
                .setMessage(sb.toString())
                .setPositiveButton("Add anyway", (d, w) -> createList(chosen))
                .setNegativeButton("Cancel", null);
        if (!withoutConflicts.isEmpty()) {
            dialog.setNeutralButton("Skip them", (d, w) -> createList(withoutConflicts));
        }
        dialog.show();
    }

    private void createList(List<Product> products) {
        creating = true;
        updateCreateButton();
        repository.createList(products, user, new RepoCallback<String>() {
            @Override public void onSuccess(String listId) {
                creating = false;
                if (!isAdded() || b == null) return;
                lowAdapter.clearSelection();
                Toast.makeText(requireContext(), "List created", Toast.LENGTH_SHORT).show();
                b.toggleTabs.check(R.id.btnTabOpen);
                openList(listId);   // jump straight in so quantities can be reviewed
            }
            @Override public void onError(String message) {
                creating = false;
                if (!isAdded() || b == null) return;
                updateCreateButton();
                Toast.makeText(requireContext(), message, Toast.LENGTH_LONG).show();
            }
        });
    }

    private void openList(String listId) {
        startActivity(new Intent(requireContext(), RestockListActivity.class)
                .putExtra(RestockListActivity.EXTRA_LIST_ID, listId));
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        b = null;
    }
}
