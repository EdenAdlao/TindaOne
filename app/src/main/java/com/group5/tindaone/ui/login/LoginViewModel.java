package com.group5.tindaone.ui.login;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;

import com.group5.tindaone.data.AuthRepository;
import com.group5.tindaone.model.AppUser;

public class LoginViewModel extends ViewModel {

    private final AuthRepository repository = new AuthRepository();
    private final MutableLiveData<Boolean> loading = new MutableLiveData<>(false);
    private final MutableLiveData<String> error = new MutableLiveData<>();
    private final MutableLiveData<AppUser> loggedIn = new MutableLiveData<>();

    private final AuthRepository.Callback<AppUser> callback =
            new AuthRepository.Callback<AppUser>() {
                @Override public void onSuccess(AppUser user) {
                    loading.postValue(false);
                    loggedIn.postValue(user);
                }
                @Override public void onError(String message) {
                    loading.postValue(false);
                    error.postValue(message);
                }
            };

    public LoginViewModel() {
        // Already signed in from a previous session? Skip the form and go straight in.
        if (repository.isSignedIn()) {
            loading.setValue(true);
            repository.loadCurrentUser(callback);
        }
    }

    public LiveData<Boolean> getLoading() { return loading; }
    public LiveData<String> getError() { return error; }
    public LiveData<AppUser> getLoggedIn() { return loggedIn; }

    public void login(String email, String password) {
        loading.setValue(true);
        error.setValue(null);
        repository.signIn(email, password, callback);
    }
}
