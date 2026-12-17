package com.group5.tindaone.ui.users;

import android.os.Bundle;
import android.util.Patterns;
import android.view.View;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.group5.tindaone.databinding.ActivityAddTinderaBinding;
import com.group5.tindaone.data.RepoCallback;
import com.group5.tindaone.data.UserAdminRepository;

/** Admin: create a Tindera login (Firebase Auth) and profile (users/{uid}). */
public class AddTinderaActivity extends AppCompatActivity {

    private ActivityAddTinderaBinding b;
    private final UserAdminRepository repository = new UserAdminRepository();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        b = ActivityAddTinderaBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());

        b.btnBack.setOnClickListener(v -> finish());
        b.btnCreate.setOnClickListener(v -> create());
    }

    private void create() {
        String name = b.etName.getText() == null ? "" : b.etName.getText().toString().trim();
        String email = b.etEmail.getText() == null ? "" : b.etEmail.getText().toString().trim();
        String password = b.etPassword.getText() == null ? "" : b.etPassword.getText().toString();

        b.tilName.setError(null);
        b.tilEmail.setError(null);
        b.tilPassword.setError(null);
        b.tvError.setVisibility(View.GONE);

        if (name.isEmpty()) { b.tilName.setError("Enter the Tindera's name"); return; }
        if (!Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            b.tilEmail.setError("Enter a valid email");
            return;
        }
        if (password.length() < 6) {
            b.tilPassword.setError("At least 6 characters");
            return;
        }

        setBusy(true);
        repository.createTindera(this, name, email, password, new RepoCallback<Void>() {
            @Override public void onSuccess(Void result) {
                Toast.makeText(AddTinderaActivity.this,
                        "Account created for " + name, Toast.LENGTH_LONG).show();
                finish();
            }
            @Override public void onError(String message) {
                setBusy(false);
                b.tvError.setText(message);
                b.tvError.setVisibility(View.VISIBLE);
            }
        });
    }

    private void setBusy(boolean busy) {
        b.progress.setVisibility(busy ? View.VISIBLE : View.GONE);
        b.btnCreate.setEnabled(!busy);
    }
}
