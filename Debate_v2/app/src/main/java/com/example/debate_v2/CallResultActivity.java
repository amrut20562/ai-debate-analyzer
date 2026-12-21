package com.example.debate_v2;

import android.os.Bundle;
import android.util.Log;
import android.widget.TextView;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.firebase.firestore.FirebaseFirestore;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

public class CallResultActivity extends AppCompatActivity {

    private String jobId;
    private String ideaId;
    private String callId;
    private Map<String, String> uidToName = new HashMap<>();

    private TextView txtWinner;
    private TextView txtSummary;
    private TextView txtTranscript;

    private RecyclerView recyclerScoreboard;
    private ScoreboardAdapter scoreboardAdapter;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_call_result);

        findViewById(R.id.backButton).setOnClickListener(v -> finish());
        txtWinner = findViewById(R.id.txtWinner);
        txtSummary = findViewById(R.id.txtSummary);
        txtTranscript = findViewById(R.id.txtTranscript);

        recyclerScoreboard = findViewById(R.id.recyclerScoreboard);
        recyclerScoreboard.setLayoutManager(new LinearLayoutManager(this));

        scoreboardAdapter = new ScoreboardAdapter();
        recyclerScoreboard.setAdapter(scoreboardAdapter);

        jobId = getIntent().getStringExtra("JOB_ID");
        ideaId = getIntent().getStringExtra("IDEA_ID");
        callId = getIntent().getStringExtra("CALL_ID");

        if (ideaId != null && callId != null) {
            fetchResultFromFirestore();
        } else if (jobId != null) {
            fetchResultFromApi();
        }
    }

    // ---------------------------------------------------------
    // Fetch result directly from Firestore
    // ---------------------------------------------------------

    private void fetchResultFromFirestore() {

        FirebaseFirestore.getInstance()
                .collection("ideas")
                .document(ideaId)
                .collection("groupCalls")
                .document("history")
                .collection("calls")
                .document(callId)
                .get()
                .addOnSuccessListener(doc -> {

                    if (!doc.exists()) {
                        fallback();
                        return;
                    }

                    String winnerUid = doc.getString("winnerFirebaseUid");

                    JSONObject summary = null;

                    Object summaryObj = doc.get("summary");
                    if (summaryObj instanceof Map) {
                        summary = new JSONObject((Map) summaryObj);
                    }

                    List<ScoreboardItem> items = new ArrayList<>();

                    Object scoresObj = doc.get("scores");
                    if (scoresObj == null)
                        scoresObj = doc.get("scoreboard");

                    if (scoresObj == null) {
                        Object ui = doc.get("ui");
                        if (ui instanceof Map) {
                            scoresObj = ((Map<?, ?>) ui).get("scoreboard");
                            if (scoresObj == null)
                                scoresObj = ((Map<?, ?>) ui).get("scores");
                        }
                    }

                    if (scoresObj instanceof List) {

                        List<?> list = (List<?>) scoresObj;

                        for (Object obj : list) {

                            if (obj instanceof Map) {

                                Map<?, ?> map = (Map<?, ?>) obj;

                                ScoreboardItem item = new ScoreboardItem();

                                item.firebaseUid = getMapString(
                                        map,
                                        "firebaseUid",
                                        "uid",
                                        "userId",
                                        "user_id");

                                Object scoreVal = getMapValue(map, "score", "points", "value");

                                if (scoreVal instanceof Number) {
                                    item.score = ((Number) scoreVal).doubleValue();
                                }

                                if (item.firebaseUid != null) {
                                    items.add(item);
                                }
                            }
                        }

                    } else if (scoresObj instanceof Map) {

                        Map<?, ?> map = (Map<?, ?>) scoresObj;

                        for (Map.Entry<?, ?> entry : map.entrySet()) {

                            ScoreboardItem item = new ScoreboardItem();

                            item.firebaseUid = String.valueOf(entry.getKey());

                            if (entry.getValue() instanceof Number) {
                                item.score = ((Number) entry.getValue()).doubleValue();
                            }

                            items.add(item);
                        }
                    }

                    updateUI(winnerUid, summary, items);
                })
                .addOnFailureListener(e -> fallback());
    }

    // ---------------------------------------------------------
    // Helper methods
    // ---------------------------------------------------------

    private String getMapString(Map<?, ?> map, String... keys) {

        for (String key : keys) {

            Object val = map.get(key);

            if (val instanceof String)
                return (String) val;
        }

        return null;
    }

    private Object getMapValue(Map<?, ?> map, String... keys) {

        for (String key : keys) {

            Object val = map.get(key);

            if (val != null)
                return val;
        }

        return null;
    }

    // ---------------------------------------------------------
    // Update UI
    // ---------------------------------------------------------

    private void updateUI(String winnerUid, JSONObject summary, List<ScoreboardItem> scoreboardItems) {

        scoreboardItems.sort((a, b) -> Double.compare(b.score, a.score));
        Map<String, String> names = uidToName;
        for (ScoreboardItem item : scoreboardItems) names.put(item.firebaseUid, item.firebaseUid);
        if (winnerUid != null) names.put(winnerUid, winnerUid);
        List<com.google.android.gms.tasks.Task<?>> pending = new ArrayList<>();
        for (String uid : names.keySet()) {
            if (uid.isEmpty() || uid.contains("/")) continue;
            pending.add(FirebaseFirestore.getInstance().collection("users").document(uid).get()
                    .continueWith(task -> {
                        if (task.isSuccessful()) {
                            String name = task.getResult().getString("name");
                            if (name != null && !name.isEmpty()) names.put(uid, name);
                        }
                        return null;
                    }));
        }
        com.google.android.gms.tasks.Tasks.whenAllComplete(pending).addOnCompleteListener(task -> {
            if (isDestroyed() || isFinishing()) return;
            for (ScoreboardItem item : scoreboardItems) item.displayName = names.get(item.firebaseUid);
            scoreboardAdapter.setItems(scoreboardItems);
            txtWinner.setText(winnerUid == null ? getString(R.string.no_verdict) : names.get(winnerUid));
            if (summary == null) {
                txtSummary.setText(R.string.summary_missing);
                return;
            }
            DebateReport report = new DebateReport(this, summary, names);
            txtSummary.setText(report.overview());
            txtTranscript.setText(report.transcript());
        });
    }

    private void fallback() {
        if (jobId != null) fetchResultFromApi();
        else txtWinner.setText(R.string.result_failed);
    }

    private void fetchResultFromApi() {

        new Thread(() -> {

            try {

                String url = BuildConfig.DEBATE_API_URL + "/analyze/result/" + jobId;

                String response = HttpUtils.get(url);

                JSONObject json = new JSONObject(response);

                if ("done".equals(json.getString("status"))) {

                    JSONObject result = json.getJSONObject("result");

                    JSONObject ui = result.optJSONObject("ui");

                    if (ui == null) {
                        runOnUiThread(() -> txtWinner.setText("Result structure error"));
                        return;
                    }

                    JSONObject summary = result.getJSONObject("summary");

                    String winnerUid = ui.isNull("winnerFirebaseUid") ? null : ui.optString("winnerFirebaseUid");

                    JSONArray scoreboardJson = ui.getJSONArray("scoreboard");

                    List<ScoreboardItem> items = new ArrayList<>();

                    for (int i = 0; i < scoreboardJson.length(); i++) {

                        JSONObject o = scoreboardJson.getJSONObject(i);

                        ScoreboardItem item = new ScoreboardItem();

                        item.firebaseUid = o.getString("firebaseUid");
                        item.score = o.getDouble("score");

                        items.add(item);
                    }

                    runOnUiThread(() -> updateUI(winnerUid, summary, items));
                } else {
                    runOnUiThread(() -> txtWinner.setText(R.string.result_failed));
                }

            } catch (Exception e) {

                runOnUiThread(() -> txtWinner.setText(R.string.result_failed));
            }

        }).start();
    }

}
