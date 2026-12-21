package com.example.debate_v2;

import android.Manifest;
import android.widget.Button;
import androidx.recyclerview.widget.RecyclerView;
import androidx.recyclerview.widget.LinearLayoutManager;
import java.util.ArrayList;
import java.util.List;
import java.util.Comparator;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.Build;
import android.util.Log;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.core.view.GravityCompat;
import androidx.drawerlayout.widget.DrawerLayout;

import com.bumptech.glide.Glide;
import com.google.android.gms.location.LocationServices;
import com.google.android.gms.maps.CameraUpdateFactory;
import com.google.android.gms.maps.GoogleMap;
import com.google.android.gms.maps.OnMapReadyCallback;
import com.google.android.gms.maps.SupportMapFragment;
import com.google.android.gms.maps.model.BitmapDescriptor;
import com.google.android.gms.maps.model.BitmapDescriptorFactory;
import com.google.android.gms.maps.model.LatLng;
import com.google.android.gms.maps.model.Marker;
import com.google.android.gms.maps.model.MarkerOptions;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.navigation.NavigationView;
import com.google.firebase.appcheck.FirebaseAppCheck;
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.SetOptions;
import com.google.firebase.firestore.Transaction;
import com.google.firebase.messaging.FirebaseMessaging;

import java.util.HashMap;
import java.util.Map;

public class MainActivity extends AppCompatActivity implements OnMapReadyCallback {

    private static final String TAG = "MainActivity";
    private final FirebaseFirestore db = FirebaseFirestore.getInstance();
    private final FirebaseAuth mAuth = FirebaseAuth.getInstance();
    private DrawerLayout drawerLayout;
    private NavigationView navigationView;
    private ListenerRegistration callListener;
    private boolean isListeningForCalls;
    private GoogleMap mMap;
    private TextView status;
    private Button toggle;
    private DebateAdapter adapter;
    private boolean showingMap;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (mAuth.getCurrentUser() == null) {
            startActivity(new Intent(this, SignupActivity.class));
            finish();
            return;
        }
        setContentView(R.layout.activity_main);
        if (BuildConfig.DEBUG) {
            FirebaseAppCheck.getInstance().installAppCheckProviderFactory(DebugAppCheckProviderFactory.getInstance());
        }
        drawerLayout = findViewById(R.id.drawerLayout);
        navigationView = findViewById(R.id.navigationView);
        status = findViewById(R.id.listStatus);
        toggle = findViewById(R.id.toggleMap);
        adapter = new DebateAdapter(this::showIdeaPopup);
        RecyclerView list = findViewById(R.id.debateList);
        list.setLayoutManager(new LinearLayoutManager(this));
        list.setAdapter(adapter);
        setupNavigationDrawer();
        findViewById(R.id.menuButton).setOnClickListener(v -> drawerLayout.openDrawer(GravityCompat.START));
        findViewById(R.id.postIdea).setOnClickListener(v -> startActivity(new Intent(this, PostIdeaActivity.class)));
        toggle.setVisibility(BuildConfig.MAPS_CONFIGURED ? View.VISIBLE : View.GONE);
        toggle.setOnClickListener(v -> setMapVisible(!showingMap));
        if (BuildConfig.MAPS_CONFIGURED && state != null && state.getBoolean("map")) setMapVisible(true);
        loadUserData();
        requestNotificationPermission();
        generateFCMToken();
        startCallListener();
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle out) {
        out.putBoolean("map", showingMap);
        super.onSaveInstanceState(out);
    }

    private void setMapVisible(boolean visible) {
        showingMap = visible;
        findViewById(R.id.mapFragment).setVisibility(visible ? View.VISIBLE : View.GONE);
        toggle.setText(visible ? R.string.list_view : R.string.map);
        if (!visible) return;
        if (mMap != null) {
            renderMarkers();
            return;
        }
        SupportMapFragment fragment = (SupportMapFragment) getSupportFragmentManager().findFragmentById(R.id.mapFragment);
        if (fragment == null) {
            fragment = SupportMapFragment.newInstance();
            getSupportFragmentManager().beginTransaction().replace(R.id.mapFragment, fragment).commitNow();
        }
        fragment.getMapAsync(this);
    }

    private void setupNavigationDrawer() {
        navigationView.setNavigationItemSelectedListener(item -> {
            int id = item.getItemId();
            if (id == R.id.nav_profile) {
                startActivity(new Intent(MainActivity.this, ProfileActivity.class));
            }
            else if (id == R.id.nav_chats) {
                startActivity(new Intent(MainActivity.this, ChatListActivity.class));
            } else if (id == R.id.nav_settings) {
                startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        android.net.Uri.parse("package:" + getPackageName())));
            } else if (id == R.id.nav_postidea) {  // CORRECTED - was nav_post_idea
                startActivity(new Intent(MainActivity.this, PostIdeaActivity.class));
            } else if (id == R.id.nav_joined_ideas) {
                startActivity(new Intent(MainActivity.this, JoinedIdeasActivity.class));
            } else if (id == R.id.nav_logout) {
                mAuth.signOut();
                startActivity(new Intent(MainActivity.this, SignupActivity.class));
                finish();
            }

            drawerLayout.closeDrawer(GravityCompat.START);
            return true;
        });
    }

    /**
     * Request notification permission for Android 13+
     */
    private void requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this,
                    Manifest.permission.POST_NOTIFICATIONS)
                    != PackageManager.PERMISSION_GRANTED) {
                ActivityCompat.requestPermissions(this,
                        new String[]{Manifest.permission.POST_NOTIFICATIONS}, 101);
            }
        }
    }

    /**
     * Generate and save FCM token
     */
    private void generateFCMToken() {
        FirebaseMessaging.getInstance().getToken()
                .addOnCompleteListener(task -> {
                    if (!task.isSuccessful()) {
                        Log.e(TAG, "Failed to get FCM token", task.getException());
                        return;
                    }

                    String token = task.getResult();

                    FirebaseUser currentUser = FirebaseAuth.getInstance().getCurrentUser();
                    if (currentUser != null) {
                        Map<String, Object> tokenData = new HashMap<>();
                        tokenData.put("fcmToken", token);
                        tokenData.put("updatedAt", System.currentTimeMillis());

                        FirebaseFirestore.getInstance()
                                .collection("users")
                                .document(currentUser.getUid())
                                .set(tokenData, SetOptions.merge())
                                .addOnSuccessListener(aVoid ->
                                        Log.d(TAG, "Token saved"));
                    }
                });
    }

    /**
     * Load user data in navigation header
     */
    private void loadUserData() {
        FirebaseUser currentUser = mAuth.getCurrentUser();
        if (currentUser != null) {
            View headerView = navigationView.getHeaderView(0);
            TextView navHeaderName = headerView.findViewById(R.id.navHeaderName);
            TextView navHeaderEmail = headerView.findViewById(R.id.navHeaderEmail);
            ImageView navHeaderAvatar = headerView.findViewById(R.id.navHeaderAvatar);
            navHeaderEmail.setText(currentUser.getEmail());
            db.collection("users").document(currentUser.getUid()).get()
                    .addOnSuccessListener(this, doc -> {
                        String name = doc.getString("name");
                        if (name != null && !name.isEmpty()) navHeaderName.setText(name);
                        Glide.with(this).load(doc.getString("profileImageUrl"))
                                .placeholder(R.drawable.ic_person_outline).into(navHeaderAvatar);
                    });
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (adapter != null) listenForIdeas();
    }

    private void listenForIdeas() {
        status.setOnClickListener(null);
        status.setText(R.string.debates_loading);
        // The activity-scoped listener detaches automatically at onStop.
        db.collection("ideas").whereEqualTo("status", "active")
                .addSnapshotListener(this, (snapshot, error) -> {
                    if (error != null || snapshot == null) {
                        status.setVisibility(View.VISIBLE);
                        status.setText(R.string.debates_failed);
                        status.setOnClickListener(v -> listenForIdeas());
                        adapter.submitList(java.util.Collections.emptyList());
                    } else {
                        List<DocumentSnapshot> ideas = new ArrayList<>(snapshot.getDocuments());
                        ideas.sort(Comparator.comparingLong(DebateAdapter::createdAt).reversed());
                        adapter.submitList(ideas, this::renderMarkers);
                        status.setText(R.string.empty_debates);
                        status.setVisibility(ideas.isEmpty() ? View.VISIBLE : View.GONE);
                    }
                });
    }

    @Override
    public void onMapReady(@NonNull GoogleMap map) {
        mMap = map;
        map.moveCamera(CameraUpdateFactory.newLatLngZoom(new LatLng(20.5937, 78.9629), 4));
        map.setOnMarkerClickListener(marker -> {
            if (marker.getTag() instanceof DocumentSnapshot) showIdeaPopup((DocumentSnapshot) marker.getTag());
            return true;
        });
        renderMarkers();
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED || ActivityCompat.checkSelfPermission(this,
                Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            enableMyLocation();
        } else {
            locationRequest.launch(new String[]{Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION});
        }
    }

    private final androidx.activity.result.ActivityResultLauncher<String[]> locationRequest =
            registerForActivityResult(new androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions(),
                    result -> enableMyLocation());

    private void enableMyLocation() {
        if (mMap == null || (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
                != PackageManager.PERMISSION_GRANTED && ActivityCompat.checkSelfPermission(this,
                Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED)) return;
        mMap.setMyLocationEnabled(true);
        LocationServices.getFusedLocationProviderClient(this).getLastLocation().addOnSuccessListener(this, location -> {
            if (location != null) {
                LatLng here = new LatLng(location.getLatitude(), location.getLongitude());
                mMap.moveCamera(CameraUpdateFactory.newLatLngZoom(here, 13));
            }
        });
    }

    private void renderMarkers() {
        if (mMap == null || !showingMap) return;
        mMap.clear();
        BitmapDescriptor pin = BitmapDescriptorFactory.defaultMarker(250f);
        for (DocumentSnapshot idea : adapter.getCurrentList()) {
            Double lat = idea.getDouble("latitude");
            Double lng = idea.getDouble("longitude");
            if (lat == null || lng == null) continue;
            Marker marker = mMap.addMarker(new MarkerOptions().icon(pin)
                    .position(new LatLng(lat, lng)).title(idea.getString("title")));
            if (marker != null) marker.setTag(idea);
        }
    }

    private void startCallListener() {
        if (isListeningForCalls) {
            Log.d(TAG, "Call listener already active");
            return;
        }

        FirebaseUser currentUser = mAuth.getCurrentUser();
        if (currentUser == null) {
            Log.d(TAG, "No user logged in, skipping call listener");
            return;
        }

        Log.d(TAG, "STARTING CALL LISTENER for " + currentUser.getUid());

        callListener = db.collection("calls")
                .whereEqualTo("receiverId", currentUser.getUid())
                .whereEqualTo("status", "ringing")
                .addSnapshotListener((snapshots, error) -> {
                    if (error != null) {
                        Log.e(TAG, "Error listening for calls", error);
                        return;
                    }

                    if (snapshots != null && !snapshots.isEmpty()) {
                        for (DocumentSnapshot doc : snapshots.getDocuments()) {
                            String channelName = doc.getString("channelName");
                            String callerName = doc.getString("callerName");
                            String callerId = doc.getString("callerId");

                            // Show incoming call activity
                            Intent intent = new Intent(MainActivity.this, IncomingCallActivity.class);
                            intent.putExtra("CHANNEL_NAME", channelName);
                            intent.putExtra("CALLER_NAME", callerName);
                            intent.putExtra("CALLER_ID", callerId);
                            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
                            startActivity(intent);

                            // Only handle first call
                            break;
                        }
                    }
                });
        isListeningForCalls = true;
    }

    /**
     * Stop call listener
     */
    private void stopCallListener() {
        if (callListener != null) {
            callListener.remove();
            callListener = null;
            isListeningForCalls = false;
            Log.d(TAG, "Call listener stopped");
        }
    }

    /**
     * Show idea popup
     */
    private void showIdeaPopup(DocumentSnapshot idea) {
        FirebaseUser currentUser = mAuth.getCurrentUser();
        if (currentUser == null) return;
        BottomSheetDialog dialog = new BottomSheetDialog(this);
        dialog.setContentView(R.layout.idea_popup_bottom_sheet);
        TextView title = dialog.findViewById(R.id.popupIdeaTitle);
        TextView host = dialog.findViewById(R.id.popupClientName);
        TextView description = dialog.findViewById(R.id.popupDescription);
        TextView joined = dialog.findViewById(R.id.popupJoinedCount);
        Button join = dialog.findViewById(R.id.popupJoinButton);
        title.setText(idea.getString("title"));
        host.setText(getString(R.string.host, DebateAdapter.host(idea)));
        description.setText(idea.getString("description"));
        joined.setText(getString(R.string.join_count, DebateAdapter.count(idea)));
        DocumentReference ideaRef = idea.getReference();
        DocumentReference memberRef = ideaRef.collection("members").document(currentUser.getUid());
        memberRef.get().addOnSuccessListener(this, member -> {
            join.setText(member.exists() ? R.string.leave : R.string.join);
            join.setEnabled(true);
        }).addOnFailureListener(this, error -> join.setText(R.string.network_failed));
        join.setOnClickListener(v -> {
            join.setEnabled(false);
            toggleJoinIdea(ideaRef, memberRef, currentUser, dialog, join);
        });
        dialog.findViewById(R.id.popupOpenButton).setOnClickListener(v -> {
            startActivity(new Intent(this, IdeaActivity.class).putExtra("IDEA_ID", idea.getId()));
            dialog.dismiss();
        });
        dialog.show();
    }

    private void toggleJoinIdea(DocumentReference ideaRef, DocumentReference memberRef,
                                FirebaseUser currentUser, BottomSheetDialog dialog, Button join) {
        db.runTransaction((Transaction.Function<Boolean>) transaction -> {
            DocumentSnapshot ideaSnapshot = transaction.get(ideaRef);
            DocumentSnapshot memberSnapshot = transaction.get(memberRef);

            long currentJoinedCount = 0;
            if (ideaSnapshot.contains("joinedCount")) {
                Long count = ideaSnapshot.getLong("joinedCount");
                if (count != null) {
                    currentJoinedCount = count;
                }
            }

            if (memberSnapshot.exists()) {
                // User is a member, so leave
                transaction.update(ideaRef, "joinedCount", Math.max(0, currentJoinedCount - 1));
                transaction.delete(memberRef);
                return false; // User has left
            } else {
                // User is not a member, so join
                transaction.update(ideaRef, "joinedCount", currentJoinedCount + 1);
                Map<String, Object> memberData = new HashMap<>();
                memberData.put("userId", currentUser.getUid());
                memberData.put("joinedAt", System.currentTimeMillis());
                memberData.put("isOnline", true);
                transaction.set(memberRef, memberData);
                return true; // User has joined
            }
        }).addOnSuccessListener(this, isJoined -> {
            Toast.makeText(this, isJoined ? R.string.joined : R.string.left, Toast.LENGTH_SHORT).show();
            dialog.dismiss();
        }).addOnFailureListener(this, e -> {
            join.setEnabled(true);
            Toast.makeText(this, R.string.network_failed, Toast.LENGTH_LONG).show();
        });
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        stopCallListener();
    }

}
