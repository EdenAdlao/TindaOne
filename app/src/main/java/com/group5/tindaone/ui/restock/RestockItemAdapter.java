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
 * Category headers show a checkbox to bulk-select all items in that category when open/editable.
 * Individual items show a checkbox when open/editable.
 * Fully static and read-only (checkboxes hidden) when archived.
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
        private final String categoryName;
        private final RestockItem item;

        public static Entry header(String title, String categoryName) { return new Entry(true, title, categoryName, null); }
        public static Entry item(RestockItem item) { return new Entry(false, null, null, item); }

        private Entry(boolean isHeader, String headerTitle, String categoryName, RestockItem item) {
            this.isHeader = isHeader;
            this.headerTitle = headerTitle;
            this.categoryName = categoryName;
            this.item = item;
        }

        public boolean isHeader() { return isHeader; }
        public String getHeaderTitle() { return headerTitle; }
        public String getCategoryName() { return categoryName; }
        public RestockItem getItem() { return item; }
    }

    private final List<Entry> entries = new ArrayList<>();
    private final Map<String, List<RestockItem>> groupedItems = new LinkedHashMap<>();
    private final Map<String, Integer> pendingQty = new HashMap<>();
    private final Map<String, Runnable> scheduled = new HashMap<>();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Listener listener;
    private boolean editable = true;

    public RestockItemAdapter(Listener listener) { this.listener = listener; }

    public void setEditable(boolean editable) {
        if (this.editable != editable) {
            this.editable = editable;
            notifyDataSetChanged();
        }
    }

    public void selectAll(boolean bought) {
        if (!editable) return;
        for (List<RestockItem> catItems : groupedItems.values()) {
            for (RestockItem it : catItems) {
                it.setBought(bought);
                it.setBoughtQty(bought ? effectiveQty(it) : 0);
            }
        }
        notifyDataSetChanged();
        if (listener != null) listener.onItemTicked();
    }

    public void toggleCategorySelection(List<RestockItem> catItems) {
        if (!editable) return;
        boolean allBought = true;
        for (RestockItem it : catItems) {
            if (!it.getBought()) {
                allBought = false;
                break;
            }
        }
        boolean nextState = !allBought;
        for (RestockItem it : catItems) {
            it.setBought(nextState);
            it.setBoughtQty(nextState ? effectiveQty(it) : 0);
        }
        notifyDataSetChanged();
        if (listener != null) listener.onItemTicked();
    }

    public void submit(List<RestockItem> list) {
        pendingQty.keySet().retainAll(scheduled.keySet());

        groupedItems.clear();
        for (RestockItem it : list) {
            String cat = it.getCategory() == null || it.getCategory().trim().isEmpty()
                    ? "Uncategorized" : it.getCategory().trim();
            if (!groupedItems.containsKey(cat)) {
                groupedItems.put(cat, new ArrayList<>());
            }
            List<RestockItem> groupList = groupedItems.get(cat);
            if (groupList != null) groupList.add(it);
        }

        entries.clear();
        for (Map.Entry<String, List<RestockItem>> e : groupedItems.entrySet()) {
            String catName = e.getKey();
            List<RestockItem> items = e.getValue();
            entries.add(Entry.header(catName + " (" + items.size() + ")", catName));
            for (RestockItem it : items) {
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
        if (!editable) return;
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
            HeaderVH vh = (HeaderVH) holder;
            vh.b.tvHeader.setText(entry.getHeaderTitle());
            List<RestockItem> catItems = groupedItems.get(entry.getCategoryName());
            if (editable && catItems != null && !catItems.isEmpty()) {
                vh.b.cbCategory.setVisibility(View.VISIBLE);
                boolean allBought = true;
                for (RestockItem it : catItems) {
                    if (!it.getBought()) {
                        allBought = false;
                        break;
                    }
                }
                vh.b.cbCategory.setChecked(allBought);
                vh.b.cbCategory.setOnClickListener(v -> toggleCategorySelection(catItems));
            } else {
                vh.b.cbCategory.setVisibility(View.GONE);
            }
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

        b.cbBought.setVisibility(editable ? View.VISIBLE : View.GONE);
        b.cbBought.setChecked(bought);
        b.cbBought.setEnabled(editable);
        b.cbBought.setOnClickListener(v -> {
            if (!editable) return;
            boolean isChecked = b.cbBought.isChecked();
            item.setBought(isChecked);
            if (isChecked) {
                item.setBoughtQty(effectiveQty(item));
            } else {
                item.setBoughtQty(0);
            }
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
            String info = "QTY: " + (item.getBoughtQty() > 0 ? item.getBoughtQty() : effectiveQty(item));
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
