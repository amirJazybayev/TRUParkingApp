package com.example.truparkingapp;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.recyclerview.widget.ConcatAdapter;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.ListenerRegistration;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

public class ActiveBookingsActivity extends BaseActivity {

    private final LotRepository lotRepository = new LotRepository();
    private final Handler timerHandler = new Handler(Looper.getMainLooper());
    private ListenerRegistration bookingsRegistration;
    private ActiveBookingsAdapter activeAdapter;
    private ParkingHistoryAdapter historyAdapter;
    private ProgressBar progress;
    private TextView emptyText;
    private TextView errorText;
    private TextView countText;
    private List<Booking> allBookings = Collections.emptyList();
    private long nextExpiry = Long.MAX_VALUE;

    private final Runnable refreshCountdowns = new Runnable() {
        @Override
        public void run() {
            long now = System.currentTimeMillis();
            if (now >= nextExpiry) {
                showBookings(now);
            } else {
                activeAdapter.refreshTimers();
            }
            timerHandler.postDelayed(this, 1000L);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_active_bookings);
        WindowInsetsHelper.padForSystemBarsAndKeyboard(findViewById(R.id.active_bookings_root));
        setupBottomNavigation(R.id.nav_activity);

        MaterialToolbar toolbar = findViewById(R.id.toolbar_active_bookings);
        toolbar.setNavigationOnClickListener(view -> finish());
        progress = findViewById(R.id.progress_active_bookings);
        emptyText = findViewById(R.id.text_no_active_bookings);
        errorText = findViewById(R.id.text_active_bookings_error);
        countText = findViewById(R.id.text_active_booking_count);

        activeAdapter = new ActiveBookingsAdapter(this::openBooking);
        historyAdapter = new ParkingHistoryAdapter(this::openBooking);
        RecyclerView recycler = findViewById(R.id.recycler_active_bookings);
        recycler.setLayoutManager(new LinearLayoutManager(this));
        recycler.setAdapter(new ConcatAdapter(activeAdapter, historyAdapter));
        recycler.setItemAnimator(null);
        FirebaseUser testUser =
                new UserRepository().getCurrentUser();


    }

    @Override
    protected void onStart() {
        super.onStart();
        FirebaseUser user = new UserRepository().getCurrentUser();
        if (user == null || user.isAnonymous()) {
            Toast.makeText(this, R.string.bookings_sign_in, Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        progress.setVisibility(View.VISIBLE);
        errorText.setVisibility(View.GONE);
        emptyText.setVisibility(View.GONE);
        countText.setText(null);
        allBookings = Collections.emptyList();
        nextExpiry = Long.MAX_VALUE;
        activeAdapter.setBookings(allBookings);
        historyAdapter.setBookings(allBookings);

        bookingsRegistration = lotRepository.listenToUserBookings(user.getUid(),
                new LotRepository.Listener<List<Booking>>() {
                    @Override

                    public void onChanged(List<Booking> bookings) {

                        allBookings = bookings;

                        progress.setVisibility(View.GONE);

                        errorText.setVisibility(View.GONE);

                        long now = System.currentTimeMillis();

                        for (Booking booking : bookings) {

                            if (booking.getId() == null) {
                                continue;
                            }

                            if (booking.isActiveAt(now)) {

                                ParkingNotificationScheduler.schedule(
                                        getApplicationContext(),
                                        booking.getId(),
                                        user.getUid(),
                                        booking.getLotId(),
                                        String.valueOf(
                                                booking.getSpotNumber()
                                        ),
                                        booking.getEndsAt()
                                                .toDate()
                                                .getTime()
                                );

                            } else if (booking.getEndedAt() != null) {

                                ParkingNotificationScheduler.cancel(
                                        getApplicationContext(),
                                        booking.getId(),
                                        user.getUid()
                                );
                            }
                        }

                        showBookings(now);
                    }

                    @Override
                    public void onError(Exception error) {
                        progress.setVisibility(View.GONE);
                        errorText.setVisibility(View.VISIBLE);
                    }
                });
        timerHandler.post(refreshCountdowns);
    }

    private void showBookings(long now) {
        List<Booking> active = new ArrayList<>();
        List<Booking> finished = new ArrayList<>();
        for (Booking booking : allBookings) {
            if (booking.isActiveAt(now)) {
                active.add(booking);
            } else if (booking.hasReceiptAt(now)) {
                finished.add(booking);
            }
        }

        active.sort(Comparator.comparing(Booking::getEndsAt));
        finished.sort(Comparator.comparing(Booking::getReceiptEnd).reversed());
        nextExpiry = active.isEmpty()
                ? Long.MAX_VALUE : active.get(0).getEndsAt().toDate().getTime();

        activeAdapter.setBookings(active);
        historyAdapter.setBookings(finished);
        int count = active.size();
        countText.setText(getResources().getQuantityString(R.plurals.active_booking_count, count, count));
        emptyText.setVisibility(active.isEmpty() && finished.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private void openBooking(Booking booking) {
        if (booking.getId() == null) {
            return;
        }
        long now = System.currentTimeMillis();
        if (booking.hasReceiptAt(now)) {
            startActivity(ParkingReceiptActivity.intent(this, booking.getId()));
        } else if (booking.isActiveAt(now)) {
            Intent intent = new Intent(this, ParkingSessionActivity.class);
            intent.putExtra("bookingId", booking.getId());
            startActivity(intent);
        }
    }

    @Override
    protected void onStop() {
        timerHandler.removeCallbacks(refreshCountdowns);
        LotRepository.stopListening(bookingsRegistration);
        bookingsRegistration = null;
        super.onStop();
    }
}
