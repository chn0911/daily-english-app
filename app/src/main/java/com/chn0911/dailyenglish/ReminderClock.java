package com.chn0911.dailyenglish;

import java.util.Calendar;

final class ReminderClock {
    private ReminderClock() {}
    static long next(long now, int hour, int minute) {
        Calendar time = Calendar.getInstance();
        time.setTimeInMillis(now);
        time.set(Calendar.HOUR_OF_DAY, Math.max(0, Math.min(hour, 23)));
        time.set(Calendar.MINUTE, Math.max(0, Math.min(minute, 59)));
        time.set(Calendar.SECOND, 0);
        time.set(Calendar.MILLISECOND, 0);
        if (time.getTimeInMillis() <= now) {
            // Reset the desired hour after DST normalization if today's wall time was skipped.
            time.add(Calendar.DAY_OF_YEAR, 1);
            time.set(Calendar.HOUR_OF_DAY, Math.max(0, Math.min(hour, 23)));
            time.set(Calendar.MINUTE, Math.max(0, Math.min(minute, 59)));
        }
        return time.getTimeInMillis();
    }
}
