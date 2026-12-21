package com.example.debate_v2;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;

import com.google.firebase.Timestamp;
import com.google.firebase.firestore.DocumentSnapshot;

import java.util.function.Consumer;

final class DebateAdapter extends ListAdapter<DocumentSnapshot, DebateAdapter.Row> {
    private final Consumer<DocumentSnapshot> open;

    DebateAdapter(Consumer<DocumentSnapshot> open) {
        super(new DiffUtil.ItemCallback<DocumentSnapshot>() {
            @Override
            public boolean areItemsTheSame(@NonNull DocumentSnapshot a, @NonNull DocumentSnapshot b) {
                return a.getId().equals(b.getId());
            }

            @Override
            public boolean areContentsTheSame(@NonNull DocumentSnapshot a, @NonNull DocumentSnapshot b) {
                return a.equals(b);
            }
        });
        this.open = open;
    }

    static long createdAt(DocumentSnapshot item) {
        Object value = item.get("createdAt");
        if (value instanceof Timestamp) return ((Timestamp) value).toDate().getTime();
        return value instanceof Number ? ((Number) value).longValue() : 0;
    }

    static long count(DocumentSnapshot item) {
        Long n = item.getLong("joinedCount");
        return n == null ? 0 : n;
    }

    static String host(DocumentSnapshot item) {
        String name = item.getString("clientName");
        if (name == null) name = item.getString("ownerName");
        return name == null ? "Member" : name;
    }

    @NonNull
    @Override
    public Row onCreateViewHolder(@NonNull ViewGroup parent, int type) {
        return new Row(LayoutInflater.from(parent.getContext()).inflate(R.layout.item_debate, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull Row row, int position) {
        DocumentSnapshot item = getItem(position);
        String category = item.getString("category");
        row.category.setText(category == null ? row.itemView.getContext().getString(R.string.active_topic) : category);
        row.title.setText(item.getString("title"));
        row.description.setText(item.getString("description"));
        row.count.setText(row.itemView.getContext().getString(R.string.join_count, count(item)));
        row.host.setText(row.itemView.getContext().getString(R.string.host, host(item)));
        row.itemView.setOnClickListener(v -> open.accept(item));
    }

    static class Row extends RecyclerView.ViewHolder {
        final TextView title, description, host, category, count;

        Row(View view) {
            super(view);
            title = view.findViewById(R.id.topic);
            description = view.findViewById(R.id.description);
            host = view.findViewById(R.id.host);
            category = view.findViewById(R.id.category);
            count = view.findViewById(R.id.count);
        }
    }
}
