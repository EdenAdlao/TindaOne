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

/** Low-stock and manually restocked products grouped with section checkboxes for group-selecting. */
public class LowStockAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

    public interface Listener {
        void onSelectionChanged(int selected, int total);
    }

    private static final int TYPE_HEADER = 0;
    private static final int TYPE_ITEM = 1;

    private final List<Object> rows = new ArrayList<>();      // String header or Product
    private final List<Product> products = new ArrayList<>();
    private final List<Product> outList = new ArrayList<>();
    private final List<Product> runningList = new ArrayList<>();
    private final List<Product> stockedList = new ArrayList<>();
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

        outList.clear();
        runningList.clear();
        stockedList.clear();
        Set<String> present = new HashSet<>();
        for (Product p : list) {
            present.add(p.getBarcode());
            if (p.getStock() <= 0) {
                outList.add(p);
            } else if (p.getStock() <= p.getLowStockThreshold()) {
                runningList.add(p);
            } else {
                stockedList.add(p);
            }
        }
        rows.clear();
        if (!outList.isEmpty()) {
            rows.add("Out of Stock (" + outList.size() + ")");
            rows.addAll(outList);
        }
        if (!runningList.isEmpty()) {
            rows.add("Running Low (" + runningList.size() + ")");
            rows.addAll(runningList);
        }
        if (!stockedList.isEmpty()) {
            rows.add("Stocked (" + stockedList.size() + ")");
            rows.addAll(stockedList);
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
            HeaderVH vh = (HeaderVH) holder;
            String headerTitle = (String) rows.get(position);
            vh.b.tvHeader.setText(headerTitle);

            List<Product> targetList = null;
            if (headerTitle.startsWith("Out of Stock")) targetList = outList;
            else if (headerTitle.startsWith("Running Low")) targetList = runningList;
            else if (headerTitle.startsWith("Stocked")) targetList = stockedList;

            if (targetList != null && !targetList.isEmpty()) {
                vh.b.cbCategory.setVisibility(View.VISIBLE);
                boolean allSelected = true;
                for (Product p : targetList) {
                    if (!selected.contains(p.getBarcode())) {
                        allSelected = false;
                        break;
                    }
                }
                boolean finalAllSelected = allSelected;
                vh.b.cbCategory.setChecked(finalAllSelected);
                List<Product> finalTargetList = targetList;
                vh.b.cbCategory.setOnClickListener(v -> {
                    if (finalAllSelected) {
                        for (Product p : finalTargetList) selected.remove(p.getBarcode());
                    } else {
                        for (Product p : finalTargetList) selected.add(p.getBarcode());
                    }
                    notifyDataSetChanged();
                    notifyListener();
                });
            } else {
                vh.b.cbCategory.setVisibility(View.GONE);
            }
            return;
        }

        ItemVH vh = (ItemVH) holder;
        ItemLowStockBinding b = vh.b;
        Product p = (Product) rows.get(position);

        String category = p.getCategory() == null || p.getCategory().trim().isEmpty()
                ? "" : " \u00B7 " + p.getCategory().trim();

        b.tvName.setText(p.getName());
        b.tvDetails.setText("Stock " + p.getStock() + " \u00B7 alert at " + p.getLowStockThreshold() + category);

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
