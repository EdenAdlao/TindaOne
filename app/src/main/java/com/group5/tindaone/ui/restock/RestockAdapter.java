package com.group5.tindaone.ui.restock;

import android.graphics.Paint;
import android.view.LayoutInflater;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.group5.tindaone.databinding.ItemRestockBinding;
import com.group5.tindaone.model.RestockItem;

import java.util.ArrayList;
import java.util.List;

public class RestockAdapter extends RecyclerView.Adapter<RestockAdapter.VH> {

    public interface Listener {
        void onToggleBought(RestockItem item);
        void onAddStock(RestockItem item);
    }

    private final List<RestockItem> items = new ArrayList<>();
    private final Listener listener;

    public RestockAdapter(Listener listener) {
        this.listener = listener;
    }

    public void submit(List<RestockItem> list) {
        items.clear();
        items.addAll(list);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new VH(ItemRestockBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull VH holder, int position) {
        RestockItem r = items.get(position);
        ItemRestockBinding b = holder.b;

        b.tvName.setText(r.getProductName());
        b.tvStock.setText("Stock " + r.getCurrentStock() + " \u00B7 alert at " + r.getLowStockThreshold());
        b.tvBuy.setText("Buy about " + r.getSuggestedQty());
        b.cbBought.setChecked(r.isBought());

        if (r.isBought()) {
            b.tvName.setPaintFlags(b.tvName.getPaintFlags() | Paint.STRIKE_THRU_TEXT_FLAG);
            b.getRoot().setAlpha(0.6f);
        } else {
            b.tvName.setPaintFlags(b.tvName.getPaintFlags() & ~Paint.STRIKE_THRU_TEXT_FLAG);
            b.getRoot().setAlpha(1f);
        }

        b.cbBought.setOnClickListener(v -> listener.onToggleBought(r));
        b.btnAddStock.setOnClickListener(v -> listener.onAddStock(r));
    }

    @Override
    public int getItemCount() { return items.size(); }

    static class VH extends RecyclerView.ViewHolder {
        final ItemRestockBinding b;
        VH(ItemRestockBinding b) {
            super(b.getRoot());
            this.b = b;
        }
    }
}