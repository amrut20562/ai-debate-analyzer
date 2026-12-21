package com.example.debate_v2;

import android.content.Context;
import android.util.Log;

import com.android.volley.Request;
import com.android.volley.RequestQueue;
import com.android.volley.toolbox.JsonObjectRequest;
import com.android.volley.toolbox.Volley;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;

import org.json.JSONObject;


public class AgoraTokenManager {
    private static final String TAG = "AgoraTokenManager";

    private static final String TOKEN_SERVER_URL = BuildConfig.AGORA_TOKEN_URL;

    private RequestQueue requestQueue;
    private FirebaseAuth mAuth;

    // Singleton instance
    private static AgoraTokenManager instance;

    public static synchronized AgoraTokenManager getInstance(Context context) {
        if (instance == null) {
            instance = new AgoraTokenManager(context.getApplicationContext());
        }
        return instance;
    }

    private AgoraTokenManager(Context context) {
        this.requestQueue = Volley.newRequestQueue(context);
        this.mAuth = FirebaseAuth.getInstance();
    }

    /**
     * Get valid Agora token for a channel
     * ✅ FIXED: Always generates fresh token for each call
     */
    public void getValidToken(String channelName, int uid, TokenCallback callback) {
        FirebaseUser currentUser = mAuth.getCurrentUser();
        if (currentUser == null) {
            callback.onError("User not logged in");
            return;
        }

        // ✅ ALWAYS generate fresh token for each call
        Log.d(TAG, "🔄 Generating fresh token for each call (caching disabled)");
        generateNewToken(channelName, uid, callback);
    }

    /**
     * Generate new token from server
     */
    private void generateNewToken(String channelName, int uid, TokenCallback callback) {
        Log.d(TAG, "📡 Generating new Agora token...");
        Log.d(TAG, "   Server URL: " + TOKEN_SERVER_URL);
        Log.d(TAG, "   Channel: " + channelName);
        Log.d(TAG, "   UID: " + uid);

        JSONObject jsonBody = new JSONObject();
        try {
            jsonBody.put("channelName", channelName);
            jsonBody.put("uid", uid);
        } catch (Exception e) {
            callback.onError("JSON error: " + e.getMessage());
            return;
        }

        JsonObjectRequest request = new JsonObjectRequest(
                Request.Method.POST,
                TOKEN_SERVER_URL + "/generate-token",
                jsonBody,
                response -> {
                    try {
                        String token = response.getString("token");
                        long expiresAt = response.getLong("expiresAt");

                        Log.d(TAG, "✅ Token generated successfully");
                        Log.d(TAG, "   Expires at: " + new java.util.Date(expiresAt * 1000));

                        // Optional: Save to Firestore for reference

                        callback.onSuccess(token);
                    } catch (Exception e) {
                        Log.e(TAG, "❌ Error parsing token response: " + e.getMessage());
                        callback.onError("Failed to parse token");
                    }
                },
                error -> {
                    String errorMsg = error.getMessage();
                    if (errorMsg == null) errorMsg = "Network error";
                    Log.e(TAG, "❌ Token generation failed: " + errorMsg);

                    // ✅ Better error logging
                    if (error.networkResponse != null) {
                        Log.e(TAG, "   Status code: " + error.networkResponse.statusCode);
                    } else {
                        Log.e(TAG, "   No network response - check server connectivity");
                    }

                    callback.onError("Failed to connect to token server: " + errorMsg);
                }
        );

        requestQueue.add(request);
    }

    public interface TokenCallback {
        void onSuccess(String token);
        void onError(String error);
    }
}
