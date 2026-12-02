package com.example.truparkingapp;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.PickVisualMediaRequest;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.lifecycle.ViewModel;
import androidx.lifecycle.ViewModelProvider;

import com.google.android.gms.tasks.Task;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.textfield.TextInputEditText;
import com.google.firebase.auth.FirebaseUser;

public class EditAccountActivity extends BaseActivity {

    static final String EXTRA_AFTER_SIGN_UP = "com.example.truparkingapp.AFTER_SIGN_UP";
    private static final String STATE_FORM_READY = "form_ready";

    private UserRepository users;
    private String uid;
    private boolean afterSignUp;
    private boolean formReady;
    private SaveState saveState;
    private ImageView photoPreview;
    private MaterialButton photoButton;
    private MaterialButton removePhotoButton;
    private final ActivityResultLauncher<PickVisualMediaRequest> photoPicker = registerForActivityResult(
            new ActivityResultContracts.PickVisualMedia(), this::onPhotoSelected);

    private TextView status;
    private MaterialButton saveButton;
    private MaterialButton dismissButton;
    private TextInputEditText fullName;
    private TextInputEditText truId;
    private TextInputEditText licensePlate;
    private TextInputEditText vehicleMake;
    private TextInputEditText vehicleModel;

    public static class SaveState extends ViewModel {
        private Task<Void> pendingSave;
        private Task<byte[]> pendingPhoto;
        private boolean photoChanged;
        private byte[] photo;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        users = new UserRepository();
        FirebaseUser account = users.getCurrentUser();
        if (account == null || account.isAnonymous() || session.isGuest()) {
            finish();
            return;
        }

        uid = account.getUid();
        afterSignUp = getIntent().getBooleanExtra(EXTRA_AFTER_SIGN_UP, false);
        saveState = new ViewModelProvider(this).get(SaveState.class);

        if (savedInstanceState != null && saveState.photo == null && !saveState.photoChanged) {
            saveState.photo = savedInstanceState.getByteArray("profile_photo");
            saveState.photoChanged = savedInstanceState.getBoolean("profile_photo_changed");
        }

        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_edit_account);
        WindowInsetsHelper.padForSystemBarsAndKeyboard(findViewById(R.id.edit_account_root));

        TextView heading = findViewById(R.id.edit_account_heading);
        heading.setText(afterSignUp ? R.string.profile_setup_title : R.string.profile_edit_account);
        status = findViewById(R.id.edit_account_status);
        saveButton = findViewById(R.id.edit_account_save);
        dismissButton = findViewById(R.id.edit_account_dismiss);
        photoPreview = findViewById(R.id.edit_account_photo);
        photoButton = findViewById(R.id.edit_account_choose_photo);
        removePhotoButton = findViewById(R.id.edit_account_remove_photo);
        photoButton.setOnClickListener(view -> photoPicker.launch(new PickVisualMediaRequest.Builder()
                .setMediaType(ActivityResultContracts.PickVisualMedia.ImageOnly.INSTANCE).build()));
        removePhotoButton.setOnClickListener(view -> {
            saveState.photo = null;
            saveState.photoChanged = true;
            updatePhotoPreview();
        });
        updatePhotoPreview();
        fullName = findViewById(R.id.profile_input_full_name);
        truId = findViewById(R.id.profile_input_tru_id);
        licensePlate = findViewById(R.id.profile_input_plate);
        vehicleMake = findViewById(R.id.profile_input_make);
        vehicleModel = findViewById(R.id.profile_input_model);

        dismissButton.setText(afterSignUp ? R.string.profile_skip : R.string.action_cancel);
        dismissButton.setOnClickListener(view -> leaveForm());
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (saveState.pendingSave == null) {
                    leaveForm();
                }
            }
        });

        if (saveState.pendingSave != null) {
            formReady = true;
            observeSave(saveState.pendingSave);
        } else if (afterSignUp || (savedInstanceState != null
                && savedInstanceState.getBoolean(STATE_FORM_READY))) {
            enableEditing();
            if (saveState.pendingPhoto != null) {
                observePhoto(saveState.pendingPhoto);
            }
        } else {
            loadDetails();
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putBoolean(STATE_FORM_READY, formReady);
        if (saveState != null) {
            outState.putByteArray("profile_photo", saveState.photo);
            outState.putBoolean("profile_photo_changed", saveState.photoChanged);
        }
    }

    private void loadDetails() {
        setInputsEnabled(false);
        saveButton.setEnabled(false);
        showStatus(R.string.details_loading);
        users.loadProfile(uid).addOnCompleteListener(task -> {
            if (!canUpdateScreen()) {
                return;
            }
            User profile = task.isSuccessful() ? task.getResult() : null;
            if (profile == null) {
                showStatus(R.string.details_unavailable);
                saveButton.setText(R.string.profile_retry);
                saveButton.setEnabled(true);
                saveButton.setOnClickListener(view -> loadDetails());
                return;
            }

            saveState.photo = profile.getProfilePhoto() == null
                    ? null : profile.getProfilePhoto().toBytes();
            updatePhotoPreview();
            fullName.setText(profile.getFullName());
            truId.setText(profile.getTruId());
            licensePlate.setText(profile.getLicensePlate());
            vehicleMake.setText(profile.getVehicleMake());
            vehicleModel.setText(profile.getVehicleModel());
            enableEditing();
        });
    }


    private void enableEditing() {

        formReady = true;

        status.setVisibility(View.GONE);

        setInputsEnabled(true);

        dismissButton.setEnabled(true);

        saveButton.setText(R.string.profile_save);

        saveButton.setEnabled(true);

        saveButton.setOnClickListener(view -> {

            String plate = LicensePlateValidator.normalize(
                    text(licensePlate)
            );

            // Vehicle registration is optional during
            // account creation, but mandatory for parking.
            if (!plate.isEmpty()
                    && !LicensePlateValidator.isValid(plate)) {

                licensePlate.setError(
                        "Enter a valid license plate (2–8 letters or numbers)"
                );

                licensePlate.requestFocus();

                return;
            }

            licensePlate.setError(null);

            licensePlate.setText(plate);

            observeSave(
                    users.updatePersonalDetails(
                            uid,
                            text(fullName),
                            text(truId),
                            plate,
                            text(vehicleMake),
                            text(vehicleModel),
                            saveState.photoChanged,
                            saveState.photo
                    )
            );
        });
    }


    private void onPhotoSelected(Uri uri) {
        if (uri != null && canUpdateScreen()) {
            observePhoto(ProfilePhoto.load(getContentResolver(), uri));
        }
    }

    private void observePhoto(Task<byte[]> pendingPhoto) {
        saveState.pendingPhoto = pendingPhoto;
        setInputsEnabled(false);
        saveButton.setEnabled(false);
        showStatus(R.string.profile_preparing_photo);

        pendingPhoto.addOnCompleteListener(task -> {
            if (!canUpdateScreen()) {
                return;
            }
            saveState.pendingPhoto = null;
            enableEditing();
            if (task.isSuccessful()) {
                saveState.photo = task.getResult();
                saveState.photoChanged = true;
                updatePhotoPreview();
            } else {
                showStatus(R.string.profile_photo_failed);
            }
        });
    }

    private void updatePhotoPreview() {
        ProfilePhoto.show(photoPreview, saveState.photo);
        photoButton.setText(saveState.photo == null
                ? R.string.profile_add_photo : R.string.profile_change_photo);
        removePhotoButton.setVisibility(saveState.photo == null ? View.GONE : View.VISIBLE);
    }

    private void observeSave(Task<Void> pendingSave) {
        saveState.pendingSave = pendingSave;
        setInputsEnabled(false);
        saveButton.setEnabled(false);
        dismissButton.setEnabled(false);
        showStatus(R.string.profile_saving);

        pendingSave.addOnCompleteListener(task -> {
            if (!canUpdateScreen()) {
                return;
            }
            saveState.pendingSave = null;
            if (task.isSuccessful()) {
                Toast.makeText(this, R.string.profile_saved, Toast.LENGTH_SHORT).show();
                leaveForm();
            } else {
                enableEditing();
                showStatus(R.string.profile_save_failed);
            }
        });
    }

    private void leaveForm() {
        if (afterSignUp) {
            Intent intent = new Intent(this, ParkingLotsActivity.class);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            startActivity(intent);
        }
        finish();
    }

    private boolean canUpdateScreen() {
        FirebaseUser account = users.getCurrentUser();
        return !isFinishing() && !isDestroyed() && account != null && uid.equals(account.getUid());
    }

    private void showStatus(int message) {
        status.setText(message);
        status.setVisibility(View.VISIBLE);
    }

    private void setInputsEnabled(boolean enabled) {
        photoButton.setEnabled(enabled);
        removePhotoButton.setEnabled(enabled);
        fullName.setEnabled(enabled);
        truId.setEnabled(enabled);
        licensePlate.setEnabled(enabled);
        vehicleMake.setEnabled(enabled);
        vehicleModel.setEnabled(enabled);
    }

    private static String text(TextInputEditText input) {
        return input.getText() == null ? "" : input.getText().toString().trim();
    }
}
