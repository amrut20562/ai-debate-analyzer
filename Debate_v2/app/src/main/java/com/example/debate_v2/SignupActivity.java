package com.example.debate_v2;

import android.content.Intent;
import android.os.Bundle;
import android.util.Patterns;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;

import com.google.firebase.FirebaseNetworkException;
import com.google.firebase.auth.FirebaseAuth;

public class SignupActivity extends AppCompatActivity {
    private final FirebaseAuth auth = FirebaseAuth.getInstance();
    private Button submit, switchMode;
    private EditText name, email, password;
    private boolean registering;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (auth.getCurrentUser() != null) {
            startActivity(new Intent(this, MainActivity.class));
            finish();
            return;
        }
        setContentView(R.layout.activity_signup);
        submit = findViewById(R.id.loginbtn);
        switchMode = findViewById(R.id.signupLink);
        name = findViewById(R.id.nameInput);
        email = findViewById(R.id.emailInput);
        password = findViewById(R.id.passwordInput);
        registering = state != null && state.getBoolean("registering");
        renderMode();
        switchMode.setOnClickListener(v -> {
            registering = !registering;
            password.getText().clear();
            renderMode();
        });
        submit.setOnClickListener(v -> authenticate());
        password.setOnEditorActionListener((v, action, event) -> {
            if (action != EditorInfo.IME_ACTION_DONE) return false;
            authenticate();
            return true;
        });
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle state) {
        state.putBoolean("registering", registering);
        super.onSaveInstanceState(state);
    }

    private void renderMode() {
        findViewById(R.id.nameCard).setVisibility(registering ? View.VISIBLE : View.GONE);
        ((TextView) findViewById(R.id.taglineText)).setText(registering ? R.string.signup_title : R.string.welcome);
        ((TextView) findViewById(R.id.authHint)).setText(registering ? R.string.signup_hint : R.string.welcome_hint);
        submit.setText(registering ? R.string.register : R.string.login);
        switchMode.setText(registering ? R.string.to_login : R.string.to_signup);
        name.setError(null);
        email.setError(null);
        password.setError(null);
    }

    private void authenticate() {
        if (!submit.isEnabled()) return;
        String displayName = name.getText().toString().trim();
        String address = email.getText().toString().trim();
        String secret = password.getText().toString();
        if (registering && displayName.isEmpty()) {
            name.setError(getString(R.string.missing_name));
            name.requestFocus();
        } else if (!Patterns.EMAIL_ADDRESS.matcher(address).matches()) {
            email.setError(getString(R.string.bad_email));
            email.requestFocus();
        } else if (secret.isEmpty() || (registering && secret.length() < 6)) {
            password.setError(getString(registering ? R.string.short_password : R.string.bad_password));
            password.requestFocus();
        } else {
            submit.setEnabled(false);
            switchMode.setEnabled(false);
            submit.setText(R.string.wait_auth);
            (registering ? auth.createUserWithEmailAndPassword(address, secret)
                         : auth.signInWithEmailAndPassword(address, secret))
                    .addOnCompleteListener(task -> {
                        if (isFinishing() || isDestroyed()) return;
                        if (task.isSuccessful()) {
                            Intent next = new Intent(this, registering ? NameActivity.class : MainActivity.class);
                            if (registering) next.putExtra("NAME", displayName);
                            startActivity(next);
                            finish();
                        } else {
                            submit.setEnabled(true);
                            switchMode.setEnabled(true);
                            renderMode();
                            int message = task.getException() instanceof FirebaseNetworkException
                                    ? R.string.network_failed
                                    : registering ? R.string.signup_failed : R.string.login_failed;
                            Toast.makeText(this, message, Toast.LENGTH_LONG).show();
                        }
                    });
        }
    }
}
