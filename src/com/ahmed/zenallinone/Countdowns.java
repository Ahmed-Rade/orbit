package com.ahmed.zenallinone;

import java.util.Locale;

/**
 * Pure formatting helpers for the stopwatch / countdowns.
 * No Android imports, so this is JVM-testable on its own.
 */
public final class Countdowns {
    private Countdowns() {}

    /**
     * Stopwatch elapsed time with milliseconds:
     * "00:00.000", "04:05.678", and "01:02:03.004" once past an hour.
     * Negative input clamps to zero.
     */
    public static String formatStopwatch(long ms) {
        if (ms < 0) ms = 0;
        long millis = ms % 1000;
        long totalSec = ms / 1000;
        long sec = totalSec % 60;
        long min = (totalSec / 60) % 60;
        long hr = totalSec / 3600;
        if (hr > 0) {
            return String.format(Locale.US, "%02d:%02d:%02d.%03d", hr, min, sec, millis);
        }
        return String.format(Locale.US, "%02d:%02d.%03d", min, sec, millis);
    }

    /**
     * Countdown remaining time, rounded up to the next whole second so a
     * timer never shows 00:00 before it has actually finished:
     * "04:05" under an hour, "03:04:05" under a day, "2d 03:04:05" beyond.
     * Negative input clamps to "00:00".
     */
    public static String formatRemaining(long ms) {
        if (ms <= 0) return "00:00";
        long totalSec = (ms + 999) / 1000;
        long sec = totalSec % 60;
        long min = (totalSec / 60) % 60;
        long hr = (totalSec / 3600) % 24;
        long days = totalSec / 86400;
        if (days > 0) {
            return String.format(Locale.US, "%dd %02d:%02d:%02d", days, hr, min, sec);
        }
        if (hr > 0) {
            return String.format(Locale.US, "%02d:%02d:%02d", hr, min, sec);
        }
        return String.format(Locale.US, "%02d:%02d", min, sec);
    }

    /** Snooze choices offered on the alarm screen / notification, minutes. */
    public static final int[] SNOOZE_MINUTES = {5, 10};

    /** Clamp a requested snooze to a sane range (1 minute .. 1 day). */
    public static int clampSnoozeMinutes(int minutes) {
        if (minutes < 1) return 1;
        if (minutes > 1440) return 1440;
        return minutes;
    }

    /** Wall-clock trigger for a snooze starting at {@code nowMillis}. */
    public static long snoozeTriggerMillis(long nowMillis, int minutes) {
        return nowMillis + clampSnoozeMinutes(minutes) * 60000L;
    }

    /**
     * Friendly duration for labels like "in 3d 4h" / "in 12m 30s":
     * "3d 4h", "4h 12m", "12m 30s", "30s", "0s". Shows at most the two
     * largest non-zero units. Negative input clamps to "0s".
     */
    public static String formatClockDuration(long ms) {
        if (ms <= 0) return "0s";
        long totalSec = (ms + 999) / 1000;
        long sec = totalSec % 60;
        long min = (totalSec / 60) % 60;
        long hr = (totalSec / 3600) % 24;
        long days = totalSec / 86400;
        if (days > 0) {
            return hr > 0 ? days + "d " + hr + "h" : days + "d";
        }
        if (hr > 0) {
            return min > 0 ? hr + "h " + min + "m" : hr + "h";
        }
        if (min > 0) {
            return sec > 0 ? min + "m " + sec + "s" : min + "m";
        }
        return sec + "s";
    }

    // ---- Alarm scheduling decision (pure, JVM-testable) ----

    /** Ringing items: AlarmManager.setAlarmClock (exact). */
    public static final int ALARM_TYPE_CLOCK = 0;
    /** Non-ringing, exact grant held (or pre-Android-12): setExactAndAllowWhileIdle. */
    public static final int ALARM_TYPE_EXACT_IDLE = 1;
    /** Non-ringing, no exact grant: setAndAllowWhileIdle (fires within minutes). */
    public static final int ALARM_TYPE_INEXACT_IDLE = 2;
    /** Trigger already past: do not schedule; caller reconciles missed state. */
    public static final int ALARM_TYPE_NONE_PAST = 3;

    /**
     * Which AlarmManager call to use. Ringing items (countdowns,
     * high-priority tasks, ringing events) always use setAlarmClock: it is
     * exact (needs an exact-alarm permission), exempt from most idle
     * restrictions, and the system treats the app as an alarm clock for
     * background-start purposes. Only quieter reminders depend on the
     * exact-alarm grant, degrading to inexact-while-idle without it.
     */
    public static int decideAlarmType(boolean ringing, boolean canScheduleExact,
                                      int sdkInt, long triggerMillis, long nowMillis) {
        if (triggerMillis <= nowMillis) return ALARM_TYPE_NONE_PAST;
        if (ringing) return ALARM_TYPE_CLOCK;
        if (sdkInt < 31 || canScheduleExact) return ALARM_TYPE_EXACT_IDLE;
        return ALARM_TYPE_INEXACT_IDLE;
    }

    // ---- Pending snooze re-arm (pure, JVM-testable) ----

    public static final long SNOOZE_GRACE_MS = 60L * 60L * 1000L;

    /** When to re-arm a stored snooze: its time, "now" if recently lapsed, else -1. */
    public static long snoozeRearmAt(long triggerMillis, long nowMillis) {
        if (triggerMillis > nowMillis) return triggerMillis;
        return nowMillis - triggerMillis <= SNOOZE_GRACE_MS ? nowMillis + 2000L : -1;
    }

    // ---- Ring delivery plan (pure, JVM-testable) ----

    /** Start the foreground AlarmService that actually rings. Always attempted. */
    public static final int PLAN_FOREGROUND_SERVICE = 1;
    /** High-importance notification carrying a full-screen intent. */
    public static final int PLAN_FULL_SCREEN_NOTIFICATION = 2;
    /** Same notification, demoted by the system to a heads-up (no FSI grant). */
    public static final int PLAN_HEADS_UP_NOTIFICATION = 4;
    /** Direct activity start: works foreground, silently blocked background. */
    public static final int PLAN_DIRECT_START = 8;

    /**
     * Delivery chain for a ringing item. The foreground service + direct
     * start are always attempted (the service rings audibly even with
     * notifications denied and the screen locked; the direct start covers
     * the foreground case). The notification adds the sanctioned
     * full-screen launch over the lock screen when both notification
     * permission and (Android 14+) full-screen-intent access are granted;
     * without the latter it degrades to a heads-up; without notification
     * permission it is dropped entirely and the service carries the alarm.
     */
    public static int ringDeliveryPlan(boolean notificationsAllowed,
                                       boolean fullScreenAllowed) {
        int plan = PLAN_FOREGROUND_SERVICE | PLAN_DIRECT_START;
        if (notificationsAllowed) {
            plan |= fullScreenAllowed
                    ? PLAN_FULL_SCREEN_NOTIFICATION
                    : PLAN_HEADS_UP_NOTIFICATION;
        }
        return plan;
    }

    // ---- Expired-while-away (missed) logic (pure, JVM-testable) ----

    /**
     * How late a countdown may be and still ring on app reopen / reboot
     * instead of being marked missed. Long enough to cover a reboot or a
     * killed process, short enough not to ambush the user hours later.
     */
    public static final long MISSED_RING_WINDOW_MS = 15L * 60L * 1000L;

    public static final int EXPIRY_NOT_EXPIRED = 0;
    /** Expired recently and never dismissed: ring now, honestly labelled late. */
    public static final int EXPIRY_RING_LATE = 1;
    /** Expired long ago: mark missed, do not ring. */
    public static final int EXPIRY_MISSED = 2;

    /**
     * Classify a countdown on reopen/boot. Only a countdown still marked
     * running can expire: dismissed/finished ones (running=false) and
     * future ones are untouched. Boundary: exactly at the window edge it
     * still rings; one millisecond past it is missed.
     */
    public static int classifyExpiry(boolean running, long endsAtMillis,
                                     long nowMillis) {
        if (!running || endsAtMillis <= 0 || endsAtMillis > nowMillis) {
            return EXPIRY_NOT_EXPIRED;
        }
        return nowMillis - endsAtMillis <= MISSED_RING_WINDOW_MS
                ? EXPIRY_RING_LATE : EXPIRY_MISSED;
    }

    /** True when the card should show the honest "Missed" state. */
    public static boolean isMissed(boolean missedFlag, boolean running,
                                   long endsAtMillis, long nowMillis) {
        if (missedFlag) return true;
        return classifyExpiry(running, endsAtMillis, nowMillis) == EXPIRY_MISSED;
    }

    // ---- Vibration patterns (pure data, JVM-testable) ----
    //
    // A pattern id is stored per countdown ("vibration" JSON field, "" =
    // use the default setting) and as the default in Store
    // "default_vibration_pattern". Timings/amplitudes feed
    // VibrationEffect.createWaveform(timings, amplitudes, repeat): segment
    // i lasts timings[i] ms at amplitudes[i] (0 = motor off, 255 = full).
    // Every pattern starts with a 0 ms off segment and ends with an off
    // segment, so repeating from index 0 loops cleanly.

    public static final String VIBRATION_OFF = "off";
    public static final String VIBRATION_GENTLE = "gentle";
    public static final String VIBRATION_PULSE = "pulse";
    public static final String VIBRATION_STRONG = "strong";
    public static final String VIBRATION_HEARTBEAT = "heartbeat";
    public static final String VIBRATION_DEFAULT_ID = VIBRATION_PULSE;

    private static final String[] VIBRATION_IDS = {
            VIBRATION_OFF, VIBRATION_GENTLE, VIBRATION_PULSE,
            VIBRATION_STRONG, VIBRATION_HEARTBEAT,
    };
    private static final String[] VIBRATION_NAMES = {
            "Off", "Gentle", "Pulse", "Strong", "Heartbeat",
    };
    private static final String[] VIBRATION_NAMES_AR = {
            "متوقف", "هادئ", "نبضي", "قوي", "نبض القلب",
    };
    private static final long[][] VIBRATION_TIMINGS = {
            {0},                                        // off
            {0, 180, 420, 180, 900},                    // gentle: two soft taps
            {0, 450, 250, 450, 700},                    // pulse: classic alarm
            {0, 700, 200, 700, 400},                    // strong: long hard buzzes
            {0, 120, 110, 240, 680},                    // heartbeat: lub-dub, pause
    };
    private static final int[][] VIBRATION_AMPLITUDES = {
            {0},
            {0, 90, 0, 90, 0},
            {0, 200, 0, 200, 0},
            {0, 255, 0, 255, 0},
            {0, 170, 0, 235, 0},
    };

    public static String[] vibrationIds() { return VIBRATION_IDS.clone(); }

    public static String[] vibrationNames() {
        return (CurrencyScreen.arabic() ? VIBRATION_NAMES_AR : VIBRATION_NAMES).clone();
    }

    public static boolean isVibrationId(String id) {
        if (id == null) return false;
        for (String v : VIBRATION_IDS) if (v.equals(id)) return true;
        return false;
    }

    /** Resolve any stored value to a real pattern id (default when unknown). */
    public static String resolveVibration(String id) {
        return isVibrationId(id) ? id : VIBRATION_DEFAULT_ID;
    }

    /**
     * Effective pattern for an item: its own pick if set (including "off"),
     * else the user's default, else Pulse. ""/null/unknown mean "no pick".
     */
    public static String effectiveVibration(String itemPick, String defaultPick) {
        if (isVibrationId(itemPick)) return itemPick;
        return resolveVibration(defaultPick);
    }

    public static String vibrationNameFor(String id) {
        for (int i = 0; i < VIBRATION_IDS.length; i++) {
            if (VIBRATION_IDS[i].equals(id)) return vibrationNames()[i];
        }
        return vibrationNames()[2]; // Pulse
    }

    private static int vibrationIndex(String id) {
        for (int i = 0; i < VIBRATION_IDS.length; i++) {
            if (VIBRATION_IDS[i].equals(id)) return i;
        }
        return 2; // Pulse
    }

    /** Waveform timings (ms per segment) for a pattern; copy, never shared. */
    public static long[] vibrationTimings(String id) {
        return VIBRATION_TIMINGS[vibrationIndex(id)].clone();
    }

    /** Waveform amplitudes (0..255 per segment), same length as timings. */
    public static int[] vibrationAmplitudes(String id) {
        return VIBRATION_AMPLITUDES[vibrationIndex(id)].clone();
    }

    /** One full cycle length in ms (0 for Off). */
    public static long vibrationCycleMs(String id) {
        long total = 0;
        for (long t : VIBRATION_TIMINGS[vibrationIndex(id)]) total += t;
        return total;
    }
}
