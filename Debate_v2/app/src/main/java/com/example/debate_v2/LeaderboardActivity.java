package com.example.debate_v2;

import android.os.Bundle;

import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;



import java.util.ArrayList;
import java.util.List;


public class LeaderboardActivity extends AppCompatActivity {

    RecyclerView recyclerView;
    LeaderboardAdapter adapter;
    List<LeaderboardModel> list = new ArrayList<>();


    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_leaderboard);

        recyclerView = findViewById(R.id.leaderboardRecycler);
        recyclerView.setLayoutManager(new LinearLayoutManager(this));

        adapter = new LeaderboardAdapter(list);
        recyclerView.setAdapter(adapter);

        findViewById(R.id.backButton).setOnClickListener(v -> finish());
        android.widget.TextView status = findViewById(R.id.listStatus);
        // Rank the same snapshot as the report, even if another analysis has since run.
        String raw = getIntent().getStringExtra("participants");
        try {
            org.json.JSONArray participants = new org.json.JSONArray(raw == null ? "[]" : raw);
            for (int i = 0; i < participants.length(); i++) {
                org.json.JSONObject person = participants.optJSONObject(i);
                if (person != null && person.has("score")) {
                    list.add(new LeaderboardModel(person.optString("username", "Member"),
                            person.optDouble("score", 0)));
                }
            }
            list.sort((a, b) -> Double.compare(b.getScore(), a.getScore()));
            adapter.notifyItemRangeInserted(0, list.size());
            if (list.isEmpty()) status.setText(R.string.no_scores);
            else status.setVisibility(android.view.View.GONE);
        } catch (org.json.JSONException malformed) {
            status.setText(R.string.result_failed);
        }
    }
}
