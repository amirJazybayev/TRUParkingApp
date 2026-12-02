package com.example.truparkingapp;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.activity.EdgeToEdge;

import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.Blob;
import android.text.InputType;
import android.widget.Toast;
import android.widget.LinearLayout;

import androidx.appcompat.app.AlertDialog;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException;
import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

public class MyDetailsActivity extends BaseActivity {

    private UserRepository users;

    private boolean deletionPending = false;

    private View deleteAccountButton;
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
        deleteAccountButton =
                findViewById(R.id.details_delete_account);

        deleteAccountButton.setOnClickListener(
                view -> confirmDeleteAccount()
        );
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
        boolean registeredAccount =
                account != null
                        && !account.isAnonymous()
                        && !session.isGuest();

        deleteAccountButton.setVisibility(
                registeredAccount
                        ? View.VISIBLE
                        : View.GONE
        );

        deleteAccountButton.setEnabled(!deletionPending);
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

    private void confirmDeleteAccount() {

        if (deletionPending) {
            return;
        }

        FirebaseUser user = users.getCurrentUser();

        if (user == null || user.isAnonymous()) {
            return;
        }

        new MaterialAlertDialogBuilder(this)

                .setTitle(R.string.delete_account_title)

                .setMessage(R.string.delete_account_message)

                .setNegativeButton("Cancel", null)

                .setPositiveButton(
                        R.string.action_delete_account,
                        (dialog, which) -> showDeletePasswordDialog()
                )

                .show();
    }


    private void showDeletePasswordDialog() {

        LinearLayout container = new LinearLayout(this);

        container.setOrientation(LinearLayout.VERTICAL);

        int padding = (int) (
                24 * getResources().getDisplayMetrics().density
        );

        container.setPadding(
                padding,
                padding,
                padding,
                0
        );

        TextInputLayout passwordLayout =
                new TextInputLayout(this);

        passwordLayout.setHint(
                getString(R.string.delete_account_password_hint)
        );

        passwordLayout.setEndIconMode(
                TextInputLayout.END_ICON_PASSWORD_TOGGLE
        );

        TextInputEditText passwordInput =
                new TextInputEditText(passwordLayout.getContext());

        passwordInput.setInputType(
                InputType.TYPE_CLASS_TEXT
                        | InputType.TYPE_TEXT_VARIATION_PASSWORD
        );

        passwordInput.setSingleLine(true);

        passwordLayout.addView(passwordInput);

        container.addView(passwordLayout);

        AlertDialog dialog = new MaterialAlertDialogBuilder(this)

                .setTitle(R.string.delete_account_password_title)

                .setView(container)

                .setNegativeButton("Cancel", null)

                .setPositiveButton(
                        R.string.action_delete_account,
                        null
                )

                .create();

        dialog.show();

        dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(view -> {

                    String password =
                            passwordInput.getText() == null
                                    ? ""
                                    : passwordInput.getText().toString();

                    if (password.isEmpty()) {

                        passwordLayout.setError(
                                getString(
                                        R.string.delete_account_password_required
                                )
                        );

                        return;
                    }

                    dialog.dismiss();

                    performAccountDeletion(password);
                });
    }


    private void performAccountDeletion(String password) {

        if (deletionPending) {
            return;
        }

        deletionPending = true;

        deleteAccountButton.setEnabled(false);

        AlertDialog loadingDialog =
                new MaterialAlertDialogBuilder(this)

                        .setTitle(R.string.delete_account_loading)

                        .setMessage("Please do not close the application.")

                        .setCancelable(false)

                        .create();

        loadingDialog.show();
        FirebaseUser deletingUser = users.getCurrentUser();

        String deletingUserId =
                deletingUser == null
                        ? null
                        : deletingUser.getUid();
        users.deleteAccount(password)
                .addOnSuccessListener(unused -> {

                    ParkingNotificationScheduler.cancelAllForUser(
                            getApplicationContext(),
                            deletingUserId
                    );

                    deletionPending = false;

                    if (isFinishing() || isDestroyed()) {
                        return;
                    }

                    loadingDialog.dismiss();

                    session.end();

                    users.signOut();

                    Toast.makeText(
                            this,
                            R.string.delete_account_success,
                            Toast.LENGTH_LONG
                    ).show();

                    Intent intent = new Intent(
                            MyDetailsActivity.this,
                            LoginActivity.class
                    );

                    intent.addFlags(
                            Intent.FLAG_ACTIVITY_NEW_TASK
                                    | Intent.FLAG_ACTIVITY_CLEAR_TASK
                    );

                    startActivity(intent);

                    finish();
                })

                .addOnFailureListener(error -> {

                    deletionPending = false;

                    if (isFinishing() || isDestroyed()) {
                        return;
                    }

                    loadingDialog.dismiss();

                    deleteAccountButton.setEnabled(true);

                    String message;

                    if (error instanceof FirebaseAuthInvalidCredentialsException) {

                        message = getString(
                                R.string.delete_account_password_error
                        );

                    } else if (error instanceof
                            UserRepository.ActiveParkingException
                            || error.getCause() instanceof
                            UserRepository.ActiveParkingException) {

                        message = getString(
                                R.string.delete_account_active_parking
                        );

                    } else {

                        message = getString(
                                R.string.delete_account_failed
                        );
                    }

                    new MaterialAlertDialogBuilder(this)

                            .setTitle("Account deletion failed")

                            .setMessage(message)

                            .setPositiveButton("OK", null)

                            .show();
                });
    }

}
