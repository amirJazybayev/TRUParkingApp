package com.example.truparkingapp;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import java.text.DateFormat;
import java.util.Collections;
import java.util.List;

final class ParkingHistoryAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

    private static final int HEADER = 0;
    private static final int BOOKING = 1;
    private final ActiveBookingsAdapter.OnBookingClickListener onClick;
    private final DateFormat dateTime = DateFormat.getDateTimeInstance(
            DateFormat.MEDIUM, DateFormat.SHORT);
    private List<Booking> bookings = Collections.emptyList();

    ParkingHistoryAdapter(ActiveBookingsAdapter.OnBookingClickListener onClick) {
        this.onClick = onClick;
    }

    void setBookings(List<Booking> bookings) {
        this.bookings = bookings;
        notifyDataSetChanged();
    }

    @Override
    public int getItemCount() {
        return bookings.isEmpty() ? 0 : bookings.size() + 1;
    }

    @Override
    public int getItemViewType(int position) {
        return position == 0 ? HEADER : BOOKING;
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
        LayoutInflater inflater = LayoutInflater.from(parent.getContext());
        if (type == HEADER) {
            return new RecyclerView.ViewHolder(
                    inflater.inflate(R.layout.item_parking_history_heading, parent, false)) {};
        }
        return new ReceiptHolder(inflater.inflate(R.layout.item_parking_history, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        if (position == 0) {
            return;
        }
        ReceiptHolder row = (ReceiptHolder) holder;
        Booking booking = bookings.get(position - 1);
        Context context = row.itemView.getContext();
        String lotName = booking.getLotName() == null
                ? context.getString(R.string.receipt_lot_name, booking.getLotId()) : booking.getLotName();
        row.title.setText(context.getString(R.string.history_booking_title, lotName));
        row.date.setText(dateTime.format(booking.getReceiptEnd().toDate()));
        row.itemView.setOnClickListener(view -> onClick.onBookingClick(booking));
    }

    private static final class ReceiptHolder extends RecyclerView.ViewHolder {
        final TextView title;
        final TextView date;

        ReceiptHolder(View itemView) {
            super(itemView);
            title = itemView.findViewById(R.id.history_booking_title);
            date = itemView.findViewById(R.id.history_booking_date);
        }
    }
}
