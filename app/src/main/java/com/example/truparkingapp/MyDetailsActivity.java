package com.example.truparkingapp;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.activity.EdgeToEdge;

import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.Blob;

import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

public class MyDetailsActivity extends BaseActivity {

    private UserRepository users;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_my_details);
        WindowInsetsHelper.padForSystemBarsAndKeyboard(findViewById(R.id.details_root));
        setupBottomNavigation(R.id.nav_details);

        users = new UserRepository();
        findViewById(R.id.details_edit_account).setOnClickListener(view ->
                startActivity(new Intent(this, EditAccountActivity.class)));
        findViewById(R.id.details_log_out).setOnClickListener(view -> logOut());
    }

    @Override
    protected void onStart() {
        super.onStart();
        TextView status = findViewById(R.id.details_status);
        View editButton = findViewById(R.id.details_edit_account);
        View logOutButton = findViewById(R.id.details_log_out);
        View header = findViewById(R.id.details_header);
        View sections = findViewById(R.id.details_sections);

        status.setVisibility(View.VISIBLE);
        header.setVisibility(View.GONE);
        sections.setVisibility(View.GONE);

        FirebaseUser account = users.getCurrentUser();
        logOutButton.setVisibility(account == null ? View.GONE : View.VISIBLE);
        if (account == null || account.isAnonymous() || session.isGuest()) {
            editButton.setVisibility(View.GONE);
            status.setText(R.string.details_guest);
            return;
        }

        editButton.setVisibility(View.VISIBLE);
        status.setText(R.string.details_loading);

        users.loadProfile(account.getUid()).addOnCompleteListener(this, task -> {
            FirebaseUser current = users.getCurrentUser();
            if (isFinishing() || current == null || !account.getUid().equals(current.getUid())) {
                return;
            }

            User profile = task.isSuccessful() ? task.getResult() : null;
            if (profile == null) {
                status.setText(R.string.details_unavailable);
                return;
            }

            showProfile(account, profile);
            header.setVisibility(View.VISIBLE);
            sections.setVisibility(View.VISIBLE);
            status.setVisibility(View.GONE);
        });
    }

    private void showProfile(FirebaseUser account, User profile) {
        ImageView avatar = findViewById(R.id.details_photo);
        Blob photo = profile.getProfilePhoto();
        ProfilePhoto.show(avatar, photo == null ? null : photo.toBytes());

        TextView name = findViewById(R.id.details_display_name);
        String fullName = profile.getFullName();
        String username = profile.getUsername();
        name.setText(hasText(fullName) ? fullName : hasText(username) ? username : account.getEmail());

        TextView registered = findViewById(R.id.details_registered);
        Date createdAt = profile.getCreatedAt();
        if (createdAt == null && account.getMetadata() != null
                && account.getMetadata().getCreationTimestamp() > 0) {
            createdAt = new Date(account.getMetadata().getCreationTimestamp());
        }
        registered.setVisibility(createdAt == null ? View.GONE : View.VISIBLE);
        if (createdAt != null) {
            registered.setText(getString(R.string.account_registered,
                    DateFormat.getDateInstance(DateFormat.MEDIUM).format(createdAt)));
        }

        List<String> details = new ArrayList<>();
        addDetail(details, R.string.details_username, username);
        addDetail(details, R.string.details_account_type, profile.getUserType());
        addDetail(details, R.string.profile_tru_id, profile.getTruId());
        addDetail(details, R.string.details_email, account.getEmail());
        TextView profileInfo = findViewById(R.id.details_profile_info);
        profileInfo.setText(String.join("\n", details));

        List<String> vehicle = new ArrayList<>();
        addDetail(vehicle, R.string.profile_make, profile.getVehicleMake());
        addDetail(vehicle, R.string.profile_model, profile.getVehicleModel());
        addDetail(vehicle, R.string.profile_plate, profile.getLicensePlate());
        TextView vehicleInfo = findViewById(R.id.details_vehicle_info);
        vehicleInfo.setText(vehicle.isEmpty()
                ? getString(R.string.account_no_vehicle) : String.join("\n", vehicle));
    }

    private void addDetail(List<String> details, int label, String value) {
        if (hasText(value)) {
            details.add(getString(R.string.profile_summary_line, getString(label), value));
        }
    }

    private static boolean hasText(String value) {
        return value != null && !value.trim().isEmpty();
    }
}
