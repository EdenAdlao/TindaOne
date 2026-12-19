package com.group5.tindaone.ui.users;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.group5.tindaone.R;
import com.group5.tindaone.databinding.ItemActivityLogBinding;
import com.group5.tindaone.model.ActivityLog;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class ActivityLogAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

    private static final int VIEW_TYPE_HEADER = 0;
    private static final int VIEW_TYPE_ITEM = 1;

    public static class LogEntry {
        private boolean isHeader;
        private String headerTitle;
        private ActivityLog log;

        public static LogEntry header(String title) {
            LogEntry e = new LogEntry();
            e.isHeader = true;
            e.headerTitle = title;
            return e;
        }

        public static LogEntry item(ActivityLog log) {
            LogEntry e = new LogEntry();
            e.isHeader = false;
            e.log = log;
            return e;
        }

        public boolean isHeader() { return isHeader; }
        public String getHeaderTitle() { return headerTitle; }
        public ActivityLog getLog() { return log; }
    }

    private final List<LogEntry> entries = new ArrayList<>();
    private final SimpleDateFormat dateFormat = new SimpleDateFormat("MMMM d, yyyy", Locale.US);
    private final SimpleDateFormat timeFormat = new SimpleDateFormat("h:mm a", Locale.US);

    public void submit(List<ActivityLog> list) {
        entries.clear();
        String lastDateStr = "";
        for (ActivityLog log : list) {
            String dateStr = log.getTimestamp() != null ? dateFormat.format(log.getTimestamp()) : "Recent";
            if (!dateStr.equals(lastDateStr)) {
                entries.add(LogEntry.header(dateStr));
                lastDateStr = dateStr;
            }
            entries.add(LogEntry.item(log));
        }
        notifyDataSetChanged();
    }

    @Override
    public int getItemViewType(int position) {
        return entries.get(position).isHeader() ? VIEW_TYPE_HEADER : VIEW_TYPE_ITEM;
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        LayoutInflater inflater = LayoutInflater.from(parent.getContext());
        if (viewType == VIEW_TYPE_HEADER) {
            View view = inflater.inflate(R.layout.item_activity_log_header, parent, false);
            return new HeaderVH(view);
        } else {
            ItemActivityLogBinding b = ItemActivityLogBinding.inflate(inflater, parent, false);
            return new ItemVH(b);
        }
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        LogEntry entry = entries.get(position);
        if (entry.isHeader()) {
            HeaderVH vh = (HeaderVH) holder;
            vh.tvHeaderTitle.setText(entry.getHeaderTitle());
        } else {
            ItemVH vh = (ItemVH) holder;
            ActivityLog log = entry.getLog();
            ItemActivityLogBinding b = vh.b;

            String userName = log.getUserName();
            if (userName == null || userName.trim().isEmpty()) {
                userName = "User";
            } else if ("Eden Adlao".equalsIgnoreCase(userName)) {
                userName = "Admin";
            }
            b.tvUser.setText(userName);
            if (log.getTimestamp() != null) {
                b.tvTime.setText(timeFormat.format(log.getTimestamp()));
            } else {
                b.tvTime.setText("");
            }

            String actionDesc = formatAction(log.getAction());
            b.tvAction.setText(actionDesc);

            if (log.getProductName() != null && !log.getProductName().isEmpty()) {
                b.tvProduct.setText("Item: " + log.getProductName());
                b.tvProduct.setVisibility(View.VISIBLE);
            } else {
                b.tvProduct.setVisibility(View.GONE);
            }
        }
    }

    private String formatAction(String action) {
        if (action == null) return "Activity";
        switch (action) {
            case "stock_update": return "Updated stock";
            case "product_added": return "Added new product";
            case "product_request": return "Submitted product request";
            case "product_updated": return "Updated product details";
            case "product_removed": return "Removed product";
            case "product_approved": return "Approved product request";
            case "user_deactivated": return "Deactivated staff account";
            case "user_reactivated": return "Reactivated staff account";
            default: return action.replace('_', ' ');
        }
    }

    @Override
    public int getItemCount() { return entries.size(); }

    static class HeaderVH extends RecyclerView.ViewHolder {
        final TextView tvHeaderTitle;
        HeaderVH(View itemView) {
            super(itemView);
            tvHeaderTitle = itemView.findViewById(R.id.tvHeaderTitle);
        }
    }

    static class ItemVH extends RecyclerView.ViewHolder {
        final ItemActivityLogBinding b;
        ItemVH(ItemActivityLogBinding b) {
            super(b.getRoot());
            this.b = b;
        }
    }
}
