package com.group5.tindaone.data;

import com.google.firebase.FirebaseNetworkException;
import com.google.firebase.FirebaseTooManyRequestsException;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException;
import com.google.firebase.auth.FirebaseAuthInvalidUserException;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.FirebaseFirestoreException;
import com.group5.tindaone.model.AppUser;

/** Sign in, sign out, and loading the signed-in user's profile (name and role). */
public class AuthRepository {

    public interface Callback<T> {
        void onSuccess(T result);
        void onError(String message);   // already written in plain language
    }

    private final FirebaseAuth auth = FirebaseAuth.getInstance();
    private final FirebaseFirestore db = FirebaseFirestore.getInstance();

    public boolean isSignedIn() { return auth.getCurrentUser() != null; }

    public void signOut() { auth.signOut(); }

    public void signIn(String email, String password, Callback<AppUser> callback) {
        auth.signInWithEmailAndPassword(email, password)
                .addOnSuccessListener(result -> loadCurrentUser(callback))
                .addOnFailureListener(e -> callback.onError(friendlyMessage(e)));
    }

    /**
     * Reads users/{uid}. The document ID must be the Firebase Auth UID.
     * Signs the person out if the profile is missing or the account is deactivated.
     */
    public void loadCurrentUser(Callback<AppUser> callback) {
        FirebaseUser firebaseUser = auth.getCurrentUser();
        if (firebaseUser == null) {
            callback.onError("Please sign in.");
            return;
        }
        db.collection("users").document(firebaseUser.getUid()).get()
                .addOnSuccessListener(snap -> {
                    AppUser user = snap.exists() ? snap.toObject(AppUser.class) : null;
                    if (user == null) {
                        auth.signOut();
                        callback.onError("This account is not set up in the store yet. "
                                + "Ask the owner (Admin).");
                        return;
                    }
                    if (!user.getIsActive()) {
                        auth.signOut();
                        callback.onError("This account has been deactivated.");
                        return;
                    }
                    callback.onSuccess(user);
                })
                .addOnFailureListener(e -> callback.onError(friendlyMessage(e)));
    }

    private static String friendlyMessage(Exception e) {
        if (e instanceof FirebaseAuthInvalidUserException
                || e instanceof FirebaseAuthInvalidCredentialsException) {
            return "Wrong email or password.";
        }
        if (e instanceof FirebaseNetworkException) {
            return "No internet connection. Please try again.";
        }
        if (e instanceof FirebaseTooManyRequestsException) {
            return "Too many attempts. Please wait a moment and try again.";
        }
        if (e instanceof FirebaseFirestoreException) {
            switch (((FirebaseFirestoreException) e).getCode()) {
                case UNAVAILABLE:
                    return "No internet connection. Please try again.";
                case PERMISSION_DENIED:
                    return "Permission denied. Check your Firestore security rules.";
                default:
                    break;
            }
        }
        return "Something went wrong. Please try again.";
    }
}
