package com.chn0911.dailyenglish;

import java.util.Calendar;
import java.util.TimeZone;

public final class ReminderClockCheck {
    static long at(int year, int month, int day, int hour, int minute, int second) {
        Calendar c=Calendar.getInstance();
        c.clear();
        c.set(year,month-1,day,hour,minute,second);
        return c.getTimeInMillis();
    }
    static void expect(long value, long expected) {
        if(value!=expected) throw new AssertionError("expected "+expected+" got "+value);
    }
    public static void main(String[] args) {
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Seoul"));
        expect(ReminderClock.next(at(2027,1,2,6,59,59),7,0),at(2027,1,2,7,0,0));
        expect(ReminderClock.next(at(2027,1,2,7,0,0),7,0),at(2027,1,3,7,0,0));
        expect(ReminderClock.next(at(2027,1,31,23,40,0),7,15),at(2027,2,1,7,15,0));
        expect(ReminderClock.next(at(2027,12,31,23,40,0),0,0),at(2028,1,1,0,0,0));
        TimeZone.setDefault(TimeZone.getTimeZone("America/New_York"));
        expect(ReminderClock.next(at(2027,3,13,9,0,1),7,30),at(2027,3,14,7,30,0));
        expect(ReminderClock.next(at(2027,11,6,9,0,1),7,30),at(2027,11,7,7,30,0));
        System.out.println("6 local-time checks passed");
    }
}
