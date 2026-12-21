package com.example.debate_v2;

import android.content.Intent;
import android.os.Bundle;
import android.widget.DatePicker;
import android.widget.Toast;
import androidx.appcompat.app.AppCompatActivity;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.SetOptions;

import java.util.Collections;

public class BirthDateActivity extends AppCompatActivity {

    private FirebaseFirestore db;
    private FirebaseAuth mAuth;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_birth_date);

        // Initialize Firebase
        db = FirebaseFirestore.getInstance();
        mAuth = FirebaseAuth.getInstance();

        DatePicker date = findViewById(R.id.birthDate);
        date.setMaxDate(System.currentTimeMillis());
        findViewById(R.id.nextButton).setOnClickListener(v -> {
            date.clearFocus();
            saveToFirestore(date.getDayOfMonth() + "/" + (date.getMonth() + 1) + "/" + date.getYear());
        });
        findViewById(R.id.backButton).setOnClickListener(v -> finish());
    }

    private void saveToFirestore(String birthDate) {
        FirebaseUser user = mAuth.getCurrentUser();
        if (user != null) {
            db.collection("users").document(user.getUid())
                    .set(Collections.singletonMap("birthDate", birthDate), SetOptions.merge())
                    .addOnSuccessListener(aVoid -> {
                        Intent intent = new Intent(BirthDateActivity.this, GenderActivity.class);
                        startActivity(intent);
                    })
                    .addOnFailureListener(e -> {
                        Toast.makeText(this, "Failed to save: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                    });
        }
    }
}
