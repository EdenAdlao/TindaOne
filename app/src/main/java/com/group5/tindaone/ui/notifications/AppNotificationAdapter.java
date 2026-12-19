package com.group5.tindaone.ui.notifications;

import android.graphics.Typeface;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.group5.tindaone.databinding.ItemAppNotificationBinding;
import com.group5.tindaone.model.Notification;

import java.util.ArrayList;
import java.util.List;

public class AppNotificationAdapter extends RecyclerView.Adapter<AppNotificationAdapter.ViewHolder> {

    public interface Listener {
        void onNotificationClick(Notification notification);
    }

    private final List<Notification> list = new ArrayList<>();
    private final Listener listener;

    public AppNotificationAdapter(Listener listener) {
        this.listener = listener;
    }

    public void submit(List<Notification> newList) {
        list.clear();
        if (newList != null) {
            list.addAll(newList);
        }
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        ItemAppNotificationBinding binding = ItemAppNotificationBinding.inflate(
                LayoutInflater.from(parent.getContext()), parent, false);
        return new ViewHolder(binding);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        Notification item = list.get(position);
        holder.bind(item, listener);
    }

    @Override
    public int getItemCount() {
        return list.size();
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        private final ItemAppNotificationBinding b;

        ViewHolder(ItemAppNotificationBinding binding) {
            super(binding.getRoot());
            b = binding;
        }

        void bind(Notification item, Listener listener) {
            b.tvTitle.setText(item.getTitle());
            b.tvMessage.setText(item.getMessage());
            b.tvTime.setText(getTimeAgo(item.getTimestamp()));

            if (item.isRead()) {
                b.tvTitle.setTypeface(null, Typeface.NORMAL);
                b.viewUnreadDot.setVisibility(View.GONE);
            } else {
                b.tvTitle.setTypeface(null, Typeface.BOLD);
                b.viewUnreadDot.setVisibility(View.VISIBLE);
            }

            int iconRes = android.R.drawable.ic_menu_info_details;
            String type = item.getType();
            if ("product_approved".equals(type)) {
                iconRes = android.R.drawable.ic_menu_upload;
            } else if ("price_changed".equals(type)) {
                iconRes = android.R.drawable.ic_menu_edit;
            } else if ("restocked".equals(type)) {
                iconRes = android.R.drawable.ic_menu_recent_history;
            } else if ("low_stock".equals(type)) {
                iconRes = android.R.drawable.ic_dialog_alert;
            } else if ("new_request".equals(type) || "general_request".equals(type)) {
                iconRes = android.R.drawable.ic_menu_agenda;
            }
            b.ivIcon.setImageResource(iconRes);

            b.getRoot().setOnClickListener(v -> {
                if (listener != null) {
                    listener.onNotificationClick(item);
                }
            });
        }

        private String getTimeAgo(long timestamp) {
            long now = System.currentTimeMillis();
            long diff = now - timestamp;
            long seconds = diff / 1000;
            long minutes = seconds / 60;
            long hours = minutes / 60;
            long days = hours / 24;

            if (seconds < 60) return "Just now";
            if (minutes < 60) return minutes + (minutes == 1 ? " min ago" : " mins ago");
            if (hours < 24) return hours + (hours == 1 ? " hour ago" : " hours ago");
            if (days == 1) return "Yesterday";
            return days + " days ago";
        }
    }
}
