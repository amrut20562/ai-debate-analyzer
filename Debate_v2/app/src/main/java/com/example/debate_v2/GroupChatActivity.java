package com.example.debate_v2;

import android.content.Intent;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.CollectionReference;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.Query;

import java.util.HashMap;
import java.util.Map;
import java.io.IOException;
import java.util.concurrent.TimeUnit;
import android.widget.Toast;
import org.json.JSONObject;
import okhttp3.Call;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

public class GroupChatActivity extends AppCompatActivity {

    private RecyclerView recyclerView;
    private EditText messageInput;
    private ImageButton sendBtn;
    private TextView ideaTitle;
    private TextView calculateBtn;


    private FirebaseFirestore db;
    private FirebaseUser currentUser;

    private String ideaId;
    private String ideaName;
    private String currentUsername;


    private GroupChatAdapter adapter;
    private CollectionReference messagesRef;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_group_chat);

        recyclerView = findViewById(R.id.recyclerView);
        messageInput = findViewById(R.id.messageInput);
        sendBtn = findViewById(R.id.sendBtn);
        ideaTitle = findViewById(R.id.ideaTitle);
        calculateBtn = findViewById(R.id.calculateBtn);


        db = FirebaseFirestore.getInstance();
        currentUser = FirebaseAuth.getInstance().getCurrentUser();
        if (currentUser == null || TextUtils.isEmpty(getIntent().getStringExtra("ideaId"))) {
            finish();
            return;
        }
        findViewById(R.id.backButton).setOnClickListener(v -> finish());
        // Fetch username from Firestore
        db.collection("users")
                .document(currentUser.getUid())
                .get()
                .addOnSuccessListener(doc -> {
                    if (doc.exists()) {
                        currentUsername = doc.getString("name");
                    }
                });


        ideaId = getIntent().getStringExtra("ideaId");
        ideaName = getIntent().getStringExtra("ideaName");

        ideaTitle.setText(ideaName);

        messagesRef = db.collection("ideas")
                .document(ideaId)
                .collection("messages");

        adapter = new GroupChatAdapter(this, currentUser.getUid());
        recyclerView.setLayoutManager(new LinearLayoutManager(this));
        recyclerView.setAdapter(adapter);



        sendBtn.setOnClickListener(v -> sendMessage());
        calculateBtn.setOnClickListener(v -> analyze());

    }

    private void sendMessage() {
        String text = messageInput.getText().toString().trim();
        if (TextUtils.isEmpty(text)) return;

        if (currentUsername == null) {
            currentUsername = "Unknown";
        }

        Map<String, Object> message = new HashMap<>();
        message.put("message", text);
        message.put("username", currentUsername);
        message.put("firebaseUid", currentUser.getUid());
        message.put("timestamp", System.currentTimeMillis());

        messagesRef.add(message).addOnFailureListener(this, error -> {
            if (messageInput.length() == 0) messageInput.setText(text);
            Toast.makeText(this, R.string.sent_failed, Toast.LENGTH_SHORT).show();
        });
        messageInput.setText("");
    }



    private static final OkHttpClient client = new OkHttpClient.Builder()
            .readTimeout(3, TimeUnit.MINUTES).build();
    private Call analysis;

    @Override
    protected void onStart() {
        super.onStart();
        if (messagesRef == null) return;
        adapter.reset();
        messagesRef.orderBy("timestamp", Query.Direction.ASCENDING)
                .addSnapshotListener(this, (snapshot, error) -> {
                    if (snapshot == null || error != null) {
                        Toast.makeText(this, R.string.network_failed, Toast.LENGTH_LONG).show();
                        return;
                    }
                    boolean atEnd = !recyclerView.canScrollVertically(1);
                    for (var change : snapshot.getDocumentChanges()) adapter.apply(change);
                    int size = adapter.getItemCount();
                    findViewById(R.id.emptyChat).setVisibility(size == 0 ? View.VISIBLE : View.GONE);
                    if (atEnd && size > 0) recyclerView.scrollToPosition(size - 1);
                });
    }

    private void analyze() {
        if (analysis != null) return;
        if (adapter.getItemCount() == 0) {
            Toast.makeText(this, R.string.chat_empty, Toast.LENGTH_SHORT).show();
            return;
        }
        calculateBtn.setEnabled(false);
        calculateBtn.setText(R.string.analyzing);
        Request request = new Request.Builder().url(BuildConfig.DEBATE_API_URL + "/analyze/groupchat")
                .post(RequestBody.create("{\"ideaId\":" + JSONObject.quote(ideaId) + "}",
                        okhttp3.MediaType.get("application/json"))).build();
        analysis = client.newCall(request);
        analysis.enqueue(new okhttp3.Callback() {
            @Override
            public void onFailure(@NonNull Call call, @NonNull IOException error) {
                complete(call, null, null);
            }

            @Override
            public void onResponse(@NonNull Call call, @NonNull Response response) {
                try (Response ignored = response) {
                    if (!response.isSuccessful() || response.body() == null) {
                        complete(call, null, null);
                        return;
                    }
                    JSONObject payload = new JSONObject(response.body().string());
                    JSONObject result = payload.optJSONObject("result");
                    if (result == null) {
                        complete(call, null, payload.optString("message", null));
                        return;
                    }
                    JSONObject summary = result.getJSONObject("summary");
                    // Full chat text stays in Firestore, outside Android's intent size limit.
                    summary.remove("conversation_with_sentiment");
                    Intent intent = new Intent(GroupChatActivity.this, ResultActivity.class);
                    intent.putExtra("winnerName", result.getJSONObject("winner").getString("username"));
                    intent.putExtra("summary", summary.toString());
                    intent.putExtra("ideaTitle", result.getJSONObject("idea").getString("title"));
                    intent.putExtra("ideaId", ideaId);
                    intent.putExtra("participants", result.getJSONArray("participants").toString());
                    complete(call, intent, null);
                } catch (Exception error) {
                    complete(call, null, null);
                }
            }
        });
    }

    private void complete(Call call, Intent result, String message) {
        runOnUiThread(() -> {
            if (analysis != call || isFinishing() || isDestroyed()) return;
            analysis = null;
            calculateBtn.setEnabled(true);
            calculateBtn.setText(R.string.analyze);
            if (result != null) startActivity(result);
            else Toast.makeText(this, message == null ? getString(R.string.failed_analysis) : message,
                    Toast.LENGTH_LONG).show();
        });
    }

    @Override
    protected void onDestroy() {
        if (analysis != null) analysis.cancel();
        super.onDestroy();
    }
}
