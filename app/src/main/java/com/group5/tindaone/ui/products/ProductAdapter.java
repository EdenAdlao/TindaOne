package com.group5.tindaone.ui.products;

import android.graphics.Bitmap;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.util.LruCache;
import android.widget.CheckBox;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.card.MaterialCardView;
import com.group5.tindaone.R;
import com.group5.tindaone.databinding.ItemProductBinding;
import com.group5.tindaone.databinding.ItemProductGridBinding;
import com.group5.tindaone.util.ImageUtils;
import com.group5.tindaone.model.Product;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public class ProductAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

    public interface Listener {
        void onProductClick(Product product);
        void onProductLongClick(Product product);
        void onSelectionChanged();
    }

    private static final int VIEW_TYPE_LIST = 0;
    private static final int VIEW_TYPE_GRID = 1;

    private static final LruCache<String, Bitmap> IMAGE_CACHE = new LruCache<>(60);
    private final List<Product> items = new ArrayList<>();
    private final Listener listener;
    private boolean isGrid = false;
    private boolean selectionMode = false;
    private final Set<String> selectedBarcodes = new HashSet<>();

    public ProductAdapter(Listener listener) {
        this.listener = listener;
    }

    public void setGrid(boolean grid) {
        if (this.isGrid != grid) {
            this.isGrid = grid;
            notifyDataSetChanged();
        }
    }

    public void setSelectionMode(boolean mode) {
        if (this.selectionMode != mode) {
            this.selectionMode = mode;
            if (!mode) selectedBarcodes.clear();
            notifyDataSetChanged();
            if (listener != null) listener.onSelectionChanged();
        }
    }

    public boolean isSelectionMode() {
        return selectionMode;
    }

    public Set<String> getSelectedBarcodes() {
        return selectedBarcodes;
    }

    public void toggleSelection(String barcode) {
        if (selectedBarcodes.contains(barcode)) {
            selectedBarcodes.remove(barcode);
        } else {
            selectedBarcodes.add(barcode);
        }
        notifyDataSetChanged();
        if (listener != null) listener.onSelectionChanged();
    }

    public void selectAll(List<Product> currentFiltered) {
        for (Product p : currentFiltered) {
            selectedBarcodes.add(p.getBarcode());
        }
        notifyDataSetChanged();
        if (listener != null) listener.onSelectionChanged();
    }

    public void clearSelection() {
        selectedBarcodes.clear();
        notifyDataSetChanged();
        if (listener != null) listener.onSelectionChanged();
    }

    public void submit(List<Product> list) {
        items.clear();
        items.addAll(list);
        notifyDataSetChanged();
    }

    @Override
    public int getItemViewType(int position) {
        return isGrid ? VIEW_TYPE_GRID : VIEW_TYPE_LIST;
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        LayoutInflater inflater = LayoutInflater.from(parent.getContext());
        if (viewType == VIEW_TYPE_GRID) {
            ItemProductGridBinding b = ItemProductGridBinding.inflate(inflater, parent, false);
            return new GridVH(b);
        } else {
            ItemProductBinding b = ItemProductBinding.inflate(inflater, parent, false);
            return new ListVH(b);
        }
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        Product p = items.get(position);
        View itemView = holder.itemView;

        MaterialCardView cardProduct = itemView.findViewById(R.id.cardProduct);
        TextView tvName = itemView.findViewById(R.id.tvName);
        TextView tvPrice = itemView.findViewById(R.id.tvPrice);
        TextView tvStockBadge = itemView.findViewById(R.id.tvStockBadge);
        TextView tvDetails = itemView.findViewById(R.id.tvDetails);
        ImageView ivLowStockWarning = itemView.findViewById(R.id.ivLowStockWarning);
        ImageView ivThumb = itemView.findViewById(R.id.ivThumb);
        TextView tvInitials = itemView.findViewById(R.id.tvInitials);
        CheckBox checkbox = itemView.findViewById(R.id.checkbox);

        tvName.setText(p.getName());
        String amountStr = p.getAmount() > 0 ? (p.getAmount() == (int) p.getAmount() ? String.format(Locale.US, "%d", (int) p.getAmount()) : String.format(Locale.US, "%.1f", p.getAmount())) + " " + p.getUnit() : "";
        tvPrice.setText(String.format(Locale.US, "\u20B1%.2f", p.getPrice()));
        tvDetails.setText(amountStr.isEmpty() ? "" : amountStr);

        boolean isLowOrOut = p.getStock() <= p.getLowStockThreshold();

        if (cardProduct != null) {
            cardProduct.setStrokeColor(isLowOrOut ? 0xFFB3261E : 0xFF1F6F4A);
        }

        if (tvStockBadge != null) {
            boolean isGridItem = holder instanceof GridVH;
            String prefix = isGridItem ? "QTY : " : "QTY LEFT: ";
            tvStockBadge.setText(prefix + p.getStock());
            tvStockBadge.setBackgroundResource(isLowOrOut ? R.drawable.bg_stock_badge_red : R.drawable.bg_stock_badge_green);
        }

        if (ivLowStockWarning != null) {
            ivLowStockWarning.setVisibility(isLowOrOut ? View.VISIBLE : View.GONE);
        }

        if (selectionMode) {
            checkbox.setVisibility(View.VISIBLE);
            checkbox.setChecked(selectedBarcodes.contains(p.getBarcode()));
        } else {
            checkbox.setVisibility(View.GONE);
            checkbox.setChecked(false);
        }

        Bitmap photo = null;
        String base64 = p.getImageBase64();
        if (base64 != null && !base64.isEmpty()) {
            String key = p.getBarcode() + base64.hashCode();
            photo = IMAGE_CACHE.get(key);
            if (photo == null) {
                photo = ImageUtils.fromBase64(base64);
                if (photo != null) IMAGE_CACHE.put(key, photo);
            }
        }
        if (photo != null) {
            ivThumb.setImageBitmap(photo);
            ivThumb.setVisibility(View.VISIBLE);
            tvInitials.setVisibility(View.GONE);
        } else {
            ivThumb.setVisibility(View.GONE);
            tvInitials.setText(initials(p.getName()));
            tvInitials.setVisibility(View.VISIBLE);
        }

        itemView.setOnClickListener(v -> {
            if (selectionMode) {
                toggleSelection(p.getBarcode());
            } else {
                if (listener != null) listener.onProductClick(p);
            }
        });

        itemView.setOnLongClickListener(v -> {
            if (!selectionMode) {
                if (listener != null) listener.onProductLongClick(p);
                return true;
            }
            return false;
        });

        checkbox.setOnClickListener(v -> toggleSelection(p.getBarcode()));
    }

    @Override
    public int getItemCount() { return items.size(); }

    private static String initials(String name) {
        if (name == null || name.trim().isEmpty()) return "?";
        String[] parts = name.trim().split("\\s+");
        String first = parts[0].substring(0, 1).toUpperCase(Locale.US);
        String second = parts.length > 1 ? parts[1].substring(0, 1).toUpperCase(Locale.US) : "";
        return first + second;
    }

    static class ListVH extends RecyclerView.ViewHolder {
        ListVH(ItemProductBinding b) { super(b.getRoot()); }
    }

    static class GridVH extends RecyclerView.ViewHolder {
        GridVH(ItemProductGridBinding b) { super(b.getRoot()); }
    }
}
