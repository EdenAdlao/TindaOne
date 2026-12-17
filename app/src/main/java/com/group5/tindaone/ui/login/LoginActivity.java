package com.group5.tindaone.ui.login;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;

import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.ViewModelProvider;

import com.group5.tindaone.ui.main.MainActivity;
import com.group5.tindaone.databinding.ActivityLoginBinding;

public class LoginActivity extends AppCompatActivity {

    private ActivityLoginBinding b;
    private LoginViewModel viewModel;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        b = ActivityLoginBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());

        viewModel = new ViewModelProvider(this).get(LoginViewModel.class);

        viewModel.getLoading().observe(this, loading -> {
            boolean busy = Boolean.TRUE.equals(loading);
            b.progress.setVisibility(busy ? View.VISIBLE : View.GONE);
            b.btnLogin.setEnabled(!busy);
            b.tilEmail.setEnabled(!busy);
            b.tilPassword.setEnabled(!busy);
        });

        viewModel.getError().observe(this, message -> {
            b.tvError.setText(message);
            b.tvError.setVisibility(message == null ? View.GONE : View.VISIBLE);
        });

        viewModel.getLoggedIn().observe(this, user -> {
            if (user != null) {
                startActivity(new Intent(this, MainActivity.class));
                finish();
            }
        });

        b.btnLogin.setOnClickListener(v -> attemptLogin());
        b.etPassword.setOnEditorActionListener((view, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                attemptLogin();
                return true;
            }
            return false;
        });
    }

    private void attemptLogin() {
        String email = String.valueOf(b.etEmail.getText()).trim();
        String password = String.valueOf(b.etPassword.getText());

        b.tilEmail.setError(null);
        b.tilPassword.setError(null);

        if (email.isEmpty()) {
            b.tilEmail.setError("Enter your email");
            return;
        }
        if (password.isEmpty()) {
            b.tilPassword.setError("Enter your password");
            return;
        }

        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(b.getRoot().getWindowToken(), 0);

        viewModel.login(email, password);
    }
}
