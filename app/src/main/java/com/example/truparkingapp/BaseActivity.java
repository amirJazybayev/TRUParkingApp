package com.example.truparkingapp;

import android.content.Intent;
import android.os.Bundle;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.ViewCompat;

import com.google.android.material.bottomnavigation.BottomNavigationView;

/**
 * Parent of every screen used after logging in (or continuing as a guest).
 * Checks the timed session whenever the screen comes back and records activity
 * on every touch, so the 30-minute idle limit counts from the last use.
 */
public abstract class BaseActivity extends AppCompatActivity {

    protected SessionManager session;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        session = new SessionManager(this);
    }

    protected void setupBottomNavigation(int currentTab) {
        BottomNavigationView navigation = findViewById(R.id.bottom_navigation);
        // The activity root already applies the system bar insets.
        ViewCompat.setOnApplyWindowInsetsListener(navigation, (view, insets) -> insets);
        navigation.setSelectedItemId(currentTab);
        navigation.setOnItemSelectedListener(item -> {
            int selectedTab = item.getItemId();
            if (selectedTab == currentTab) {
                return true;
            }
            if (selectedTab == R.id.nav_activity && session.isGuest()) {
                Toast.makeText(this, R.string.nav_bookings_sign_in, Toast.LENGTH_SHORT).show();
                return false;
            }

            Intent intent;
            if (selectedTab == R.id.nav_home) {
                intent = new Intent(this, ParkingLotsActivity.class);
                intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            } else {
                Class<?> destination = selectedTab == R.id.nav_activity
                        ? ActiveBookingsActivity.class : MyDetailsActivity.class;
                intent = new Intent(this, destination);
            }
            startActivity(intent);
            if (currentTab != R.id.nav_home) {
                finish();
            }
            return false;
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        long now = System.currentTimeMillis();
        if (session.isExpired(now)) {
            boolean wasActive = session.isActive();
            new UserRepository().signOut();
            session.end();
            Intent intent = new Intent(this, LoginActivity.class);
            intent.putExtra(LoginActivity.EXTRA_SESSION_EXPIRED, wasActive);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            startActivity(intent);
            finish();
        } else {
            session.touch(now);
        }
    }

    /**
     * Signs out of Firebase, clears the app's own timed session and returns to
     * the login screen with the back stack cleared, so Back cannot reopen a
     * signed-in screen.
     */
    protected void logOut() {
        UserRepository users = new UserRepository();
        com.google.firebase.auth.FirebaseUser user = users.getCurrentUser();

        if (user != null) {
            ParkingNotificationScheduler.cancelAllForUser(
                    getApplicationContext(),
                    user.getUid()
            );
        }

        users.signOut();
        session.end();

        Intent intent = new Intent(this, LoginActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }
    @Override
    public void onUserInteraction() {
        super.onUserInteraction();
        session.touch(System.currentTimeMillis());
    }

}
