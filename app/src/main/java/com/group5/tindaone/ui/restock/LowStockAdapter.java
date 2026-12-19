package com.group5.tindaone.ui.restock;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.group5.tindaone.data.RestockRepository;
import com.group5.tindaone.databinding.ItemLowStockBinding;
import com.group5.tindaone.databinding.ItemSectionHeaderBinding;
import com.group5.tindaone.model.Product;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Low-stock and manually restocked products grouped as "Out of stock" / "Running low" / "Stocked", with multi-select checkboxes. */
public class LowStockAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

    public interface Listener {
        void onSelectionChanged(int selected, int total);
    }

    private static final int TYPE_HEADER = 0;
    private static final int TYPE_ITEM = 1;
    private static final int COLOR_OUT = 0xFFB3261E;
    private static final int COLOR_LOW = 0xFFB26A00;
    private static final int COLOR_STOCKED = 0xFF1F6F4A;

    private final List<Object> rows = new ArrayList<>();      // String header or Product
    private final List<Product> products = new ArrayList<>();
    private final Set<String> selected = new HashSet<>();
    private final Map<String, String> inOpenList = new HashMap<>();
    private final Listener listener;

    public LowStockAdapter(Listener listener) { this.listener = listener; }

    /** barcode -> name of the open list it is already on. */
    public void setInOpenList(Map<String, String> map) {
        inOpenList.clear();
        inOpenList.putAll(map);
    }

    public void submit(List<Product> list) {
        products.clear();
        products.addAll(list);

        List<Product> out = new ArrayList<>();
        List<Product> running = new ArrayList<>();
        List<Product> stocked = new ArrayList<>();
        Set<String> present = new HashSet<>();
        for (Product p : list) {
            present.add(p.getBarcode());
            if (p.getStock() <= 0) {
                out.add(p);
            } else if (p.getStock() <= p.getLowStockThreshold()) {
                running.add(p);
            } else {
                stocked.add(p);
            }
        }
        rows.clear();
        if (!out.isEmpty()) {
            rows.add("Out of stock (" + out.size() + ")");
            rows.addAll(out);
        }
        if (!running.isEmpty()) {
            rows.add("Running low (" + running.size() + ")");
            rows.addAll(running);
        }
        if (!stocked.isEmpty()) {
            rows.add("Stocked (" + stocked.size() + ")");
            rows.addAll(stocked);
        }
        selected.retainAll(present);   // keep ticks that are still valid
        notifyDataSetChanged();
        notifyListener();
    }

    public List<Product> getSelectedProducts() {
        List<Product> chosen = new ArrayList<>();
        for (Product p : products) if (selected.contains(p.getBarcode())) chosen.add(p);
        return chosen;
    }

    public int getSelectedCount() { return selected.size(); }

    public void selectAll(boolean all) {
        selected.clear();
        if (all) for (Product p : products) selected.add(p.getBarcode());
        notifyDataSetChanged();
        notifyListener();
    }

    public void clearSelection() { selectAll(false); }

    private void notifyListener() {
        if (listener != null) listener.onSelectionChanged(selected.size(), products.size());
    }

    private void toggle(String barcode, int position) {
        if (!selected.add(barcode)) selected.remove(barcode);
        notifyItemChanged(position);
        notifyListener();
    }

    @Override
    public int getItemViewType(int position) {
        return rows.get(position) instanceof String ? TYPE_HEADER : TYPE_ITEM;
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        LayoutInflater inflater = LayoutInflater.from(parent.getContext());
        if (viewType == TYPE_HEADER) {
            return new HeaderVH(ItemSectionHeaderBinding.inflate(inflater, parent, false));
        }
        return new ItemVH(ItemLowStockBinding.inflate(inflater, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        if (holder instanceof HeaderVH) {
            ((HeaderVH) holder).b.tvHeader.setText((String) rows.get(position));
            return;
        }
        ItemVH vh = (ItemVH) holder;
        ItemLowStockBinding b = vh.b;
        Product p = (Product) rows.get(position);

        int color;
        if (p.getStock() <= 0) {
            color = COLOR_OUT;
        } else if (p.getStock() <= p.getLowStockThreshold()) {
            color = COLOR_LOW;
        } else {
            color = COLOR_STOCKED;
        }

        String category = p.getCategory() == null || p.getCategory().trim().isEmpty()
                ? "" : " \u00B7 " + p.getCategory().trim();

        b.tvName.setText(p.getName());
        b.tvDetails.setText("Stock " + p.getStock() + " \u00B7 alert at " + p.getLowStockThreshold() + category);

        int max = Math.max(p.getLowStockThreshold() * 2, 2);
        b.stockBar.setMax(max);
        b.stockBar.setIndicatorColor(color);
        b.stockBar.setProgressCompat(Math.min(Math.max(p.getStock(), 0), max), false);

        b.tvSuggest.setText("Suggested buy: " + RestockRepository.suggestedQty(p));

        String where = inOpenList.get(p.getBarcode());
        if (where != null) {
            b.tvInList.setText("On " + where);
            b.tvInList.setVisibility(View.VISIBLE);
        } else {
            b.tvInList.setVisibility(View.GONE);
        }

        b.cbSelect.setChecked(selected.contains(p.getBarcode()));
        View.OnClickListener onClick = v -> {
            int pos = vh.getBindingAdapterPosition();
            if (pos != RecyclerView.NO_POSITION) toggle(p.getBarcode(), pos);
        };
        b.cbSelect.setOnClickListener(onClick);
        b.getRoot().setOnClickListener(onClick);
    }

    @Override
    public int getItemCount() { return rows.size(); }

    static class HeaderVH extends RecyclerView.ViewHolder {
        final ItemSectionHeaderBinding b;
        HeaderVH(ItemSectionHeaderBinding b) { super(b.getRoot()); this.b = b; }
    }

    static class ItemVH extends RecyclerView.ViewHolder {
        final ItemLowStockBinding b;
        ItemVH(ItemLowStockBinding b) { super(b.getRoot()); this.b = b; }
    }
}
