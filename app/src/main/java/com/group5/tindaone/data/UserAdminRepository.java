package com.group5.tindaone.data;

import android.content.Context;

import com.google.firebase.FirebaseApp;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException;
import com.google.firebase.auth.FirebaseAuthUserCollisionException;
import com.google.firebase.auth.FirebaseAuthWeakPasswordException;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.WriteBatch;
import com.group5.tindaone.model.AppUser;

import java.util.HashMap;
import java.util.Map;

/** Admin-only account management: create Tinderas, deactivate/reactivate, delete accounts. */
public class UserAdminRepository {

    private static final String SECONDARY_APP = "tindera-creator";

    private final FirebaseFirestore db = FirebaseFirestore.getInstance();

    /**
     * Creating an account with FirebaseAuth normally signs the app in as the NEW user,
     * which would log the Admin out. To avoid that, the account is created through a
     * separate "secondary" Firebase app instance. The Admin stays signed in.
     */
    public void createTindera(Context context, String name, String email, String password,
                              RepoCallback<Void> callback) {
        FirebaseApp secondary;
        try {
            secondary = FirebaseApp.getInstance(SECONDARY_APP);
        } catch (IllegalStateException e) {
            secondary = FirebaseApp.initializeApp(context.getApplicationContext(),
                    FirebaseApp.getInstance().getOptions(), SECONDARY_APP);
        }
        final FirebaseAuth secondaryAuth = FirebaseAuth.getInstance(secondary);

        secondaryAuth.createUserWithEmailAndPassword(email, password)
                .addOnSuccessListener(result -> {
                    String uid = result.getUser().getUid();
                    secondaryAuth.signOut();

                    Map<String, Object> profile = new HashMap<>();
                    profile.put("name", name);
                    profile.put("email", email);
                    profile.put("role", "tindera");
                    profile.put("isActive", true);
                    profile.put("createdAt", FieldValue.serverTimestamp());

                    db.collection("users").document(uid).set(profile)
                            .addOnSuccessListener(v -> callback.onSuccess(null))
                            .addOnFailureListener(e -> callback.onError(
                                    "The login was created but the profile could not be saved. "
                                            + "Check your Firestore rules, then add a users/" + uid
                                            + " document by hand."));
                })
                .addOnFailureListener(e -> callback.onError(authMessage(e)));
    }

    /** Deactivated accounts are blocked at login. Also writes an activity log entry. */
    public void setActive(AppUser admin, AppUser target, boolean active, RepoCallback<Void> callback) {
        DocumentReference userRef = db.collection("users").document(target.getUid());
        DocumentReference logRef = db.collection("activityLogs").document();

        Map<String, Object> log = new HashMap<>();
        log.put("userId", admin.getUid());
        log.put("userName", admin.getName());
        log.put("action", active ? "user_reactivated" : "user_deactivated");
        log.put("field", "isActive");
        log.put("productName", target.getName());   // name of the affected account
        log.put("oldValue", !active);
        log.put("newValue", active);
        log.put("timestamp", FieldValue.serverTimestamp());

        WriteBatch batch = db.batch();
        batch.update(userRef, "isActive", active);
        batch.set(logRef, log);
        NotificationData.post(batch, admin.isAdmin(), active ? "user_reactivated" : "user_deactivated", "Staff Account Updated",
                admin.getName() + (active ? " reactivated " : " deactivated ") + target.getName(), null, admin.getUid());
        batch.commit()
                .addOnSuccessListener(v -> callback.onSuccess(null))
                .addOnFailureListener(e -> callback.onError("Could not update the account. "
                        + "This action needs internet."));
    }

    public void deleteUser(AppUser admin, AppUser target, RepoCallback<Void> callback) {
        DocumentReference userRef = db.collection("users").document(target.getUid());
        DocumentReference logRef = db.collection("activityLogs").document();

        Map<String, Object> log = new HashMap<>();
        log.put("userId", admin.getUid());
        log.put("userName", admin.getName());
        log.put("action", "user_deleted");
        log.put("field", "account");
        log.put("productName", target.getName());
        log.put("oldValue", "active");
        log.put("newValue", "deleted");
        log.put("timestamp", FieldValue.serverTimestamp());

        WriteBatch batch = db.batch();
        batch.delete(userRef);
        batch.set(logRef, log);
        NotificationData.post(batch, admin.isAdmin(), "user_deleted", "Staff Account Deleted",
                admin.getName() + " permanently deleted account for " + target.getName(), null, admin.getUid());
        batch.commit()
                .addOnSuccessListener(v -> callback.onSuccess(null))
                .addOnFailureListener(e -> callback.onError("Could not delete account. This action needs internet."));
    }

    private static String authMessage(Exception e) {
        if (e instanceof FirebaseAuthUserCollisionException) {
            return "That email is already registered.";
        }
        if (e instanceof FirebaseAuthWeakPasswordException) {
            return "Password is too weak. Use at least 6 characters.";
        }
        if (e instanceof FirebaseAuthInvalidCredentialsException) {
            return "That email address is not valid.";
        }
        return "Something went wrong. Check your internet connection and try again.";
    }
}
