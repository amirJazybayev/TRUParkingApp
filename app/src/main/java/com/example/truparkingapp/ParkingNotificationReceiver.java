
package com.example.truparkingapp;

import android.Manifest;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;

import androidx.core.app.NotificationCompat;
import androidx.core.content.ContextCompat;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;

public class ParkingNotificationReceiver
        extends BroadcastReceiver {

    @Override
    public void onReceive(
            Context context,
            Intent intent) {

        if (intent == null) {
            return;
        }

        String bookingId =
                intent.getStringExtra("bookingId");

        String userId =
                intent.getStringExtra("userId");

        String lotId =
                intent.getStringExtra("lotId");

        String spotNumber =
                intent.getStringExtra("spotNumber");

        long endsAt =
                intent.getLongExtra("endsAt", 0L);

        if (bookingId == null
                || userId == null
                || endsAt <= 0) {

            return;
        }

        FirebaseUser currentUser =
                FirebaseAuth.getInstance()
                        .getCurrentUser();

        // Do not display another user's notifications.
        if (currentUser == null
                || currentUser.isAnonymous()
                || !userId.equals(currentUser.getUid())) {

            return;
        }

        String key = userId + "/" + bookingId;

        long scheduledExpiry =
                ParkingNotificationScheduler
                        .preferences(context)
                        .getLong(key, -1L);

        // Ignore outdated or cancelled reminders.
        if (scheduledExpiry != endsAt) {
            return;
        }

        String action = intent.getAction();

        boolean expired =
                ParkingNotificationScheduler
                        .ACTION_EXPIRED.equals(action);

        boolean reminder =
                ParkingNotificationScheduler
                        .ACTION_REMINDER.equals(action);

        if (!expired && !reminder) {
            return;
        }

        long now = System.currentTimeMillis();

        // Never send an "ending soon" message
        // after the parking session has expired.
        if (reminder && now >= endsAt) {
            return;
        }

        if (expired && now < endsAt) {
            return;
        }

        // Android 13 and later require permission.
        if (Build.VERSION.SDK_INT
                >= Build.VERSION_CODES.TIRAMISU

                && ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
        ) != PackageManager.PERMISSION_GRANTED) {

            return;
        }

        ParkingNotificationScheduler
                .createNotificationChannel(context);

        Intent openIntent = new Intent(
                context,
                ParkingSessionActivity.class
        );

        openIntent.putExtra(
                "bookingId",
                bookingId
        );

        openIntent.setData(
                new Uri.Builder()
                        .scheme("parkingmadeeasy")
                        .authority("session")
                        .appendPath(userId)
                        .appendPath(bookingId)
                        .build()
        );

        openIntent.setFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK
                        | Intent.FLAG_ACTIVITY_CLEAR_TOP
        );

        PendingIntent openPendingIntent =
                PendingIntent.getActivity(
                        context,
                        0,
                        openIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT
                                | PendingIntent.FLAG_IMMUTABLE
                );

        String title;
        String message;

        if (expired) {

            title = "Parking Session Expired";

            message =
                    "Your simulated parking session at Lot "
                            + lotId
                            + ", Spot "
                            + spotNumber
                            + " has ended.";

        } else {

            long remainingMinutes =
                    Math.max(
                            1,
                            (endsAt - now + 59_999L)
                                    / 60_000L
                    );

            title =
                    "Parking expires in "
                            + remainingMinutes
                            + " minute(s)!";

            message =
                    "Lot "
                            + lotId
                            + ", Spot "
                            + spotNumber
                            + ". Open the app to extend your parking.";
        }

        NotificationCompat.Builder builder =
                new NotificationCompat.Builder(
                        context,
                        ParkingNotificationScheduler.CHANNEL_ID
                )

                        .setSmallIcon(
                                android.R.drawable.ic_dialog_info
                        )

                        .setContentTitle(title)

                        .setContentText(message)

                        .setStyle(
                                new NotificationCompat.BigTextStyle()
                                        .bigText(message)
                        )

                        .setPriority(
                                NotificationCompat.PRIORITY_HIGH
                        )

                        .setCategory(
                                NotificationCompat.CATEGORY_REMINDER
                        )

                        .setVisibility(
                                NotificationCompat.VISIBILITY_PRIVATE
                        )

                        .setAutoCancel(true)

                        .setContentIntent(openPendingIntent);

        if (reminder) {

            builder.addAction(
                    android.R.drawable.ic_menu_view,
                    "View Parking Session",
                    openPendingIntent
            );
        }

        NotificationManager manager =
                (NotificationManager) context.getSystemService(
                        Context.NOTIFICATION_SERVICE
                );

        if (manager != null) {

            if (expired) {
                manager.cancel(key, 1);
            }

            manager.notify(
                    key,
                    expired ? 2 : 1,
                    builder.build()
            );
        }
    }
}
