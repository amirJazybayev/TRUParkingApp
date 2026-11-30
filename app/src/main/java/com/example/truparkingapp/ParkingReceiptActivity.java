package com.example.truparkingapp;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.google.firebase.Timestamp;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.ListenerRegistration;

import java.text.DateFormat;
import java.text.NumberFormat;
import java.util.Currency;
import java.util.Date;

public class ParkingReceiptActivity extends BaseActivity {

    private final LotRepository lots = new LotRepository();
    private ListenerRegistration registration;
    private String bookingId;
    private LinearLayout summary;
    private TextView status;

    static Intent intent(Context context, String bookingId) {
        return new Intent(context, ParkingReceiptActivity.class).putExtra("bookingId", bookingId);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        bookingId = getIntent().getStringExtra("bookingId");
        if (bookingId == null || bookingId.isEmpty()) {
            finish();
            return;
        }

        setContentView(R.layout.activity_parking_receipt);
        WindowInsetsHelper.padForSystemBarsAndKeyboard(findViewById(R.id.receipt_root));
        setupBottomNavigation(R.id.nav_activity);
        BottomNavigationView navigation = findViewById(R.id.bottom_navigation);
        navigation.setOnItemReselectedListener(item -> {
            Intent history = new Intent(this, ActiveBookingsActivity.class);
            history.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            startActivity(history);
            finish();
        });
        MaterialToolbar toolbar = findViewById(R.id.receipt_toolbar);
        toolbar.setNavigationOnClickListener(view -> finish());
        summary = findViewById(R.id.receipt_summary);
        status = findViewById(R.id.receipt_status);
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (isFinishing()) {
            return;
        }
        UserRepository users = new UserRepository();
        FirebaseUser user = users.getCurrentUser();
        if (user == null || user.isAnonymous()) {
            finish();
            return;
        }

        showStatus(R.string.receipt_loading);
        registration = lots.listenToBooking(bookingId, (snapshot, error) -> {
            FirebaseUser current = users.getCurrentUser();
            if (isFinishing() || current == null || !user.getUid().equals(current.getUid())) {
                return;
            }
            if (error != null || snapshot == null || !snapshot.exists()
                    || !user.getUid().equals(snapshot.getString("userId"))) {
                showStatus(R.string.receipt_unavailable);
                return;
            }

            Booking booking = snapshot.toObject(Booking.class);
            if (booking == null || !booking.hasReceiptAt(System.currentTimeMillis())) {
                showStatus(R.string.receipt_unavailable);
                return;
            }
            showReceipt(booking);
        });
    }

    private void showReceipt(Booking booking) {
        status.setVisibility(View.GONE);
        summary.setVisibility(View.VISIBLE);
        summary.removeAllViews();

        DateFormat dateTime = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT);
        Timestamp startedAt = booking.getStartedAt();
        Date endedAt = booking.getReceiptEnd().toDate();
        addRow(R.string.receipt_number, booking.getId());
        addRow(R.string.receipt_date, DateFormat.getDateInstance(DateFormat.MEDIUM)
                .format(startedAt == null ? endedAt : startedAt.toDate()));
        addRow(R.string.receipt_location, getString(R.string.receipt_campus));
        addRow(R.string.profile_plate, booking.getLicensePlate());
        addRow(R.string.receipt_lot, booking.getLotName() == null
                ? getString(R.string.receipt_lot_name, booking.getLotId()) : booking.getLotName());
        addRow(R.string.receipt_spot, booking.getSpotNumber() > 0
                ? String.valueOf(booking.getSpotNumber()) : null);
        addRow(R.string.receipt_started, startedAt == null ? null : dateTime.format(startedAt.toDate()));
        addRow(R.string.receipt_ended, dateTime.format(endedAt));
        addRow(R.string.receipt_payment, paymentLabel(booking.getPaymentMethod()));

        // Checkout stores amounts in CAD, including older bookings without a currency field.
        NumberFormat amount = NumberFormat.getCurrencyInstance();
        amount.setCurrency(Currency.getInstance("CAD"));
        addRow(R.string.receipt_total, amount.format(booking.getAmountCents() / 100.0));
    }

    private String paymentLabel(String method) {
        if ("DEMO_CARD".equals(method)) {
            return getString(R.string.receipt_demo_card);
        }
        if ("DEMO_WALLET".equals(method)) {
            return getString(R.string.receipt_demo_wallet);
        }
        return getString(R.string.receipt_simulated);
    }

    private void addRow(int label, String value) {
        View row = getLayoutInflater().inflate(R.layout.item_receipt_row, summary, false);
        TextView labelView = row.findViewById(R.id.receipt_row_label);
        TextView valueView = row.findViewById(R.id.receipt_row_value);
        labelView.setText(label);
        valueView.setText(value == null || value.trim().isEmpty()
                ? getString(R.string.receipt_not_recorded) : value);
        summary.addView(row);
    }

    private void showStatus(int message) {
        summary.setVisibility(View.GONE);
        status.setText(message);
        status.setVisibility(View.VISIBLE);
    }

    @Override
    protected void onStop() {
        LotRepository.stopListening(registration);
        registration = null;
        super.onStop();
    }
}
