package com.group5.tindaone.ui.users;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.group5.tindaone.databinding.ItemActivityLogBinding;
import com.group5.tindaone.model.ActivityLog;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class ActivityLogAdapter extends RecyclerView.Adapter<ActivityLogAdapter.VH> {

    private final List<ActivityLog> items = new ArrayList<>();
    private final SimpleDateFormat dateFormat = new SimpleDateFormat("MMM dd, yyyy h:mm a", Locale.getDefault());

    public void submit(List<ActivityLog> list) {
        items.clear();
        items.addAll(list);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new VH(ItemActivityLogBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull VH holder, int position) {
        ActivityLog log = items.get(position);
        ItemActivityLogBinding b = holder.b;

        b.tvUser.setText(log.getUserName() != null && !log.getUserName().isEmpty() ? log.getUserName() : "User");
        if (log.getTimestamp() != null) {
            b.tvTime.setText(dateFormat.format(log.getTimestamp()));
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
    public int getItemCount() { return items.size(); }

    static class VH extends RecyclerView.ViewHolder {
        final ItemActivityLogBinding b;
        VH(ItemActivityLogBinding b) {
            super(b.getRoot());
            this.b = b;
        }
    }
}
