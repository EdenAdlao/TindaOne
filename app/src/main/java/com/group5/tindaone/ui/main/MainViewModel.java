package com.group5.tindaone.ui.main;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;

import com.group5.tindaone.data.AuthRepository;
import com.group5.tindaone.model.AppUser;

/** Holds the signed-in user (name and role) so every screen can read it. */
public class MainViewModel extends ViewModel {

    private final MutableLiveData<AppUser> user = new MutableLiveData<>();
    private final MutableLiveData<String> authError = new MutableLiveData<>();

    public MainViewModel() {
        new AuthRepository().loadCurrentUser(new AuthRepository.Callback<AppUser>() {
            @Override public void onSuccess(AppUser result) { user.postValue(result); }
            @Override public void onError(String message) { authError.postValue(message); }
        });
    }

    public LiveData<AppUser> getUser() { return user; }
    public LiveData<String> getAuthError() { return authError; }
}
