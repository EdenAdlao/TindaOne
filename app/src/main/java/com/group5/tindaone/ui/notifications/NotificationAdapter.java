package com.group5.tindaone.ui.notifications;

import android.graphics.Typeface;
import android.text.format.DateUtils;
import android.view.LayoutInflater;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.google.firebase.firestore.DocumentSnapshot;
import com.group5.tindaone.databinding.ItemDashRowBinding;
import com.group5.tindaone.util.NotificationCenter;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

public class NotificationAdapter extends RecyclerView.Adapter<NotificationAdapter.VH> {

    private final List<DocumentSnapshot> items = new ArrayList<>();
    private long seenAtOpen = 0;

    public void submit(List<DocumentSnapshot> list, long seenAtOpen) {
        this.seenAtOpen = seenAtOpen;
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
        boolean unread = NotificationCenter.get().isUnread(d, seenAtOpen);

        String title = d.getString("title");
        holder.b.tvPrimary.setText((unread ? "\u25CF " : "") + (title == null ? "" : title));
        holder.b.tvPrimary.setTypeface(null, unread ? Typeface.BOLD : Typeface.NORMAL);

        Date created = d.getDate("createdAt");
        String when = created == null ? "just now"
                : DateUtils.getRelativeTimeSpanString(created.getTime(),
                System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString();
        String message = d.getString("message");
        holder.b.tvSecondary.setText((message == null ? "" : message) + " \u00B7 " + when);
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