package com.example.debate_v2;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class GroupChatAdapter extends RecyclerView.Adapter<GroupChatAdapter.ChatViewHolder> {

    private final List<MessageModel> messages = new ArrayList<>();
    private final Context context;
    private final String currentUid;

    public GroupChatAdapter(Context context, String currentUid) {
        this.context = context;
        this.currentUid = currentUid;
    }

    private final SimpleDateFormat timeFormat = new SimpleDateFormat("h:mm a", Locale.getDefault());

    void reset() {
        int previous = messages.size();
        messages.clear();
        if (previous > 0) notifyItemRangeRemoved(0, previous);
    }

    void apply(com.google.firebase.firestore.DocumentChange change) {
        int oldIndex = change.getOldIndex();
        int newIndex = change.getNewIndex();
        if (oldIndex >= 0 && oldIndex != newIndex) {
            messages.remove(oldIndex);
            notifyItemRemoved(oldIndex);
        }
        if (newIndex < 0) return;
        com.google.firebase.firestore.DocumentSnapshot doc = change.getDocument();
        Long time = doc.getLong("timestamp");
        MessageModel model = new MessageModel(doc.getString("message"), doc.getString("username"),
                doc.getString("firebaseUid"), time == null ? 0 : time);
        if (oldIndex == newIndex) {
            messages.set(newIndex, model);
            notifyItemChanged(newIndex);
        } else {
            messages.add(newIndex, model);
            notifyItemInserted(newIndex);
        }
    }

    @NonNull
    @Override
    public ChatViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(context)
                .inflate(R.layout.item_group_chat, parent, false);
        return new ChatViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ChatViewHolder holder, int position) {
        MessageModel model = messages.get(position);

        holder.message.setText(model.message);
        holder.username.setText(model.username);
        holder.time.setText(timeFormat.format(new Date(model.timestamp)));

        if (currentUid.equals(model.uid)) {
            holder.container.setBackgroundResource(R.drawable.bg_chat_me);
            holder.parent.setGravity(android.view.Gravity.END);
        } else {
            holder.container.setBackgroundResource(R.drawable.bg_chat_other);
            holder.parent.setGravity(android.view.Gravity.START);
        }
    }

    @Override
    public int getItemCount() {
        return messages.size();
    }

    static class ChatViewHolder extends RecyclerView.ViewHolder {
        TextView message, username, time;
        LinearLayout container, parent;

        public ChatViewHolder(@NonNull View itemView) {
            super(itemView);
            message = itemView.findViewById(R.id.messageText);
            username = itemView.findViewById(R.id.usernameText);
            time = itemView.findViewById(R.id.timeText);
            container = itemView.findViewById(R.id.bubbleContainer);
            parent = itemView.findViewById(R.id.parentLayout);
        }
    }

    static class MessageModel {
        String message, username, uid;
        long timestamp;

        MessageModel(String message, String username, String uid, long timestamp) {
            this.message = message;
            this.username = username;
            this.uid = uid;
            this.timestamp = timestamp;
        }
    }
}
