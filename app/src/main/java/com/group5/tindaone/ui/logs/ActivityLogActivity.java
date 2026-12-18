package com.group5.tindaone.ui.logs;

import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;

import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.Query;
import com.group5.tindaone.databinding.ActivityLogsBinding;
import com.group5.tindaone.util.LogFormat;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** Admin: everyone's activity. Tindera (EXTRA_MINE = true): only her own. */
public class ActivityLogActivity extends AppCompatActivity {

    public static final String EXTRA_MINE = "mine";

    private ActivityLogsBinding b;
    private final LogAdapter adapter = new LogAdapter();
    private ListenerRegistration registration;
    private List<DocumentSnapshot> all = new ArrayList<>();
    private boolean mine;
    private String query = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        b = ActivityLogsBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());

        mine = getIntent().getBooleanExtra(EXTRA_MINE, false);
        b.tvTitle.setText(mine ? "My activity" : "Activity log");
        b.btnBack.setOnClickListener(v -> finish());

        b.recycler.setLayoutManager(new LinearLayoutManager(this));
        b.recycler.setAdapter(adapter);

        b.etSearch.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int st, int c, int a) { }
            @Override public void onTextChanged(CharSequence s, int st, int bf, int c) {
                query = s.toString().trim().toLowerCase(Locale.getDefault());
                applyFilter();
            }
            @Override public void afterTextChanged(Editable s) { }
        });
    }

    @Override
    protected void onStart() {
        super.onStart();
        String uid = FirebaseAuth.getInstance().getUid();
        if (uid == null) {
            finish();
            return;
        }
        Query q = FirebaseFirestore.getInstance().collection("activityLogs");
        // A Tindera's query has no orderBy, so no extra Firestore index is needed.
        q = mine ? q.whereEqualTo("userId", uid).limit(200)
                : q.orderBy("timestamp", Query.Direction.DESCENDING).limit(200);

        registration = q.addSnapshotListener((snap, e) -> {
            if (e != null || snap == null) {
                b.tvEmpty.setText("Could not load the activity log. Check your connection.");
                b.tvEmpty.setVisibility(View.VISIBLE);
                return;
            }
            all = new ArrayList<>(snap.getDocuments());
            if (mine) Collections.sort(all, (x, y) -> Long.compare(millis(y), millis(x)));
            applyFilter();
        });
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (registration != null) registration.remove();
    }

    private void applyFilter() {
        List<DocumentSnapshot> shown = new ArrayList<>();
        for (DocumentSnapshot d : all) {
            String text = (LogFormat.title(d) + " " + LogFormat.detail(d)).toLowerCase(Locale.getDefault());
            if (query.isEmpty() || text.contains(query)) shown.add(d);
        }
        adapter.submit(shown);
        b.tvEmpty.setText(all.isEmpty() ? "No activity yet." : "Nothing matches your search.");
        b.tvEmpty.setVisibility(shown.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private static long millis(DocumentSnapshot d) {
        Date t = d.getDate("timestamp");
        return t == null ? Long.MAX_VALUE : t.getTime();
    }
}