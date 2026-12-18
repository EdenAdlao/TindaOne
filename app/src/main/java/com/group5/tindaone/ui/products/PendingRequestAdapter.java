
package com.group5.tindaone.ui.products;

import android.view.LayoutInflater;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.group5.tindaone.databinding.ItemPendingRequestBinding;
import com.group5.tindaone.model.PendingRequest;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class PendingRequestAdapter extends RecyclerView.Adapter<PendingRequestAdapter.VH> {

    public interface Listener {
        void onApprove(PendingRequest request);
        void onDecline(PendingRequest request);
    }

    private final List<PendingRequest> items = new ArrayList<>();
    private final Listener listener;

    public PendingRequestAdapter(Listener listener) {
        this.listener = listener;
    }

    public void submit(List<PendingRequest> list) {
        items.clear();
        items.addAll(list);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new VH(ItemPendingRequestBinding.inflate(
                LayoutInflater.from(parent.getContext()), parent, false
        ));
    }

    @Override
    public void onBindViewHolder(@NonNull VH holder, int position) {
        PendingRequest req = items.get(position);
        ItemPendingRequestBinding b = holder.b;

        String requester = req.getRequestedByName() != null
                ? req.getRequestedByName() : "Staff";

        b.tvRequestedBy.setText("Requested by: " + requester);

        Map<String, Object> data = req.getProductData();

        if ("price_change".equals(req.getType())) {

            String name = data != null
                    ? (String) data.get("productName") : null;

            Object currentObj = data != null ? data.get("currentPrice") : null;
            Object newObj = data != null ? data.get("newPrice") : null;

            double currentPrice = currentObj instanceof Number
                    ? ((Number) currentObj).doubleValue() : 0.0;

            double newPrice = newObj instanceof Number
                    ? ((Number) newObj).doubleValue() : 0.0;

            b.tvProductName.setText(
                    name != null ? name : "Unknown Product"
            );

            String details =
                    "Request Type: Price Change"
                            + "\nCurrent Price: ₱" + String.format(Locale.US, "%.2f", currentPrice)
                            + "\nRequested Price: ₱" + String.format(Locale.US, "%.2f", newPrice);

            b.tvProductDetails.setText(details);

        } else {

            if (data != null) {
                String name = (String) data.get("name");
                String category = (String) data.get("category");
                Object priceObj = data.get("price");
                Object stockObj = data.get("stock");
                String unit = (String) data.get("unit");
                Object amountObj = data.get("amount");

                double price = priceObj instanceof Number
                        ? ((Number) priceObj).doubleValue() : 0.0;

                int stock = stockObj instanceof Number
                        ? ((Number) stockObj).intValue() : 0;

                double amount = amountObj instanceof Number
                        ? ((Number) amountObj).doubleValue() : 0.0;

                b.tvProductName.setText(
                        name != null ? name : "Unknown Product"
                );

                String amountStr = amount > 0
                        ? (amount == (int) amount
                        ? String.format(Locale.US, "%d", (int) amount)
                        : String.format(Locale.US, "%.1f", amount))
                        + " " + (unit != null ? unit : "pc")
                        : (unit != null ? unit : "pc");

                String details =
                        "Request Type: New Product"
                                + "\nCategory: " + (category == null || category.isEmpty() ? "None" : category)
                                + "\nAmount: " + amountStr
                                + "\nPrice: ₱" + String.format(Locale.US, "%.2f", price)
                                + "\nStarting Stock: " + stock;

                b.tvProductDetails.setText(details);
            } else {
                b.tvProductName.setText("Unknown Product");
                b.tvProductDetails.setText("Request details unavailable.");
            }
        }

        b.btnApprove.setOnClickListener(v -> {
            if (listener != null) {
                listener.onApprove(req);
            }
        });

        b.btnDecline.setOnClickListener(v -> {
            if (listener != null) {
                listener.onDecline(req);
            }
        });
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class VH extends RecyclerView.ViewHolder {
        final ItemPendingRequestBinding b;

        VH(ItemPendingRequestBinding b) {
            super(b.getRoot());
            this.b = b;
        }
    }
}