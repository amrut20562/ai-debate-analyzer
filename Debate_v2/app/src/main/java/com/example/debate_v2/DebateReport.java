package com.example.debate_v2;

import android.content.Context;
import android.graphics.Typeface;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.StyleSpan;

import org.json.JSONArray;
import org.json.JSONObject;
import java.util.Map;

/** Renders both chat and voice reports, including older reports without a judge. */
final class DebateReport {
    private final Context context;
    private final JSONObject summary;
    private final JSONObject speakers;
    private final Map<String, String> names;

    DebateReport(Context context, JSONObject summary, Map<String, String> names) {
        this.context = context;
        this.summary = summary;
        this.speakers = summary.optJSONObject("speaker_mapping");
        this.names = names;
    }

    private String name(String speaker) {
        if (speaker.isEmpty() || "null".equals(speaker)) return "—";
        String uid = speakers == null ? speaker : speakers.optString(speaker, speaker);
        return names.getOrDefault(uid, uid);
    }

    private String readable(String text) {
        JSONObject scores = summary.optJSONObject("scores");
        if (scores != null) {
            for (var ids = scores.keys(); ids.hasNext();) {
                String id = ids.next();
                text = text.replace(id, name(id));
            }
        }
        return text;
    }

    private void heading(SpannableStringBuilder out, int title) {
        if (out.length() > 0) out.append("\n\n");
        int start = out.length();
        out.append(context.getString(title));
        int end = out.length();
        out.setSpan(new ForegroundColorSpan(context.getColor(R.color.ink)), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        out.setSpan(new StyleSpan(Typeface.BOLD), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        out.setSpan(new RelativeSizeSpan(1.24f), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        out.append("\n");
    }

    CharSequence overview() {
        SpannableStringBuilder out = new SpannableStringBuilder();
        JSONObject data = summary.optJSONObject("metadata");
        if (data != null) {
            out.append(data.optInt("total_speakers") + " speakers     " + data.optInt("total_segments") + " contributions");
        }
        JSONObject judge = summary.optJSONObject("ai_judge");
        if (judge != null) {
            heading(out, R.string.verdict);
            String verdict = judge.optString("judge_verdict", "");
            String reason = judge.optString("winner_reason", "");
            if (!reason.isEmpty() && !reason.equals(verdict)) out.append(readable(reason)).append("\n");
            out.append(readable(verdict));
            JSONArray moments = judge.optJSONArray("key_moments");
            if (moments != null && moments.length() > 0) {
                heading(out, R.string.highlights);
                for (int i = 0; i < moments.length(); i++) {
                    if (i > 0) out.append("\n");
                    out.append("•  ").append(readable(moments.optString(i)));
                }
            }
        }
        JSONObject scores = summary.optJSONObject("scores");
        JSONObject features = summary.optJSONObject("features");
        if (scores != null && features != null && scores.length() > 0) {
            heading(out, R.string.performance);
            for (var ids = scores.keys(); ids.hasNext();) {
                String id = ids.next();
                JSONObject stats = features.optJSONObject(id);
                out.append(name(id)).append("    ").append(scores.optString(id)).append("/100");
                if (stats != null) out.append("    " + stats.optInt("word_count") + " words    "
                        + stats.optInt("sentence_count") + " sentences");
                if (ids.hasNext()) out.append("\n");
            }
        }
        JSONObject ranks = summary.optJSONObject("speaker_rankings");
        if (ranks != null) {
            heading(out, R.string.standouts);
            out.append("Most constructive    ").append(name(ranks.optString("most_constructive_speaker")))
                    .append("\nMost aggressive    ").append(name(ranks.optString("most_aggressive_speaker")))
                    .append("\nMost emotional    ").append(name(ranks.optString("most_emotional_speaker")));
        }
        JSONObject tone = summary.optJSONObject("debate_sentiment_distribution");
        if (tone != null) {
            heading(out, R.string.tone);
            out.append("Positive    " + tone.optDouble("positive_percent", 0) + "%")
                    .append("\nNeutral    " + tone.optDouble("neutral_percent", 0) + "%")
                    .append("\nNegative    " + tone.optDouble("negative_percent", 0) + "%");
        }
        return out.length() > 0 ? out : context.getString(R.string.summary_missing);
    }

    CharSequence transcript() {
        SpannableStringBuilder out = new SpannableStringBuilder();
        JSONArray lines = summary.optJSONArray("conversation_with_sentiment");
        if (lines == null || lines.length() == 0) return out;
        heading(out, R.string.transcript);
        for (int i = 0; i < lines.length(); i++) {
            JSONObject line = lines.optJSONObject(i);
            if (line == null) continue;
            out.append(name(line.optString("speaker"))).append("    ").append(line.optString("sentiment"))
                    .append("\n").append(line.optString("text")).append("\n\n");
        }
        return out;
    }
}
