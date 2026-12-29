package com.thedynamiclinker.yhwh.tenistime;

import android.app.ActivityOptions;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.Icon;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.UserManager;
import android.service.notification.StatusBarNotification;
import android.text.format.DateFormat;

import java.util.Calendar;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

final class AlarmNotifications {
    static final int RING_ID = 10;
    private static final int MATH_ID = 11;
    private static final int SNOOZE_ID = 14;

    private final Context context;
    private final NotificationManager manager;

    AlarmNotifications(Context context) {
        this.context = context;
        manager = context.getSystemService(NotificationManager.class);
        NotificationChannel alarms = new NotificationChannel(AlarmClock.RING_CHANNEL, "Alarms",
                NotificationManager.IMPORTANCE_HIGH);
        alarms.setSound(null, null); // RingService owns the alarm-stream audio.
        alarms.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        manager.createNotificationChannel(alarms);
        NotificationChannel snoozes = new NotificationChannel(AlarmClock.SNOOZE_CHANNEL,
                "Snoozed alarms", NotificationManager.IMPORTANCE_LOW);
        snoozes.setSound(null, null);
        snoozes.setShowBadge(false);
        manager.createNotificationChannel(snoozes);
        manager.createNotificationChannel(new NotificationChannel(AlarmClock.MATH_CHANNEL,
                "YHWH", NotificationManager.IMPORTANCE_DEFAULT));
    }

    boolean canNotify(String channel) {
        NotificationChannel settings = manager.getNotificationChannel(channel);
        return manager.areNotificationsEnabled() && settings != null
                && settings.getImportance() != NotificationManager.IMPORTANCE_NONE;
    }

    boolean canUseFullScreenIntent() {
        return Build.VERSION.SDK_INT < 34 || manager.canUseFullScreenIntent();
    }

    boolean canHeadsUp() {
        NotificationChannel alarms = manager.getNotificationChannel(AlarmClock.RING_CHANNEL);
        return manager.areNotificationsEnabled() && alarms != null
                && alarms.getImportance() >= NotificationManager.IMPORTANCE_HIGH;
    }

    void postMathRebuke() {
        if (canNotify(AlarmClock.MATH_CHANNEL)) {
            manager.notify(MATH_ID, new Notification.Builder(context, AlarmClock.MATH_CHANNEL)
                    .setSmallIcon(R.drawable.ic_notification)
                    .setContentTitle("YHWH turned your alarms off")
                    .setContentText(AlarmClock.MATH_REBUKE)
                    .setStyle(new Notification.BigTextStyle().bigText(AlarmClock.MATH_REBUKE))
                    .setContentIntent(openApp(context))
                    .setAutoCancel(true)
                    .build());
        }
    }

    void dismissMathRebuke() {
        manager.cancel(MATH_ID);
    }

    Notification ringing(int alarmId, long when, boolean snoozed, int snoozeMinutes) {
        PendingIntent dismiss = action(AlarmReceiver.ACTION_DISMISS, alarmId, when);
        PendingIntent open = activity(context, AlarmClock.ACTION_OPEN_RING, 1, false);
        Icon actionIcon = Icon.createWithResource(context, R.drawable.ic_notification);
        Notification.Builder notification = alarmBuilder()
                .setContentTitle((snoozed ? "Snoozed alarm · " : "Alarm · ") + time(when))
                .setWhen(when)
                .setShowWhen(false)
                .setContentText("Abe. It’s ten. Get up.")
                .setContentIntent(open)
                .setDeleteIntent(dismiss)
                .setOngoing(true);
        if (snoozeMinutes > 0) {
            notification.addAction(new Notification.Action.Builder(actionIcon,
                    "Snooze " + snoozeMinutes + " min",
                    action(AlarmReceiver.ACTION_SNOOZE, alarmId, when)).build());
        }
        notification.addAction(new Notification.Action.Builder(actionIcon, "Stop", dismiss).build());
        // Android decides whether to open on the lock screen or show a heads-up with
        // actions. Before the first unlock the receiver still works without the activity.
        if (context.getSystemService(UserManager.class).isUserUnlocked()) {
            notification.setFullScreenIntent(
                    activity(context, AlarmClock.ACTION_OPEN_RING, 2, true), true);
        }
        if (Build.VERSION.SDK_INT >= 31) {
            notification.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
        }
        return notification.build();
    }

    /** Keep one quiet, independently cancellable reminder per snoozed alarm. */
    void syncSnoozes(List<AlarmClock.Alarm> alarms, boolean scheduled) {
        long now = System.currentTimeMillis();
        Map<String, AlarmClock.Alarm> pending = new HashMap<>();
        if (scheduled && canNotify(AlarmClock.SNOOZE_CHANNEL)) {
            for (AlarmClock.Alarm alarm : alarms) {
                if (alarm.enabled && alarm.snoozedUntil > now) {
                    pending.put("snooze-" + alarm.id, alarm);
                }
            }
        }
        for (StatusBarNotification current : manager.getActiveNotifications()) {
            if (current.getId() != SNOOZE_ID) continue;
            String tag = current.getTag();
            AlarmClock.Alarm alarm = pending.get(tag);
            if (alarm == null) {
                manager.cancel(tag, SNOOZE_ID);
            } else if (current.getNotification().when == alarm.snoozedUntil
                    && snoozeTitle(alarm).contentEquals(
                            current.getNotification().extras.getCharSequence(Notification.EXTRA_TITLE, ""))) {
                pending.remove(tag);
            }
        }
        for (Map.Entry<String, AlarmClock.Alarm> entry : pending.entrySet()) {
            AlarmClock.Alarm alarm = entry.getValue();
            long until = alarm.snoozedUntil;
            PendingIntent cancel = action(AlarmReceiver.ACTION_CANCEL_SNOOZE, alarm.id, until);
            manager.notify(entry.getKey(), SNOOZE_ID,
                    new Notification.Builder(context, AlarmClock.SNOOZE_CHANNEL)
                            .setSmallIcon(R.drawable.ic_notification)
                            .setCategory(Notification.CATEGORY_ALARM)
                            .setVisibility(Notification.VISIBILITY_PUBLIC)
                            .setContentTitle(snoozeTitle(alarm))
                            .setContentText("Daily alarm at " + dailyTime(alarm))
                            .setWhen(until)
                            .setUsesChronometer(true)
                            .setChronometerCountDown(true)
                            .setTimeoutAfter(until - now)
                            .setOngoing(true)
                            .setOnlyAlertOnce(true)
                            .setContentIntent(openApp(context))
                            .addAction(new Notification.Action.Builder(
                                    Icon.createWithResource(context, R.drawable.ic_notification),
                                    "Cancel snooze", cancel).build())
                            .build());
        }
    }

    private String snoozeTitle(AlarmClock.Alarm alarm) {
        return "Snoozed until " + time(alarm.snoozedUntil);
    }

    private String time(long when) {
        return DateFormat.getTimeFormat(context).format(when);
    }

    private String dailyTime(AlarmClock.Alarm alarm) {
        Calendar daily = Calendar.getInstance();
        daily.set(Calendar.HOUR_OF_DAY, alarm.hour);
        daily.set(Calendar.MINUTE, alarm.minute);
        return time(daily.getTimeInMillis());
    }

    void postPlaybackFallback(AlarmClock.Alarm alarm) {
        if (canNotify(AlarmClock.RING_CHANNEL)) {
            manager.notify(RING_ID, alarmBuilder()
                    .setContentTitle("Alarm · " + dailyTime(alarm))
                    .setContentText("Android blocked alarm audio. Tap to open Ten Is Time.")
                    .setContentIntent(openApp(context))
                    .setAutoCancel(true)
                    .build());
        }
    }

    void dismissAlarm() {
        manager.cancel(RING_ID);
    }

    static PendingIntent openApp(Context context) {
        return activity(context, Intent.ACTION_MAIN, 0, false);
    }

    private Notification.Builder alarmBuilder() {
        return new Notification.Builder(context, AlarmClock.RING_CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
                .setPriority(Notification.PRIORITY_MAX)
                .setCategory(Notification.CATEGORY_ALARM)
                .setVisibility(Notification.VISIBILITY_PUBLIC);
    }

    private PendingIntent action(String action, int alarmId, long when) {
        // PendingIntent identity ignores extras. Include both fields in the data URI.
        Intent intent = new Intent(context, AlarmReceiver.class)
                .setAction(action)
                .setData(Uri.fromParts("ten-is-time-control", alarmId + ":" + when, null))
                .putExtra(RingService.EXTRA_ID, alarmId)
                .putExtra(AlarmReceiver.EXTRA_WHEN, when);
        return PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_IMMUTABLE);
    }

    private static PendingIntent activity(Context context, String action, int requestCode,
                                          boolean fullScreen) {
        Intent intent = new Intent(context, MainActivity.class).setAction(action)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        Bundle options = null;
        if (fullScreen && Build.VERSION.SDK_INT >= 35) {
            int mode = Build.VERSION.SDK_INT >= 36
                    ? ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_ALWAYS
                    : ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED;
            options = ActivityOptions.makeBasic()
                    .setPendingIntentCreatorBackgroundActivityStartMode(mode).toBundle();
        }
        return PendingIntent.getActivity(context, requestCode, intent, PendingIntent.FLAG_IMMUTABLE,
                options);
    }
}
