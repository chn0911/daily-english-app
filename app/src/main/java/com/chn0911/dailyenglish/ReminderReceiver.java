package com.chn0911.dailyenglish;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

public final class ReminderReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        if (!ReminderSettings.ACTION.equals(intent.getAction())) {
            String action = intent.getAction();
            if (Intent.ACTION_BOOT_COMPLETED.equals(action) || Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)
                    || Intent.ACTION_TIMEZONE_CHANGED.equals(action) || Intent.ACTION_TIME_CHANGED.equals(action)) {
                ReminderSettings.restore(context, action);
            }
            return;
        }
        SharedPreferences p = ReminderSettings.prefs(context);
        long due = intent.getLongExtra(ReminderSettings.DUE, -1L);
        if (!ReminderSettings.enabled(context) || due <= 0L || p.getLong(ReminderSettings.DUE, 0L) != due) return;
        if (p.getBoolean("daily", true)) ReminderSettings.scheduleNext(context);
        else {
            p.edit().putBoolean("enabled", false).apply();
            ReminderSettings.cancel(context);
        }
        if (!ReminderSettings.canNotify(context)) return;
        ReminderSettings.createChannel(context);
        NotificationManager nm = context.getSystemService(NotificationManager.class);
        if (nm == null) return;
        Intent open = new Intent(context, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent tap = PendingIntent.getActivity(context, 26003, open, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification notification = new Notification.Builder(context, ReminderSettings.CHANNEL)
                .setSmallIcon(R.drawable.ic_reminder)
                .setContentTitle("데일리 영어 · 학습 시간")
                .setContentText("지금 30분, 영어 회화를 연습해 보세요.")
                .setContentIntent(tap)
                .setAutoCancel(true)
                .setCategory(Notification.CATEGORY_REMINDER)
                .setVisibility(Notification.VISIBILITY_PRIVATE)
                .build();
        try { nm.notify(26004, notification); } catch (SecurityException ignored) {
            // Permission may be revoked between the check and posting.
        }
    }
}
