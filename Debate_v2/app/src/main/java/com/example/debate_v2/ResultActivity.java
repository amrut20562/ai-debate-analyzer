package com.example.debate_v2;

import android.content.Intent;
import android.os.Bundle;
import android.widget.TextView;
import androidx.appcompat.app.AppCompatActivity;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.util.HashMap;
import java.util.Map;

public class ResultActivity extends AppCompatActivity {
    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_result);
        findViewById(R.id.backButton).setOnClickListener(v -> finish());
        Intent data = getIntent();
        ((TextView) findViewById(R.id.ideaTitleResult)).setText(data.getStringExtra("ideaTitle"));
        ((TextView) findViewById(R.id.winnerText)).setText(data.getStringExtra("winnerName"));
        TextView summary = findViewById(R.id.summaryText);
        try {
            Map<String, String> names = new HashMap<>();
            JSONArray participants = new JSONArray(data.getStringExtra("participants"));
            for (int i = 0; i < participants.length(); i++) {
                JSONObject person = participants.getJSONObject(i);
                names.put(person.getString("firebaseUid"), person.optString("username", "Member"));
            }
            JSONObject report = new JSONObject(data.getStringExtra("summary"));
            summary.setText(new DebateReport(this, report, names).overview());
        } catch (JSONException | NullPointerException malformed) {
            summary.setText(R.string.summary_missing);
        }
        findViewById(R.id.leaderboardBtn).setOnClickListener(v -> startActivity(
                new Intent(this, LeaderboardActivity.class).putExtra("ideaId", data.getStringExtra("ideaId"))
                        .putExtra("participants", data.getStringExtra("participants"))));
    }
}
