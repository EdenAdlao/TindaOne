package com.group5.tindaone.ui.logs;

import android.view.LayoutInflater;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.google.firebase.firestore.DocumentSnapshot;
import com.group5.tindaone.databinding.ItemDashRowBinding;
import com.group5.tindaone.util.LogFormat;

import java.util.ArrayList;
import java.util.List;

public class LogAdapter extends RecyclerView.Adapter<LogAdapter.VH> {

    private final List<DocumentSnapshot> items = new ArrayList<>();

    public void submit(List<DocumentSnapshot> list) {
        items.clear();
        items.addAll(list);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new VH(ItemDashRowBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull VH holder, int position) {
        DocumentSnapshot d = items.get(position);
        holder.b.tvPrimary.setText(LogFormat.title(d));
        holder.b.tvSecondary.setText(LogFormat.detail(d));
    }

    @Override
    public int getItemCount() { return items.size(); }

    static class VH extends RecyclerView.ViewHolder {
        final ItemDashRowBinding b;
        VH(ItemDashRowBinding b) {
            super(b.getRoot());
            this.b = b;
        }
    }
}