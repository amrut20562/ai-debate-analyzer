package com.example.debate_v2;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.util.Log;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

public class CallLobbyActivity extends AppCompatActivity {

    private static final int REQ_AUDIO = 1001;
    private String ideaId;
    private static final String TAG = "CallLobbyActivity";




    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Log.d(TAG, "onCreate started");

        Log.d("CALL_DEBUG", "CallLobbyActivity onCreate");
        setContentView(R.layout.activity_call_lobby);

        ideaId = getIntent().getStringExtra("IDEA_ID");



        TextView txt = findViewById(R.id.tvJoinPrompt);
        Button btnJoin = findViewById(R.id.btnJoinCall);
        Button btnCancel = findViewById(R.id.btnCancelCall);

        String title = getIntent().getStringExtra("TITLE");
        if (title != null && !title.isEmpty()) txt.setText(title);

        btnJoin.setOnClickListener(v -> {
            if (hasAudioPermission()) {
                startCall();
            } else {
                requestAudioPermission();
            }
        });

        btnCancel.setOnClickListener(v -> finish());
    }

    private boolean hasAudioPermission() {
        return ContextCompat.checkSelfPermission(
                this, Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED;
    }

    private void requestAudioPermission() {
        ActivityCompat.requestPermissions(
                this,
                new String[]{Manifest.permission.RECORD_AUDIO},
                REQ_AUDIO
        );
    }

    private void startCall() {
        String user = com.google.firebase.auth.FirebaseAuth.getInstance().getUid();
        if (user == null || ideaId == null) {
            finish();
            return;
        }
        Button join = findViewById(R.id.btnJoinCall);
        join.setEnabled(false);
        var db = com.google.firebase.firestore.FirebaseFirestore.getInstance();
        var call = db.collection("ideas").document(ideaId).collection("groupCall").document("active");
        String channel = "idea_" + ideaId;
        db.runTransaction(transaction -> {
            var current = transaction.get(call);
            if (current.exists() && !Boolean.FALSE.equals(current.getBoolean("isActive"))) {
                return user.equals(current.getString("initiatorUid"));
            }
            java.util.Map<String, Object> data = new java.util.HashMap<>();
            data.put("channelName", channel);
            data.put("initiatorUid", user);
            data.put("isActive", true);
            data.put("startedAt", System.currentTimeMillis());
            transaction.set(call, data);
            return true;
        }).addOnSuccessListener(initiator -> {
            if (isFinishing() || isDestroyed()) return;
            startActivity(new Intent(this, AgoraAudioCallActivity.class)
                    .putExtra("CHANNEL_NAME", channel).putExtra("IS_INITIATOR", initiator)
                    .putExtra("IDEA_ID", ideaId));
            finish();
        }).addOnFailureListener(e -> {
            join.setEnabled(true);
            Toast.makeText(this, R.string.network_failed, Toast.LENGTH_SHORT).show();
        });
    }

    @Override
    public void onRequestPermissionsResult(
            int requestCode,
            @NonNull String[] permissions,
            @NonNull int[] grantResults
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);

        if (requestCode == REQ_AUDIO &&
                grantResults.length > 0 &&
                grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            startCall();
        } else {
            Toast.makeText(this, R.string.call_permission, Toast.LENGTH_SHORT).show();
        }
    }
}
