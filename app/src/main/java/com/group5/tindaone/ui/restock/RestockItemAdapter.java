package com.group5.tindaone.ui.restock;

import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.group5.tindaone.databinding.ItemRestockItemBinding;
import com.group5.tindaone.model.RestockItem;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Items inside one list: checkbox (bought), quantity stepper, remove. Read-only when the list is done. */
public class RestockItemAdapter extends RecyclerView.Adapter<RestockItemAdapter.VH> {

    public interface Listener {
        void onTickRequested(RestockItem item, boolean wantBought);
        void onQtyChanged(RestockItem item, int qty);
        void onRemove(RestockItem item);
    }

    private static final long DEBOUNCE_MS = 500;
    private static final int MAX_QTY = 9999;

    private final List<RestockItem> items = new ArrayList<>();
    private final Map<String, Integer> pendingQty = new HashMap<>();     // shown while a write is waiting
    private final Map<String, Runnable> scheduled = new HashMap<>();     // debounced writes
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Listener listener;
    private boolean editable = true;

    public RestockItemAdapter(Listener listener) { this.listener = listener; }

    public void setEditable(boolean editable) { this.editable = editable; }

    public void submit(List<RestockItem> list) {
        items.clear();
        items.addAll(list);
        pendingQty.keySet().retainAll(scheduled.keySet());
        notifyDataSetChanged();
    }

    /** Sends any quantity change that is still waiting (call before leaving the screen). */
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

    @NonNull
    @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new VH(ItemRestockItemBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull VH holder, int position) {
        RestockItem item = items.get(position);
        ItemRestockItemBinding b = holder.b;
        boolean bought = item.getBought();
        boolean canEdit = editable && !bought;

        b.tvName.setText(item.getName());
        String category = item.getCategory() == null || item.getCategory().trim().isEmpty()
                ? "No category" : item.getCategory().trim();
        b.tvDetails.setText(category);

        b.cbBought.setChecked(bought);
        b.cbBought.setEnabled(editable);
        b.cbBought.setOnClickListener(v -> {
            boolean want = b.cbBought.isChecked();
            b.cbBought.setChecked(!want);
            listener.onTickRequested(item, want);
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
            String info = "Bought " + item.getBoughtQty();
            if (item.getBoughtQty() != item.getQtyToBuy()) info += " (planned " + item.getQtyToBuy() + ")";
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
    public int getItemCount() { return items.size(); }

    static class VH extends RecyclerView.ViewHolder {
        final ItemRestockItemBinding b;
        VH(ItemRestockItemBinding b) { super(b.getRoot()); this.b = b; }
    }
}
