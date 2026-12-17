package com.group5.tindaone.ui.products;

import android.content.Intent;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.google.android.material.chip.Chip;
import com.group5.tindaone.R;
import com.group5.tindaone.data.CatalogRepository;
import com.group5.tindaone.data.RepoCallback;
import com.group5.tindaone.databinding.DialogProductDetailsBinding;
import com.group5.tindaone.databinding.FragmentProductsBinding;
import com.group5.tindaone.model.AppUser;
import com.group5.tindaone.model.Product;
import com.group5.tindaone.ui.main.MainViewModel;
import com.group5.tindaone.util.ImageUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/** Products tab: live list, search, "Low stock" filter, category tabs, price sorting, and the Add / Request product button. */
public class ProductListFragment extends Fragment {

    private FragmentProductsBinding b;
    private final ProductAdapter adapter = new ProductAdapter(this::onProductClick);
    private List<Product> all = new ArrayList<>();
    private String query = "";
    private boolean lowOnly = false;
    private String selectedCategory = null; // null or empty means All
    private boolean isGrid = false;
    private int sortOrder = 0; // 0 = Default, 1 = Price Low to High, 2 = Price High to Low

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        b = FragmentProductsBinding.inflate(inflater, container, false);
        return b.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        b.recycler.setLayoutManager(new LinearLayoutManager(requireContext()));
        b.recycler.setAdapter(adapter);

        ProductListViewModel viewModel = new ViewModelProvider(this).get(ProductListViewModel.class);
        viewModel.getProducts().observe(getViewLifecycleOwner(), list -> {
            all = list;
            updateCategoryChips();
            applyFilter();
        });
        viewModel.getError().observe(getViewLifecycleOwner(), message -> {
            if (message != null) {
                b.tvEmpty.setText(message);
                b.tvEmpty.setVisibility(View.VISIBLE);
            }
        });

        // The button label depends on the role
        MainViewModel main = new ViewModelProvider(requireActivity()).get(MainViewModel.class);
        main.getUser().observe(getViewLifecycleOwner(), user -> {
            if (user == null) return;
            b.btnAdd.setText(user.isAdmin() ? "+ Add product" : "Request product");
            b.btnAdd.setVisibility(View.VISIBLE);
        });
        b.btnAdd.setOnClickListener(v ->
                startActivity(new Intent(requireContext(), AddProductActivity.class)));

        b.btnLayoutToggle.setOnClickListener(v -> {
            isGrid = !isGrid;
            adapter.setGrid(isGrid);
            if (isGrid) {
                b.recycler.setLayoutManager(new GridLayoutManager(requireContext(), 2));
                b.btnLayoutToggle.setImageResource(R.drawable.ic_list);
            } else {
                b.recycler.setLayoutManager(new LinearLayoutManager(requireContext()));
                b.btnLayoutToggle.setImageResource(R.drawable.ic_grid);
            }
        });

        b.etSearch.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int st, int c, int a) { }
            @Override public void onTextChanged(CharSequence s, int st, int bf, int c) {
                query = s.toString().trim().toLowerCase(Locale.getDefault());
                applyFilter();
            }
            @Override public void afterTextChanged(Editable s) { }
        });

        b.chipAll.setOnCheckedChangeListener((chip, checked) -> {
            if (checked) {
                lowOnly = false;
                selectedCategory = null;
                applyFilter();
            }
        });

        b.chipLow.setOnCheckedChangeListener((chip, checked) -> {
            if (checked) {
                lowOnly = true;
                selectedCategory = null;
                applyFilter();
            }
        });

        b.chipSortDefault.setOnCheckedChangeListener((chip, checked) -> {
            if (checked) {
                sortOrder = 0;
                applyFilter();
            }
        });

        b.chipSortAsc.setOnCheckedChangeListener((chip, checked) -> {
            if (checked) {
                sortOrder = 1;
                applyFilter();
            }
        });

        b.chipSortDesc.setOnCheckedChangeListener((chip, checked) -> {
            if (checked) {
                sortOrder = 2;
                applyFilter();
            }
        });
    }

    private void updateCategoryChips() {
        if (b == null) return;
        int count = b.chipGroupCategories.getChildCount();
        if (count > 2) {
            b.chipGroupCategories.removeViews(2, count - 2);
        }

        List<String> categories = new ArrayList<>();
        for (Product p : all) {
            String cat = p.getCategory();
            if (cat != null && !cat.trim().isEmpty()) {
                String trimmed = cat.trim();
                boolean found = false;
                for (String c : categories) {
                    if (c.equalsIgnoreCase(trimmed)) {
                        found = true;
                        break;
                    }
                }
                if (!found) {
                    categories.add(trimmed);
                }
            }
        }
        Collections.sort(categories, String.CASE_INSENSITIVE_ORDER);

        for (String category : categories) {
            Chip chip = new Chip(requireContext());
            chip.setText(category);
            chip.setCheckable(true);
            if (category.equals(selectedCategory)) {
                chip.setChecked(true);
            }
            chip.setOnCheckedChangeListener((c, checked) -> {
                if (checked) {
                    selectedCategory = category;
                    lowOnly = false;
                    applyFilter();
                }
            });
            b.chipGroupCategories.addView(chip);
        }
    }

    private void applyFilter() {
        if (b == null) return;
        List<Product> shown = new ArrayList<>();
        for (Product p : all) {
            if (lowOnly && !p.getIsLowStock()) continue;
            if (selectedCategory != null && !selectedCategory.isEmpty()) {
                if (!selectedCategory.equalsIgnoreCase(p.getCategory())) continue;
            }
            if (!query.isEmpty()) {
                boolean match = p.getName().toLowerCase(Locale.getDefault()).contains(query)
                        || p.getBarcode().contains(query);
                if (!match) continue;
            }
            shown.add(p);
        }

        if (sortOrder == 1) {
            Collections.sort(shown, (a, bStock) -> Double.compare(a.getPrice(), bStock.getPrice()));
        } else if (sortOrder == 2) {
            Collections.sort(shown, (a, bStock) -> Double.compare(bStock.getPrice(), a.getPrice()));
        }

        adapter.submit(shown);
        if (shown.isEmpty()) {
            b.tvEmpty.setText(all.isEmpty()
                    ? "No products yet. Tap the button above to add the first one."
                    : "No products match your search or filter.");
            b.tvEmpty.setVisibility(View.VISIBLE);
        } else {
            b.tvEmpty.setVisibility(View.GONE);
        }
    }

    private void onProductClick(Product product) {
        MainViewModel main = new ViewModelProvider(requireActivity()).get(MainViewModel.class);
        AppUser user = main.getUser().getValue();

        DialogProductDetailsBinding dialogBinding =
                DialogProductDetailsBinding.inflate(getLayoutInflater());

        dialogBinding.tvDialogName.setText(product.getName());

        String amountStr = product.getAmount() > 0 ? (product.getAmount() == (int) product.getAmount() ? String.format(Locale.US, "%d", (int) product.getAmount()) : String.format(Locale.US, "%.1f", product.getAmount())) + " " + product.getUnit() : product.getUnit();
        String details = "Category: " + (product.getCategory() == null || product.getCategory().isEmpty() ? "None" : product.getCategory())
                + "\nAmount: " + amountStr
                + "\nPrice: ₱" + String.format(Locale.US, "%.2f", product.getPrice())
                + "\nStock: " + product.getStock() + " " + product.getUnit()
                + "\nLow Stock Threshold: " + product.getLowStockThreshold()
                + "\nBarcode: " + product.getBarcode();
        dialogBinding.tvDialogDetails.setText(details);

        Bitmap photo = null;
        String base64 = product.getImageBase64();
        if (base64 != null && !base64.isEmpty()) {
            photo = ImageUtils.fromBase64(base64);
        }
        if (photo != null) {
            dialogBinding.ivDialogThumb.setImageBitmap(photo);
            dialogBinding.ivDialogThumb.setVisibility(View.VISIBLE);
            dialogBinding.tvDialogInitials.setVisibility(View.GONE);
        } else {
            dialogBinding.ivDialogThumb.setVisibility(View.GONE);
            dialogBinding.tvDialogInitials.setText(initials(product.getName()));
            dialogBinding.tvDialogInitials.setVisibility(View.VISIBLE);
        }

        AlertDialog dialog = new AlertDialog.Builder(requireContext())
                .setView(dialogBinding.getRoot())
                .create();

        dialogBinding.btnDialogClose.setOnClickListener(v -> dialog.dismiss());

        if (user != null && user.isAdmin()) {
            dialogBinding.layoutAdminActions.setVisibility(View.VISIBLE);
            dialogBinding.btnDialogEdit.setOnClickListener(v -> {
                dialog.dismiss();
                Intent intent = new Intent(requireContext(), AddProductActivity.class);
                intent.putExtra(AddProductActivity.EXTRA_EDIT_BARCODE, product.getBarcode());
                startActivity(intent);
            });
            dialogBinding.btnDialogRemove.setOnClickListener(v -> {
                dialog.dismiss();
                new AlertDialog.Builder(requireContext())
                        .setTitle("Remove " + product.getName() + "?")
                        .setMessage("This product will be removed from the active catalog.")
                        .setPositiveButton("Remove", (d, w) -> removeProduct(product))
                        .setNegativeButton("Cancel", null)
                        .show();
            });
        } else {
            dialogBinding.layoutAdminActions.setVisibility(View.GONE);
        }

        dialog.show();
    }

    private static String initials(String name) {
        if (name == null || name.trim().isEmpty()) return "?";
        String[] parts = name.trim().split("\\s+");
        String first = parts[0].substring(0, 1).toUpperCase(Locale.US);
        String second = parts.length > 1 ? parts[1].substring(0, 1).toUpperCase(Locale.US) : "";
        return first + second;
    }

    private void removeProduct(Product product) {
        MainViewModel main = new ViewModelProvider(requireActivity()).get(MainViewModel.class);
        AppUser user = main.getUser().getValue();
        if (user == null) return;
        new CatalogRepository().removeProduct(product.getBarcode(), user, new RepoCallback<Void>() {
            @Override public void onSuccess(Void result) {
                Toast.makeText(requireContext(), "Product removed", Toast.LENGTH_SHORT).show();
            }
            @Override public void onError(String message) {
                Toast.makeText(requireContext(), message, Toast.LENGTH_LONG).show();
            }
        });
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        b = null;
    }
}
