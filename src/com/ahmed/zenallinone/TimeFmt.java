package com.ahmed.zenallinone;

import android.content.Context;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

/**
 * The one place clock times are formatted. Setting "time_format" is
 * "12" or "24"; until the owner picks one, the phone's setting is followed.
 * Display only: stored values stay epoch millis / minutes / "HH:mm".
 */
final class TimeFmt {
    private TimeFmt() {}

    static final String KEY = "time_format";

    static boolean is24(Context c) {
        try {
            String v = new Store(c).getString(KEY, "");
            if ("12".equals(v)) return false;
            if ("24".equals(v)) return true;
            return android.text.format.DateFormat.is24HourFormat(c);
        } catch (Exception e) {
            return true;
        }
    }

    static void set(Context c, boolean h24) {
        new Store(c).putString(KEY, h24 ? "24" : "12");
        try { Widgets.refreshAll(c); } catch (Throwable ignored) {}
    }

    /** SimpleDateFormat pattern for hours and minutes. */
    static String pattern(boolean h24) {
        return h24 ? "HH:mm" : "h:mm a";
    }

    static String time(boolean h24, long millis) {
        return new SimpleDateFormat(pattern(h24), Locale.ENGLISH).format(new Date(millis));
    }

    static String time(Context c, long millis) {
        return time(is24(c), millis);
    }

    static String withSeconds(boolean h24, long millis) {
        return new SimpleDateFormat(h24 ? "HH:mm:ss" : "h:mm:ss a", Locale.ENGLISH)
                .format(new Date(millis));
    }

    /** As above, with ص / م in Arabic, matching the alarm list. */
    static String withSeconds(boolean h24, long millis, boolean ar) {
        String text = withSeconds(h24, millis);
        return ar ? text.replace("AM", "ص").replace("PM", "م") : text;
    }

    private static final String[] WEEKDAYS_AR = {"الأحد", "الاثنين", "الثلاثاء",
            "الأربعاء", "الخميس", "الجمعة", "السبت"};
    private static final String[] MONTHS_AR = {"يناير", "فبراير", "مارس", "أبريل",
            "مايو", "يونيو", "يوليو", "أغسطس", "سبتمبر", "أكتوبر", "نوفمبر", "ديسمبر"};

    /** "الثلاثاء، 29 ديسمبر": Latin digits, like the rest of the clock. */
    static String arabicDate(Calendar c) {
        return WEEKDAYS_AR[c.get(Calendar.DAY_OF_WEEK) - 1] + "، "
                + c.get(Calendar.DAY_OF_MONTH) + " " + MONTHS_AR[c.get(Calendar.MONTH)];
    }

    /** Minutes from midnight; wraps into one day. 0 -> "00:00" / "12:00 AM". */
    static String minutes(boolean h24, int mins) {
        int m = ((mins % 1440) + 1440) % 1440;
        if (h24) return String.format(Locale.US, "%02d:%02d", m / 60, m % 60);
        return String.format(Locale.US, "%d:%02d %s",
                hour12(m / 60), m % 60, m < 720 ? "AM" : "PM");
    }

    static String minutes(Context c, int mins) {
        return minutes(is24(c), mins);
    }

    /** 0..23 -> 12, 1..11, 12, 1..11. */
    static int hour12(int hour24) {
        int h = hour24 % 12;
        return h == 0 ? 12 : h;
    }
}
