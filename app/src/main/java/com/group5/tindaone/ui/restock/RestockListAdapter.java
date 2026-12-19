package com.group5.tindaone.ui.restock;

import android.view.LayoutInflater;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.group5.tindaone.databinding.ItemRestockListBinding;
import com.group5.tindaone.model.RestockList;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Used for both the "Open lists" and the "Archive" views. */
public class RestockListAdapter extends RecyclerView.Adapter<RestockListAdapter.VH> {

    public interface Listener {
        void onOpen(RestockList list);
    }

    private final List<RestockList> items = new ArrayList<>();
    private final Listener listener;
    private final SimpleDateFormat dateFormat = new SimpleDateFormat("MMM dd, h:mm a", Locale.getDefault());

    public RestockListAdapter(Listener listener) { this.listener = listener; }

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

        b.getRoot().setOnClickListener(v -> {
            if (listener != null) listener.onOpen(l);
        });
    }

    @Override
    public int getItemCount() { return items.size(); }

    static class VH extends RecyclerView.ViewHolder {
        final ItemRestockListBinding b;
        VH(ItemRestockListBinding b) { super(b.getRoot()); this.b = b; }
    }
}
