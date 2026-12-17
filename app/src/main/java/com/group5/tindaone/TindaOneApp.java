package com.group5.tindaone;

import android.app.Application;

import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.FirebaseFirestoreSettings;
import com.google.firebase.firestore.PersistentCacheSettings;

/** Runs once when the app starts. Turns on Firestore offline persistence. */
public class TindaOneApp extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        // Must run before any other Firestore call. Lets operators scan and view
        // prices while offline; changes sync automatically when the internet returns.
        FirebaseFirestoreSettings settings = new FirebaseFirestoreSettings.Builder()
                .setLocalCacheSettings(PersistentCacheSettings.newBuilder().build())
                .build();
        FirebaseFirestore.getInstance().setFirestoreSettings(settings);
    }
}
