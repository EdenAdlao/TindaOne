package com.group5.tindaone.ui.restock;

import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.pdf.PdfDocument;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.google.android.material.snackbar.Snackbar;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;
import com.group5.tindaone.data.AuthRepository;
import com.group5.tindaone.data.RepoCallback;
import com.group5.tindaone.data.RestockRepository;
import com.group5.tindaone.databinding.ActivityRestockListBinding;
import com.group5.tindaone.model.AppUser;
import com.group5.tindaone.model.RestockItem;
import com.group5.tindaone.model.RestockList;

import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * One restock list. Open: set quantities, tick items as bought (updates stock), finish.
 * Done: read-only archive view that can still be copied or saved as PDF.
 */
public class RestockListActivity extends AppCompatActivity implements RestockItemAdapter.Listener {

    public static final String EXTRA_LIST_ID = "list_id";

    private ActivityRestockListBinding b;
    private final RestockRepository repository = new RestockRepository();
    private RestockItemAdapter adapter;
    private ListenerRegistration listReg;
    private ListenerRegistration itemsReg;

    private String listId;
    private AppUser user;
    private RestockList list;
    private List<RestockItem> items = new ArrayList<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        b = ActivityRestockListBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());

        listId = getIntent().getStringExtra(EXTRA_LIST_ID);
        if (listId == null || listId.isEmpty()) {
            Toast.makeText(this, "Could not open list: ID is missing", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        adapter = new RestockItemAdapter(this);
        b.recycler.setLayoutManager(new LinearLayoutManager(this));
        b.recycler.setAdapter(adapter);

        b.btnBack.setOnClickListener(v -> finish());
        b.btnCopy.setOnClickListener(v -> copyList());
        b.btnPdf.setOnClickListener(v -> savePdf());
        b.btnFinish.setOnClickListener(v -> confirmFinish());
        b.btnDelete.setOnClickListener(v -> confirmDelete());

        new AuthRepository().loadCurrentUser(new AuthRepository.Callback<AppUser>() {
            @Override public void onSuccess(AppUser result) {
                user = result;
                render();
            }
            @Override public void onError(String message) {
                toast(message);
            }
        });
    }

    @Override
    protected void onStart() {
        super.onStart();
        DocumentReference listRef = FirebaseFirestore.getInstance().collection("restockLists").document(listId);

        listReg = listRef.addSnapshotListener((snap, e) -> {
            if (e != null) {
                toast("Could not load list: " + e.getMessage());
                return;
            }
            if (snap != null && snap.exists()) {
                list = snap.toObject(RestockList.class);
                if (list != null && (list.getId() == null || list.getId().isEmpty())) {
                    list.setId(snap.getId());
                }
                render();
            }
        });

        itemsReg = listRef.collection("items").addSnapshotListener((snap, e) -> {
            if (e != null) {
                toast("Could not load items: " + e.getMessage());
                return;
            }
            if (snap == null) return;
            List<RestockItem> next = new ArrayList<>();
            for (DocumentSnapshot doc : snap.getDocuments()) {
                RestockItem it = doc.toObject(RestockItem.class);
                if (it != null) {
                    if (it.getBarcode() == null || it.getBarcode().isEmpty()) it.setBarcode(doc.getId());
                    next.add(it);
                }
            }
            Collections.sort(next, (x, y) -> x.getName().compareToIgnoreCase(y.getName()));
            items = next;
            render();
        });
    }

    @Override
    protected void onStop() {
        super.onStop();
        adapter.flushPending();
        if (listReg != null) listReg.remove();
        if (itemsReg != null) itemsReg.remove();
    }

    // ---------------------------------------------------------------- screen

    private void render() {
        if (list == null) return;
        boolean open = !list.isDone();

        int bought = 0;
        int unitsToBuy = 0;
        for (RestockItem it : items) {
            if (it.getBought()) bought++;
            else unitsToBuy += it.getQtyToBuy();
        }

        b.tvTitle.setText(list.displayName());
        if (open) {
            b.tvSubtitle.setText(bought + " of " + items.size() + " bought \u00B7 " + unitsToBuy + " units still to buy");
        } else {
            String when = list.getCompletedAt() == null ? ""
                    : " \u00B7 finished " + new SimpleDateFormat("MMM dd, h:mm a", Locale.getDefault())
                    .format(list.getCompletedAt());
            b.tvSubtitle.setText(bought + " of " + items.size() + " bought" + when);
        }

        b.tvReadOnly.setVisibility(open ? View.GONE : View.VISIBLE);
        b.btnFinish.setVisibility(open ? View.VISIBLE : View.GONE);
        int notBought = items.size() - bought;
        b.btnFinish.setText(open && notBought > 0 ? "Finish list (" + notBought + " not bought)" : "Finish list");

        boolean canDelete = open && bought == 0 && user != null
                && (user.isAdmin() || user.getUid().equals(list.getCreatedBy()));
        b.btnDelete.setVisibility(canDelete ? View.VISIBLE : View.GONE);

        b.tvEmpty.setVisibility(items.isEmpty() ? View.VISIBLE : View.GONE);
        adapter.setEditable(open);
        adapter.submit(items);
    }

    // --------------------------------------------------- adapter callbacks

    @Override
    public void onTickRequested(RestockItem item, boolean wantBought) {
        if (user == null) {
            toast("Still loading your profile. Try again.");
            return;
        }
        if (wantBought) {
            adapter.flushPending();
            askReceivedQty(item);
        } else {
            new AlertDialog.Builder(this)
                    .setTitle("Undo this purchase?")
                    .setMessage("Stock of " + item.getName() + " will go down by " + item.getBoughtQty() + ".")
                    .setPositiveButton("Undo", (d, w) ->
                            repository.unmarkBought(listId, item.getBarcode(), user, new RepoCallback<Void>() {
                                @Override public void onSuccess(Void result) { toast("Purchase undone"); }
                                @Override public void onError(String message) { toast(message); }
                            }))
                    .setNegativeButton("Cancel", null)
                    .show();
        }
    }

    @Override
    public void onQtyChanged(RestockItem item, int qty) {
        repository.setQty(listId, item.getBarcode(), qty, new RepoCallback<Void>() {
            @Override public void onSuccess(Void result) { }
            @Override public void onError(String message) { toast(message); }
        });
    }

    @Override
    public void onRemove(RestockItem item) {
        new AlertDialog.Builder(this)
                .setTitle("Remove " + item.getName() + "?")
                .setMessage("It will be taken off this list. It stays in the Low stock tab if it is still low.")
                .setPositiveButton("Remove", (d, w) ->
                        repository.removeItem(listId, item.getBarcode(), new RepoCallback<Void>() {
                            @Override public void onSuccess(Void result) { toast("Item removed"); }
                            @Override public void onError(String message) { toast(message); }
                        }))
                .setNegativeButton("Cancel", null)
                .show();
    }

    // ----------------------------------------------------------------- dialogs

    private void askReceivedQty(RestockItem item) {
        EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_NUMBER);
        input.setText(String.valueOf(adapter.effectiveQty(item)));
        input.setSelectAllOnFocus(true);

        int pad = (int) (24 * getResources().getDisplayMetrics().density);
        FrameLayout box = new FrameLayout(this);
        box.setPadding(pad, 8, pad, 0);
        box.addView(input);

        new AlertDialog.Builder(this)
                .setTitle("Received quantity")
                .setMessage(item.getName() + "\nHow many did you buy? This is added to stock.")
                .setView(box)
                .setPositiveButton("Add to stock", (d, w) -> {
                    final int qty = parsePositive(input.getText().toString());
                    if (qty < 1) {
                        toast("Enter a quantity of at least 1.");
                        return;
                    }
                    repository.markBought(listId, item.getBarcode(), qty, user, new RepoCallback<Void>() {
                        @Override public void onSuccess(Void result) {
                            toast("Stock updated: +" + qty + " " + item.getName());
                        }
                        @Override public void onError(String message) { toast(message); }
                    });
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private static int parsePositive(String s) {
        try {
            return Integer.parseInt(s.trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private void confirmFinish() {
        if (user == null || list == null) return;
        int bought = 0;
        for (RestockItem it : items) if (it.getBought()) bought++;
        int notBought = items.size() - bought;
        String message = bought + " of " + items.size() + " items bought."
                + (notBought > 0 ? "\nItems not bought stay in the Low stock tab." : "")
                + "\n\nAfter finishing, this list becomes read-only and moves to the Archive.";
        new AlertDialog.Builder(this)
                .setTitle("Finish " + list.displayName() + "?")
                .setMessage(message)
                .setPositiveButton("Finish list", (d, w) ->
                        repository.finishList(listId, list.displayName(), user, new RepoCallback<Void>() {
                            @Override public void onSuccess(Void result) { toast("List finished and archived"); }
                            @Override public void onError(String message) { toast(message); }
                        }))
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void confirmDelete() {
        if (user == null || list == null) return;
        new AlertDialog.Builder(this)
                .setTitle("Delete this list?")
                .setMessage("Nothing has been bought yet, so the list will simply be removed.")
                .setPositiveButton("Delete", (d, w) ->
                        repository.deleteList(listId, list.displayName(), user, new RepoCallback<Void>() {
                            @Override public void onSuccess(Void result) {
                                toast("List deleted");
                                finish();
                            }
                            @Override public void onError(String message) { toast(message); }
                        }))
                .setNegativeButton("Cancel", null)
                .show();
    }

    // ------------------------------------------------------------ copy / PDF

    private void copyList() {
        if (list == null) return;
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm == null) return;
        cm.setPrimaryClip(ClipData.newPlainText("TindaOne restock list", RestockExporter.buildText(list, items)));
        toast("List copied to clipboard");
    }

    private void savePdf() {
        if (list == null) return;
        PdfDocument pdf = RestockExporter.buildPdf(list, items);
        String name = RestockExporter.fileName(list);
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                Uri uri = RestockExporter.savePdfToDownloads(this, pdf, name);
                Snackbar.make(b.getRoot(), "Saved to Downloads/TindaOne", Snackbar.LENGTH_LONG)
                        .setAction("Open", v -> openPdf(uri))
                        .show();
            } else {
                Uri uri = RestockExporter.writeToCacheForShare(this, pdf, name);
                Intent send = new Intent(Intent.ACTION_SEND)
                        .setType("application/pdf")
                        .putExtra(Intent.EXTRA_STREAM, uri)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                send.setClipData(ClipData.newRawUri("", uri));
                startActivity(Intent.createChooser(send, "Save or share restock list"));
            }
        } catch (IOException e) {
            toast("Could not create the PDF.");
        } finally {
            pdf.close();
        }
    }

    private void openPdf(Uri uri) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW)
                    .setDataAndType(uri, "application/pdf")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
        } catch (ActivityNotFoundException e) {
            toast("No PDF viewer installed. Find the file in Downloads/TindaOne.");
        }
    }

    private void toast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
    }
}
