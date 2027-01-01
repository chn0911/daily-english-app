package com.chn0911.dailyenglish;

import android.Manifest;
import android.app.Activity;
import android.app.AlarmManager;
import android.app.AlertDialog;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.TimePickerDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;
import android.provider.Settings;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Locale;

// The selection is a local wall-clock time. No service or network access is required.
final class ReminderSettings {
    static final String CHANNEL = "study_reminders";
    static final String ACTION = "com.chn0911.dailyenglish.STUDY_REMINDER";
    static final String DUE = "due";
    private static final int ALARM_REQUEST = 26001;
    private static final int PERMISSION_REQUEST = 26002;
    private static final String PREFS = "learning-reminder";
    private ReminderSettings() {}

    static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
    static boolean enabled(Context context) { return prefs(context).getBoolean("enabled", false); }
    static boolean canNotify(Context context) {
        if (Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) return false;
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        if (manager == null || !manager.areNotificationsEnabled()) return false;
        NotificationChannel channel = manager.getNotificationChannel(CHANNEL);
        return channel == null || channel.getImportance() != NotificationManager.IMPORTANCE_NONE;
    }
    static String timeLabel(int hour, int minute) {
        return String.format(Locale.KOREA, "%s %d:%02d", hour < 12 ? "오전" : "오후", hour % 12 == 0 ? 12 : hour % 12, minute);
    }
    static String summary(Context context) {
        SharedPreferences p = prefs(context);
        if (!enabled(context)) return "꺼짐";
        String result = timeLabel(p.getInt("hour", 7), p.getInt("minute", 0)) + " · "
                + (p.getBoolean("daily", true) ? "매일" : "한 번");
        return canNotify(context) ? result : result + " · 알림 권한 필요";
    }
    static void addControls(Activity activity, LinearLayout container) {
        LinearLayout card = Ui.column(activity);
        card.setBackground(Ui.rounded(activity, Ui.WHITE, 16, Ui.OUTLINE));
        Ui.pad(card, 16, 14, 16, 14);
        TextView title = Ui.text(activity, "학습 알림", 17, Ui.INK, true);
        TextView detail = Ui.text(activity, summary(activity), 14, Ui.MUTED, false);
        card.addView(title);
        Ui.gap(card, 4);
        card.addView(detail);
        Ui.gap(card, 10);
        card.addView(Ui.button(activity, "시간 및 반복 설정", Ui.WASH, Ui.BLUE, () -> show(activity, () -> detail.setText(summary(activity)))));
        container.addView(card);
    }

    static void show(Activity activity) { show(activity, () -> {}); }
    private static void show(Activity activity, Runnable onSaved) {
        createChannel(activity);
        SharedPreferences p = prefs(activity);
        int[] selected = {p.getInt("hour", 7), p.getInt("minute", 0)};
        LinearLayout content = Ui.column(activity);
        Ui.pad(content, 24, 8, 24, 12);
        Switch toggle = new Switch(activity);
        toggle.setText("학습 시간에 알려 주기");
        toggle.setTextColor(Ui.INK);
        toggle.setTextSize(16);
        toggle.setChecked(enabled(activity));
        content.addView(toggle);
        Ui.gap(content, 16);
        content.addView(Ui.text(activity, "알림 시간", 14, Ui.MUTED, true));
        TextView time = Ui.button(activity, timeLabel(selected[0], selected[1]), Ui.WASH, Ui.BLUE, () -> {});
        time.setOnClickListener(v -> new TimePickerDialog(activity, (view, hour, minute) -> {
            selected[0] = hour;
            selected[1] = minute;
            time.setText(timeLabel(hour, minute));
        }, selected[0], selected[1], android.text.format.DateFormat.is24HourFormat(activity)).show());
        content.addView(time);
        Ui.gap(content, 14);
        content.addView(Ui.text(activity, "반복", 14, Ui.MUTED, true));
        RadioGroup frequency = new RadioGroup(activity);
        RadioButton daily = new RadioButton(activity);
        daily.setId(android.view.View.generateViewId());
        daily.setText("매일");
        daily.setTextColor(Ui.INK);
        daily.setTextSize(16);
        RadioButton once = new RadioButton(activity);
        once.setId(android.view.View.generateViewId());
        once.setText("다음 학습 시간에 한 번");
        once.setTextColor(Ui.INK);
        once.setTextSize(16);
        frequency.addView(daily);
        frequency.addView(once);
        frequency.check(p.getBoolean("daily", true) ? daily.getId() : once.getId());
        content.addView(frequency);
        toggle.setOnCheckedChangeListener((v, checked) -> {
            time.setEnabled(checked);
            daily.setEnabled(checked);
            once.setEnabled(checked);
            time.setAlpha(checked ? 1f : .5f);
        });
        time.setEnabled(toggle.isChecked());
        daily.setEnabled(toggle.isChecked());
        once.setEnabled(toggle.isChecked());
        time.setAlpha(toggle.isChecked() ? 1f : .5f);
        Ui.gap(content, 10);
        TextView note = Ui.text(activity, "선택한 기기의 현지 시간에 알림을 보냅니다. 배터리 절약 모드 등 Android의 제한으로 시간이 다소 늦어질 수 있어요.", 13, Ui.MUTED, false);
        note.setLineSpacing(Ui.dp(activity, 3), 1f);
        content.addView(note);
        if (!canNotify(activity)) {
            Ui.gap(content, 10);
            content.addView(Ui.text(activity, "현재 알림 권한이 차단되어 있습니다.", 13, Ui.DEEP, true));
            content.addView(Ui.button(activity, "휴대전화 알림 설정", Ui.PAPER, Ui.BLUE, () -> {
                Intent settings = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, activity.getPackageName());
                activity.startActivity(settings);
            }));
        }
        new AlertDialog.Builder(activity).setTitle("학습 알림").setView(content)
                .setNegativeButton("취소", null)
                .setPositiveButton("저장", (dialog, which) -> {
                    boolean isEnabled = toggle.isChecked();
                    p.edit().putBoolean("enabled", isEnabled).putInt("hour", selected[0])
                            .putInt("minute", selected[1]).putBoolean("daily", frequency.getCheckedRadioButtonId() == daily.getId())
                            .remove(DUE).apply();
                    if (isEnabled) {
                        scheduleNext(activity);
                        if (Build.VERSION.SDK_INT >= 33 && activity.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                                != PackageManager.PERMISSION_GRANTED) {
                            activity.requestPermissions(new String[] {Manifest.permission.POST_NOTIFICATIONS}, PERMISSION_REQUEST);
                        } else if (!canNotify(activity)) {
                            Toast.makeText(activity, "휴대전화 알림 설정에서 학습 알림을 허용해 주세요.", Toast.LENGTH_LONG).show();
                        } else {
                            Toast.makeText(activity, "학습 알림이 설정되었습니다.", Toast.LENGTH_SHORT).show();
                        }
                    } else cancel(activity);
                    onSaved.run();
                }).show();
    }

    static void createChannel(Context c) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        if (nm == null) return;
        NotificationChannel ch = new NotificationChannel(CHANNEL, "학습 알림", NotificationManager.IMPORTANCE_DEFAULT);
        ch.setDescription("설정한 시간에 영어 학습을 시작할 수 있도록 알려 드립니다.");
        nm.createNotificationChannel(ch);
    }

    private static PendingIntent alarmIntent(Context c, long due, int flags) {
        return PendingIntent.getBroadcast(c, ALARM_REQUEST, new Intent(c, ReminderReceiver.class)
                .setAction(ACTION).putExtra(DUE, due), flags | PendingIntent.FLAG_IMMUTABLE);
    }
    static void cancel(Context c) {
        AlarmManager am = c.getSystemService(AlarmManager.class);
        PendingIntent current = alarmIntent(c, 0L, PendingIntent.FLAG_NO_CREATE);
        if (current != null) {
            if (am != null) am.cancel(current);
            current.cancel();
        }
        prefs(c).edit().remove(DUE).apply();
    }
    static void scheduleNext(Context c) {
        if (!enabled(c)) { cancel(c); return; }
        SharedPreferences p = prefs(c);
        long due = ReminderClock.next(System.currentTimeMillis(), p.getInt("hour", 7), p.getInt("minute", 0));
        scheduleAt(c, due);
    }
    private static void scheduleAt(Context c, long due) {
        AlarmManager am = c.getSystemService(AlarmManager.class);
        if (am == null) return;
        // Setting the same PendingIntent replaces any previous alarm.
        prefs(c).edit().putLong(DUE, due).apply();
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, due, alarmIntent(c, due, PendingIntent.FLAG_UPDATE_CURRENT));
    }
    static void ensureScheduled(Context c) {
        if (enabled(c) && alarmIntent(c, 0L, PendingIntent.FLAG_NO_CREATE) == null) restore(c, null);
    }
    static void restore(Context c, String action) {
        if (!enabled(c)) return;
        SharedPreferences p = prefs(c);
        boolean repeat = p.getBoolean("daily", true);
        long due = p.getLong(DUE, 0L);
        if (repeat || due == 0L) {
            scheduleNext(c);
        } else if (due <= System.currentTimeMillis()) {
            p.edit().putBoolean("enabled", false).apply();
            cancel(c);      // Do not send an old, missed one-shot notification after reboot.
        } else if (Intent.ACTION_TIMEZONE_CHANGED.equals(action) || Intent.ACTION_TIME_CHANGED.equals(action)) {
            scheduleNext(c);
        } else scheduleAt(c, due);
    }
}
