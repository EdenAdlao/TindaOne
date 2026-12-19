package com.group5.tindaone.ui.restock;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.group5.tindaone.databinding.ItemRestockListBinding;
import com.group5.tindaone.model.RestockList;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Used for both the "Open lists" and the "Archive" views. Supports multi-selection mode. */
public class RestockListAdapter extends RecyclerView.Adapter<RestockListAdapter.VH> {

    public interface Listener {
        void onOpen(RestockList list);
        void onListLongClick(RestockList list);
        void onSelectionChanged();
    }

    private final List<RestockList> items = new ArrayList<>();
    private final Set<String> selectedIds = new HashSet<>();
    private final Listener listener;
    private final SimpleDateFormat dateFormat = new SimpleDateFormat("MMM dd, h:mm a", Locale.getDefault());
    private boolean selectionMode = false;

    public RestockListAdapter(Listener listener) { this.listener = listener; }

    public void setSelectionMode(boolean mode) {
        if (this.selectionMode != mode) {
            this.selectionMode = mode;
            if (!mode) selectedIds.clear();
            notifyDataSetChanged();
            if (listener != null) listener.onSelectionChanged();
        }
    }

    public boolean isSelectionMode() {
        return selectionMode;
    }

    public Set<String> getSelectedIds() {
        return selectedIds;
    }

    public List<RestockList> getSelectedLists() {
        List<RestockList> selected = new ArrayList<>();
        for (RestockList l : items) {
            if (selectedIds.contains(l.getId())) {
                selected.add(l);
            }
        }
        return selected;
    }

    public void toggleSelection(String id) {
        if (selectedIds.contains(id)) {
            selectedIds.remove(id);
        } else {
            selectedIds.add(id);
        }
        notifyDataSetChanged();
        if (listener != null) listener.onSelectionChanged();
    }

    public void clearSelection() {
        selectedIds.clear();
        notifyDataSetChanged();
        if (listener != null) listener.onSelectionChanged();
    }

    public void submit(List<RestockList> list) {
        items.clear();
        items.addAll(list);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new VH(ItemRestockListBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull VH holder, int position) {
        RestockList l = items.get(position);
        ItemRestockListBinding b = holder.b;
        boolean done = l.isDone();

        b.tvName.setText(l.displayName());
        b.tvStatus.setText(done ? "DONE" : "OPEN");
        b.tvStatus.setTextColor(done ? 0xFF5F6B63 : 0xFF1F6F4A);

        String info;
        if (done) {
            info = l.getBoughtCount() + " of " + l.getItemCount() + " bought";
            if (l.getCompletedAt() != null) info += " \u00B7 finished " + dateFormat.format(l.getCompletedAt());
        } else {
            info = l.getItemCount() + " items \u00B7 " + l.getBoughtCount() + " bought";
            String by = l.getCreatedByName();
            if (by != null && !by.isEmpty()) info += " \u00B7 by " + by;
        }
        b.tvInfo.setText(info);

        if (selectionMode) {
            b.checkbox.setVisibility(View.VISIBLE);
            b.checkbox.setChecked(selectedIds.contains(l.getId()));
        } else {
            b.checkbox.setVisibility(View.GONE);
            b.checkbox.setChecked(false);
        }

        b.getRoot().setOnClickListener(v -> {
            if (selectionMode) {
                toggleSelection(l.getId());
            } else {
                if (listener != null) listener.onOpen(l);
            }
        });

        b.getRoot().setOnLongClickListener(v -> {
            if (!done && !selectionMode) {
                if (listener != null) listener.onListLongClick(l);
                return true;
            }
            return false;
        });

        b.checkbox.setOnClickListener(v -> toggleSelection(l.getId()));
    }

    @Override
    public int getItemCount() { return items.size(); }

    static class VH extends RecyclerView.ViewHolder {
        final ItemRestockListBinding b;
        VH(ItemRestockListBinding b) { super(b.getRoot()); this.b = b; }
    }
}
