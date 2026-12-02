
package com.example.truparkingapp;

import android.app.AlarmManager;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;

public final class ParkingNotificationScheduler {

    public static final String CHANNEL_ID =
            "parking_reminders";

    public static final String ACTION_REMINDER =
            "com.example.truparkingapp.PARKING_REMINDER";

    public static final String ACTION_EXPIRED =
            "com.example.truparkingapp.PARKING_EXPIRED";

    private static final String PREFS =
            "parking_notification_schedule";

    // Notify 15 minutes before expiry.
    private static final long REMINDER_TIME_MS =
            15 * 60 * 1000L;

    private ParkingNotificationScheduler() {
    }

    public static void createNotificationChannel(
            Context context) {

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {

            NotificationChannel channel =
                    new NotificationChannel(
                            CHANNEL_ID,
                            "Parking Reminders",
                            NotificationManager.IMPORTANCE_HIGH
                    );

            channel.setDescription(
                    "Reminders about your active parking sessions"
            );

            channel.enableVibration(true);

            channel.setLockscreenVisibility(
                    android.app.Notification.VISIBILITY_PRIVATE
            );

            NotificationManager manager =
                    context.getSystemService(
                            NotificationManager.class
                    );

            if (manager != null) {
                manager.createNotificationChannel(channel);
            }
        }
    }

    static SharedPreferences preferences(Context context) {

        return context.getSharedPreferences(
                PREFS,
                Context.MODE_PRIVATE
        );
    }

    public static void schedule(
            Context context,
            String bookingId,
            String userId,
            String lotId,
            String spotNumber,
            long endsAt) {

        if (bookingId == null || userId == null) {
            return;
        }

        if (endsAt <= System.currentTimeMillis()) {
            return;
        }

        Context appContext =
                context.getApplicationContext();

        createNotificationChannel(appContext);

        SharedPreferences prefs =
                preferences(appContext);

        String key = userId + "/" + bookingId;

        long previousExpiry =
                prefs.getLong(key, -1L);

        // Avoid scheduling duplicate reminders for
        // an unchanged booking.
        if (previousExpiry == endsAt) {
            return;
        }

        // Remove reminders from the previous expiry.
        cancel(appContext, bookingId, userId);

        prefs.edit()
                .putLong(key, endsAt)
                .apply();

        long reminderAt =
                endsAt - REMINDER_TIME_MS;

        long now = System.currentTimeMillis();

        // If less than 15 minutes remain,
        // notify as soon as possible.
        reminderAt = Math.max(
                reminderAt,
                now + 1000L
        );

        if (reminderAt < endsAt) {

            scheduleAlarm(
                    appContext,
                    bookingId,
                    userId,
                    lotId,
                    spotNumber,
                    endsAt,
                    reminderAt,
                    ACTION_REMINDER
            );
        }

        scheduleAlarm(
                appContext,
                bookingId,
                userId,
                lotId,
                spotNumber,
                endsAt,
                endsAt,
                ACTION_EXPIRED
        );
    }

    private static Intent alarmIntent(
            Context context,
            String bookingId,
            String userId,
            String action) {

        Intent intent = new Intent(
                context,
                ParkingNotificationReceiver.class
        );

        intent.setAction(action);

        // A unique URI ensures every booking has
        // independent PendingIntents.
        intent.setData(
                new Uri.Builder()
                        .scheme("parkingmadeeasy")
                        .authority("reminder")
                        .appendPath(userId)
                        .appendPath(bookingId)
                        .appendPath(action)
                        .build()
        );

        return intent;
    }

    private static void scheduleAlarm(
            Context context,
            String bookingId,
            String userId,
            String lotId,
            String spotNumber,
            long endsAt,
            long triggerAt,
            String action) {

        Intent intent = alarmIntent(
                context,
                bookingId,
                userId,
                action
        );

        intent.putExtra("bookingId", bookingId);
        intent.putExtra("userId", userId);
        intent.putExtra("lotId", lotId);
        intent.putExtra("spotNumber", spotNumber);
        intent.putExtra("endsAt", endsAt);

        PendingIntent pendingIntent =
                PendingIntent.getBroadcast(
                        context,
                        0,
                        intent,
                        PendingIntent.FLAG_UPDATE_CURRENT
                                | PendingIntent.FLAG_IMMUTABLE
                );

        AlarmManager alarmManager =
                (AlarmManager) context.getSystemService(
                        Context.ALARM_SERVICE
                );

        if (alarmManager == null) {
            return;
        }

        boolean exactAllowed =
                Build.VERSION.SDK_INT
                        < Build.VERSION_CODES.S
                        || alarmManager.canScheduleExactAlarms();

        try {

            if (exactAllowed) {

                if (Build.VERSION.SDK_INT
                        >= Build.VERSION_CODES.M) {

                    alarmManager.setExactAndAllowWhileIdle(
                            AlarmManager.RTC_WAKEUP,
                            triggerAt,
                            pendingIntent
                    );

                } else {

                    alarmManager.setExact(
                            AlarmManager.RTC_WAKEUP,
                            triggerAt,
                            pendingIntent
                    );
                }

                return;
            }

        } catch (SecurityException ignored) {
            // Fall back to an inexact alarm if the
            // exact alarm permission was revoked.
        }

        if (Build.VERSION.SDK_INT
                >= Build.VERSION_CODES.M) {

            alarmManager.setAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    triggerAt,
                    pendingIntent
            );

        } else {

            alarmManager.set(
                    AlarmManager.RTC_WAKEUP,
                    triggerAt,
                    pendingIntent
            );
        }
    }

    public static void cancel(
            Context context,
            String bookingId,
            String userId) {

        if (bookingId == null || userId == null) {
            return;
        }

        cancelAlarm(
                context,
                bookingId,
                userId,
                ACTION_REMINDER
        );

        cancelAlarm(
                context,
                bookingId,
                userId,
                ACTION_EXPIRED
        );

        String key = userId + "/" + bookingId;

        preferences(context)
                .edit()
                .remove(key)
                .apply();

        NotificationManager manager =
                (NotificationManager) context.getSystemService(
                        Context.NOTIFICATION_SERVICE
                );

        if (manager != null) {

            manager.cancel(key, 1);
            manager.cancel(key, 2);
        }
    }

    private static void cancelAlarm(
            Context context,
            String bookingId,
            String userId,
            String action) {

        Intent intent = alarmIntent(
                context,
                bookingId,
                userId,
                action
        );

        PendingIntent pendingIntent =
                PendingIntent.getBroadcast(
                        context,
                        0,
                        intent,
                        PendingIntent.FLAG_NO_CREATE
                                | PendingIntent.FLAG_IMMUTABLE
                );

        if (pendingIntent == null) {
            return;
        }

        AlarmManager alarmManager =
                (AlarmManager) context.getSystemService(
                        Context.ALARM_SERVICE
                );

        if (alarmManager != null) {
            alarmManager.cancel(pendingIntent);
        }

        pendingIntent.cancel();
    }

    public static void cancelAllForUser(
            Context context,
            String userId) {

        if (userId == null) {
            return;
        }

        String prefix = userId + "/";

        for (String key :
                preferences(context).getAll().keySet()) {

            if (key.startsWith(prefix)) {

                String bookingId =
                        key.substring(prefix.length());

                cancel(
                        context,
                        bookingId,
                        userId
                );
            }
        }
    }
}
