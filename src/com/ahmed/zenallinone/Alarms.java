package com.ahmed.zenallinone;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.GregorianCalendar;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;

/**
 * Orbit · Ahmed Rade
 *
 * Wake-up alarm model and time maths. Pure Java (no Android, no org.json),
 * so JVM tests can exercise it directly.
 * Stored JSON: [{id,hour,minute,label,days,on,rang?}]; "days" is a bit mask,
 * bit 0 = Monday ... bit 6 = Sunday, 0 = ring once. "rang" marks a ring-once
 * alarm that fired and is waiting for Dismiss (it may be snoozed).
 *
 * Ringing hook: schedule {@link #next}; after an alarm rings call
 * {@link #afterRing}, persist, and schedule {@link #next} again.
 */
public final class Alarms {
    private Alarms() {}

    public static final int EVERY_DAY = 0x7F;
    public static final int WEEKDAYS = 0x1F;
    public static final int WEEKEND = 0x60;

    public static final class Alarm {
        public final long id;
        public final int hour, minute, days;
        public final String label;
        public boolean on;
        /** Ring-once alarm already fired: no further regular trigger. */
        public boolean rang;

        public Alarm(long id, int hour, int minute, int days, String label, boolean on) {
            this.id = id;
            this.hour = hour;
            this.minute = minute;
            this.days = days & EVERY_DAY;
            this.label = label == null ? "" : label;
            this.on = on;
        }
    }

    /** The soonest enabled alarm and when it fires. */
    public static final class Upcoming {
        public final Alarm alarm;
        public final long at;
        Upcoming(Alarm alarm, long at) { this.alarm = alarm; this.at = at; }
    }

    /** Parse the stored array; unreadable entries are skipped. Sorted by time. */
    public static List<Alarm> parse(String raw) {
        List<Alarm> out = new ArrayList<>();
        Object root = Store.Pure.parse(raw);
        if (!(root instanceof List)) return out;
        for (Object o : (List<?>) root) {
            if (!(o instanceof Map)) continue;
            Map<?, ?> m = (Map<?, ?>) o;
            int hour = num(m, "hour", -1), minute = num(m, "minute", -1);
            if (hour < 0 || hour > 23 || minute < 0 || minute > 59) continue;
            Object id = m.get("id"), label = m.get("label");
            Alarm a = new Alarm(id instanceof Number ? ((Number) id).longValue() : -1,
                    hour, minute, num(m, "days", 0),
                    label instanceof String ? (String) label : "",
                    Boolean.TRUE.equals(m.get("on")));
            a.rang = Boolean.TRUE.equals(m.get("rang"));
            out.add(a);
        }
        Collections.sort(out, (x, y) -> x.hour != y.hour
                ? Integer.compare(x.hour, y.hour)
                : x.minute != y.minute ? Integer.compare(x.minute, y.minute)
                : Long.compare(x.id, y.id));
        return out;
    }

    private static int num(Map<?, ?> m, String key, int def) {
        Object v = m.get(key);
        return v instanceof Number ? ((Number) v).intValue() : def;
    }

    /** Bit index (0 = Monday) of a Calendar.DAY_OF_WEEK value. */
    public static int dayIndex(int calendarDayOfWeek) {
        return (calendarDayOfWeek + 5) % 7;
    }

    /**
     * First moment strictly after {@code now} at which this time of day
     * falls on an allowed day. A time skipped by a DST jump fires the
     * same distance after the jump.
     */
    public static long nextTrigger(int hour, int minute, int days,
                                   long now, TimeZone tz) {
        Calendar today = new GregorianCalendar(tz, Locale.US);
        today.setTimeInMillis(now);
        for (int offset = 0; offset <= 8; offset++) {
            // Step dates from noon so a DST change can't skip or repeat one.
            Calendar c = (Calendar) today.clone();
            c.set(Calendar.HOUR_OF_DAY, 12);
            c.add(Calendar.DAY_OF_MONTH, offset);
            if ((days & EVERY_DAY) != 0
                    && (days & 1 << dayIndex(c.get(Calendar.DAY_OF_WEEK))) == 0) continue;
            c.set(Calendar.HOUR_OF_DAY, hour);
            c.set(Calendar.MINUTE, minute);
            c.set(Calendar.SECOND, 0);
            c.set(Calendar.MILLISECOND, 0);
            if (c.getTimeInMillis() > now) return c.getTimeInMillis();
        }
        return -1;
    }

    /** Soonest enabled alarm, or null when none is on. */
    public static Upcoming next(List<Alarm> alarms, long now, TimeZone tz) {
        return next(alarms, now, tz, Collections.<Long, Long>emptyMap());
    }

    /** As above, counting pending snoozes (alarm id to trigger time). */
    public static Upcoming next(List<Alarm> alarms, long now, TimeZone tz,
                                Map<Long, Long> snoozed) {
        Upcoming best = null;
        for (Alarm a : alarms) {
            if (!a.on) continue;
            long at = a.rang && a.days == 0 ? -1
                    : nextTrigger(a.hour, a.minute, a.days, now, tz);
            Long snooze = snoozed.get(a.id);
            if (snooze != null && snooze > now && (at < 0 || snooze < at)) at = snooze;
            if (at > 0 && (best == null || at < best.at)) best = new Upcoming(a, at);
        }
        return best;
    }

    /** A ring-once alarm switches itself off; repeating alarms stay on. */
    public static void afterRing(Alarm a) {
        if (a.days == 0) a.on = false;
    }

    // ---- Text (EN / AR) ----

    private static final String[] DAYS_EN = {"Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"};
    private static final String[] DAYS_AR = {"الاثنين", "الثلاثاء", "الأربعاء", "الخميس", "الجمعة", "السبت", "الأحد"};

    public static String dayName(boolean ar, int index) {
        return (ar ? DAYS_AR : DAYS_EN)[index];
    }

    public static String tr(boolean ar, String key) {
        switch (key) {
            case "title":     return ar ? "المنبّه" : "Alarm";
            case "subtitle":  return ar ? "استيقظ في وقتك." : "Wake up on your time.";
            case "next":      return ar ? "المنبّه التالي" : "NEXT ALARM";
            case "none":      return ar ? "لا توجد منبّهات مفعّلة" : "No alarms on";
            case "empty":     return ar ? "لا توجد منبّهات بعد.\nأضف أول منبّه."
                                        : "No alarms yet.\nAdd your first wake-up.";
            case "add":       return ar ? "+  منبّه جديد" : "+  New alarm";
            case "new":       return ar ? "منبّه جديد" : "New alarm";
            case "edit":      return ar ? "تعديل المنبّه" : "Edit alarm";
            case "editShort": return ar ? "تعديل" : "Edit";
            case "label":     return ar ? "الاسم (اختياري)" : "Label (optional)";
            case "repeat":    return ar ? "التكرار" : "Repeat";
            case "once":      return ar ? "مرة واحدة" : "Once";
            case "daily":     return ar ? "كل يوم" : "Every day";
            case "weekdays":  return ar ? "من الاثنين إلى الجمعة" : "Weekdays";
            case "weekend":   return ar ? "السبت والأحد" : "Weekends";
            case "today":     return ar ? "اليوم" : "Today";
            case "tomorrow":  return ar ? "غدًا" : "Tomorrow";
            case "save":      return ar ? "حفظ" : "Save";
            case "cancel":    return ar ? "إلغاء" : "Cancel";
            case "delete":    return ar ? "حذف" : "Delete";
            case "deleteQ":   return ar ? "حذف المنبّه؟" : "Delete alarm?";
            case "removed":   return ar ? "سيتم حذف هذا المنبّه:" : "This alarm will be removed:";
            case "hour":      return ar ? "الساعة" : "Hour";
            case "minute":    return ar ? "الدقيقة" : "Minute";
            case "am":        return ar ? "ص" : "AM";
            case "pm":        return ar ? "م" : "PM";
            default:          return key;
        }
    }

    public static String formatTime(boolean ar, boolean h24, int hour, int minute) {
        if (h24) return String.format(Locale.US, "%02d:%02d", hour, minute);
        return String.format(Locale.US, "%d:%02d", (hour + 11) % 12 + 1, minute)
                + " " + tr(ar, hour < 12 ? "am" : "pm");
    }

    public static String repeatText(boolean ar, int days) {
        days &= EVERY_DAY;
        if (days == 0) return tr(ar, "once");
        if (days == EVERY_DAY) return tr(ar, "daily");
        if (days == WEEKDAYS) return tr(ar, "weekdays");
        if (days == WEEKEND) return tr(ar, "weekend");
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 7; i++) {
            if ((days & 1 << i) == 0) continue;
            if (sb.length() > 0) sb.append(ar ? "، " : " · ");
            sb.append(dayName(ar, i));
        }
        return sb.toString();
    }

    /** "Today 07:00", "Tomorrow 06:30", "Fri 06:30", or "No alarms on". */
    public static String summary(boolean ar, boolean h24, Upcoming up,
                                 long now, TimeZone tz) {
        if (up == null) return tr(ar, "none");
        Calendar c = new GregorianCalendar(tz, Locale.US);
        c.setTimeInMillis(up.at);
        Calendar d = new GregorianCalendar(tz, Locale.US);
        d.setTimeInMillis(now);
        d.set(Calendar.HOUR_OF_DAY, 12);
        int ahead = 0;
        while (ahead < 8 && !sameDay(c, d)) {
            d.add(Calendar.DAY_OF_MONTH, 1);
            ahead++;
        }
        String day = ahead == 0 ? tr(ar, "today")
                : ahead == 1 ? tr(ar, "tomorrow")
                : dayName(ar, dayIndex(c.get(Calendar.DAY_OF_WEEK)));
        // A week away shares today's weekday name; say so.
        if (ahead >= 7) day = ar ? "يوم " + day + " القادم" : "Next " + day;
        return day + " " + formatTime(ar, h24,
                c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE));
    }

    private static boolean sameDay(Calendar a, Calendar b) {
        return a.get(Calendar.YEAR) == b.get(Calendar.YEAR)
                && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR);
    }

    /** Time left, rounded up to the minute: "in 1 d 2 h", "in 7 h 5 min". */
    public static String timeLeft(boolean ar, long now, long at) {
        long mins = Math.max(1, (at - now + 59_999) / 60_000);
        long d = mins / 1440, h = mins / 60 % 24, m = mins % 60;
        if (ar) {
            String days = arPart(d, "يوم", "يومين", "أيام", "يومًا");
            String hours = arPart(h, "ساعة", "ساعتين", "ساعات", "ساعة");
            String minutes = arPart(m, "دقيقة", "دقيقتين", "دقائق", "دقيقة");
            return "بعد " + (d > 0 ? days + (h > 0 ? " و" + hours : "")
                    : h > 0 ? hours + (m > 0 ? " و" + minutes : "")
                    : minutes);
        }
        String text = d > 0 ? part(d, "d") + (h > 0 ? " " + part(h, "h") : "")
                : h > 0 ? part(h, "h") + (m > 0 ? " " + part(m, "min") : "")
                : part(m, "min");
        return "in " + text;
    }

    private static String part(long n, String unit) {
        return n + " " + unit;
    }

    /** Arabic counted noun: one, two, 3-10 (plural), 11 and up. */
    private static String arPart(long n, String one, String two,
                                 String few, String many) {
        if (n == 1) return one;
        if (n == 2) return two;
        long r = n % 100;
        return n + " " + (r >= 3 && r <= 10 ? few : r >= 11 ? many : one);
    }
}
