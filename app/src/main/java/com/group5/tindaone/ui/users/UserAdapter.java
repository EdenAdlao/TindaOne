package com.group5.tindaone.ui.users;

import android.view.LayoutInflater;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.group5.tindaone.databinding.ItemUserBinding;
import com.group5.tindaone.model.AppUser;

import java.util.ArrayList;
import java.util.List;

public class UserAdapter extends RecyclerView.Adapter<UserAdapter.VH> {

    public interface Listener {
        void onToggleActive(AppUser user);
        void onResetPassword(AppUser user);
    }

    private final List<AppUser> items = new ArrayList<>();
    private final Listener listener;

    public UserAdapter(Listener listener) { this.listener = listener; }

    public void submit(List<AppUser> list) {
        items.clear();
        items.addAll(list);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new VH(ItemUserBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull VH holder, int position) {
        AppUser user = items.get(position);
        ItemUserBinding b = holder.b;
        boolean active = user.getIsActive();

        b.tvName.setText(user.getName());
        b.tvEmail.setText(user.getEmail());
        b.tvStatus.setText(active ? "Active" : "Deactivated");
        b.tvStatus.setTextColor(active ? 0xFF1F6F4A : 0xFFB3261E);
        b.btnToggle.setText(active ? "Deactivate" : "Reactivate");
        b.btnToggle.setOnClickListener(v -> listener.onToggleActive(user));
        b.btnReset.setOnClickListener(v -> listener.onResetPassword(user));
    }

    @Override
    public int getItemCount() { return items.size(); }

    static class VH extends RecyclerView.ViewHolder {
        final ItemUserBinding b;
        VH(ItemUserBinding b) {
            super(b.getRoot());
            this.b = b;
        }
    }
}
