package com.group5.tindaone.ui.restock;

import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.group5.tindaone.databinding.ItemRestockItemBinding;
import com.group5.tindaone.databinding.ItemSectionHeaderBinding;
import com.group5.tindaone.model.RestockItem;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Items inside one restock list, grouped by category.
 * Ticking a checkbox locally checks/unchecks the item.
 * Stock updates happen atomically when the list is finished.
 */
public class RestockItemAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

    public interface Listener {
        void onQtyChanged(RestockItem item, int qty);
        void onRemove(RestockItem item);
        void onItemTicked();
    }

    private static final int TYPE_HEADER = 0;
    private static final int TYPE_ITEM = 1;
    private static final long DEBOUNCE_MS = 500;
    private static final int MAX_QTY = 9999;

    public static class Entry {
        private final boolean isHeader;
        private final String headerTitle;
        private final RestockItem item;

        public static Entry header(String title) { return new Entry(true, title, null); }
        public static Entry item(RestockItem item) { return new Entry(false, null, item); }

        private Entry(boolean isHeader, String headerTitle, RestockItem item) {
            this.isHeader = isHeader;
            this.headerTitle = headerTitle;
            this.item = item;
        }

        public boolean isHeader() { return isHeader; }
        public String getHeaderTitle() { return headerTitle; }
        public RestockItem getItem() { return item; }
    }

    private final List<Entry> entries = new ArrayList<>();
    private final Map<String, Integer> pendingQty = new HashMap<>();     // shown while a write is waiting
    private final Map<String, Runnable> scheduled = new HashMap<>();     // debounced writes
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Listener listener;
    private boolean editable = true;

    public RestockItemAdapter(Listener listener) { this.listener = listener; }

    public void setEditable(boolean editable) { this.editable = editable; }

    public void submit(List<RestockItem> list) {
        pendingQty.keySet().retainAll(scheduled.keySet());

        Map<String, List<RestockItem>> grouped = new LinkedHashMap<>();
        for (RestockItem it : list) {
            String cat = it.getCategory() == null || it.getCategory().trim().isEmpty()
                    ? "Uncategorized" : it.getCategory().trim();
            if (!grouped.containsKey(cat)) {
                grouped.put(cat, new ArrayList<>());
            }
            List<RestockItem> groupList = grouped.get(cat);
            if (groupList != null) {
                groupList.add(it);
            }
        }

        entries.clear();
        for (Map.Entry<String, List<RestockItem>> e : grouped.entrySet()) {
            entries.add(Entry.header(e.getKey() + " (" + e.getValue().size() + ")"));
            for (RestockItem it : e.getValue()) {
                entries.add(Entry.item(it));
            }
        }
        notifyDataSetChanged();
    }

    public void flushPending() {
        for (Runnable r : new ArrayList<>(scheduled.values())) {
            handler.removeCallbacks(r);
            r.run();
        }
    }

    public int effectiveQty(RestockItem item) {
        Integer pending = pendingQty.get(item.getBarcode());
        return pending != null ? pending : item.getQtyToBuy();
    }

    private void changeQty(RestockItem item, int delta, int position) {
        String key = item.getBarcode();
        int current = effectiveQty(item);
        int next = Math.max(1, Math.min(MAX_QTY, current + delta));
        if (next == current) return;

        item.setQtyToBuy(next);
        pendingQty.put(key, next);
        Runnable old = scheduled.get(key);
        if (old != null) handler.removeCallbacks(old);
        Runnable write = () -> {
            scheduled.remove(key);
            listener.onQtyChanged(item, next);
        };
        scheduled.put(key, write);
        handler.postDelayed(write, DEBOUNCE_MS);
        notifyItemChanged(position);
    }

    @Override
    public int getItemViewType(int position) {
        return entries.get(position).isHeader() ? TYPE_HEADER : TYPE_ITEM;
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        LayoutInflater inflater = LayoutInflater.from(parent.getContext());
        if (viewType == TYPE_HEADER) {
            return new HeaderVH(ItemSectionHeaderBinding.inflate(inflater, parent, false));
        }
        return new ItemVH(ItemRestockItemBinding.inflate(inflater, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        Entry entry = entries.get(position);
        if (entry.isHeader()) {
            ((HeaderVH) holder).b.tvHeader.setText(entry.getHeaderTitle());
            return;
        }

        ItemVH vh = (ItemVH) holder;
        RestockItem item = entry.getItem();
        ItemRestockItemBinding b = vh.b;
        boolean bought = item.getBought();
        boolean canEdit = editable && !bought;

        b.tvName.setText(item.getName());
        String category = item.getCategory() == null || item.getCategory().trim().isEmpty()
                ? "No category" : item.getCategory().trim();
        b.tvDetails.setText(category);

        b.cbBought.setChecked(bought);
        b.cbBought.setEnabled(editable);
        b.cbBought.setOnClickListener(v -> {
            boolean isChecked = b.cbBought.isChecked();
            item.setBought(isChecked);
            if (isChecked) {
                item.setBoughtQty(effectiveQty(item));
            } else {
                item.setBoughtQty(0);
            }
            notifyItemChanged(position);
            if (listener != null) listener.onItemTicked();
        });

        b.layoutStepper.setVisibility(canEdit ? View.VISIBLE : View.GONE);
        b.tvQty.setText(String.valueOf(effectiveQty(item)));
        b.btnMinus.setOnClickListener(v -> {
            int pos = holder.getBindingAdapterPosition();
            if (pos != RecyclerView.NO_POSITION) changeQty(item, -1, pos);
        });
        b.btnPlus.setOnClickListener(v -> {
            int pos = holder.getBindingAdapterPosition();
            if (pos != RecyclerView.NO_POSITION) changeQty(item, 1, pos);
        });
        b.btnRemove.setOnClickListener(v -> listener.onRemove(item));

        if (bought) {
            String info = "Marked bought: " + (item.getBoughtQty() > 0 ? item.getBoughtQty() : effectiveQty(item));
            b.tvBoughtInfo.setText(info);
            b.tvBoughtInfo.setVisibility(View.VISIBLE);
        } else if (!editable) {
            b.tvBoughtInfo.setText("Not bought \u00B7 planned " + item.getQtyToBuy());
            b.tvBoughtInfo.setVisibility(View.VISIBLE);
        } else {
            b.tvBoughtInfo.setVisibility(View.GONE);
        }
    }

    @Override
    public int getItemCount() { return entries.size(); }

    static class HeaderVH extends RecyclerView.ViewHolder {
        final ItemSectionHeaderBinding b;
        HeaderVH(ItemSectionHeaderBinding b) { super(b.getRoot()); this.b = b; }
    }

    static class ItemVH extends RecyclerView.ViewHolder {
        final ItemRestockItemBinding b;
        ItemVH(ItemRestockItemBinding b) { super(b.getRoot()); this.b = b; }
    }
}
