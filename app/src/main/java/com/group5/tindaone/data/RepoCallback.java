package com.group5.tindaone.data;

/** Result of an asynchronous Firestore/Auth operation. onError gets a plain-language message. */
public interface RepoCallback<T> {
    void onSuccess(T result);
    void onError(String message);
}
