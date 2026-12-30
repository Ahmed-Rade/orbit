package com.ahmed.zenallinone;

import android.Manifest;
import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.media.AudioAttributes;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;
import android.os.PowerManager;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.os.VibratorManager;
import android.provider.Settings;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Calendar;
import java.util.Iterator;

/**
 * Reminder scheduling + delivery levels for calendar events, tasks and
 * countdowns (Orbit v3 alarm system).
 *
 * Every reminder carries a delivery level:
 *   LEVEL_RING   — full-screen AlarmActivity, looping sound + vibration.
 *                  High-priority tasks, calendar events with "ring":true,
 *                  and every finished countdown.
 *   LEVEL_SOUND  — normal notification with sound + vibration.
 *                  Normal-priority tasks, ordinary calendar events.
 *   LEVEL_SILENT — quiet notification, no sound/vibration.
 *                  Low-priority tasks.
 *
 * Scheduling: RING items use AlarmManager.setAlarmClock (exact, needs an
 * exact-alarm permission on Android 12+, shown as an alarm by the system).
 * Other levels use exact alarms when allowed
 * (canScheduleExactAlarms), else setAndAllowWhileIdle which fires within
 * a few minutes of the target. See Countdowns.decideAlarmType.
 *
 * Ring delivery (v4 — the v3 chain silently failed backgrounded/locked:
 * a background startActivity is blocked since Android 10, the
 * full-screen intent is demoted on Android 14+ without the special
 * access grant, and the whole notification is dropped when
 * POST_NOTIFICATIONS is denied; nothing held a wake lock or rang on its
 * own). Now, in order:
 *   1. AlarmService, a mediaPlayback foreground service, is started from
 *      the alarm broadcast (exact-alarm receivers are exempt from the
 *      background FGS-start restriction). It holds a partial wake lock
 *      and loops sound + the chosen vibration pattern itself, so the
 *      alarm is audible with the screen locked, notifications denied,
 *      or full-screen access denied.
 *   2. Its ongoing high-importance notification carries a full-screen
 *      intent to AlarmActivity (the sanctioned lock-screen launch) plus
 *      Dismiss/Snooze actions. Without the Android 14+ full-screen
 *      grant it degrades to a heads-up; the service still rings.
 *   3. A direct AlarmActivity start is attempted, covering the
 *      foreground case.
 *   4. If the service start itself is refused, a fallback notification
 *      on the sounding "alarm" channel is posted instead.
 * Expired-while-away countdowns ring late within
 * Countdowns.MISSED_RING_WINDOW_MS on reopen/boot, else are marked
 * missed (never silently dropped). See reconcileExpiredCountdowns.
 *
 * Notification channels (ids are stable; users can tune them in system
 * settings): "reminders" (default importance + sound), "silent" (low,
 * no sound), "alarm" (high importance, alarm sound — fallback only),
 * "alarm_ring" (high importance, NO channel sound/vibration because
 * AlarmService rings itself; a sounding channel would double-ring).
 * No channel bypasses Do Not Disturb.
 */
public final class Reminders {
    /** Legacy single channel from v2; deleted on upgrade. */
    private static final String LEGACY_CHANNEL_ID = "orbit_reminders";

    public static final String CHANNEL_REMINDERS = "reminders";
    public static final String CHANNEL_SILENT = "silent";
    public static final String CHANNEL_ALARM = "alarm";
    /** Silent high-importance channel for the ringing foreground service. */
    public static final String CHANNEL_RING = "alarm_ring";
    /** Kept for source compatibility with v2 callers. */
    public static final String CHANNEL_ID = CHANNEL_REMINDERS;

    public static final String ACTION_FIRE = "com.ahmed.zenallinone.REMINDER_FIRE";
    public static final String ACTION_DISMISS = "com.ahmed.zenallinone.REMINDER_DISMISS";
    public static final String ACTION_SNOOZE = "com.ahmed.zenallinone.REMINDER_SNOOZE";
    /** Broadcast to a ringing AlarmActivity: stop now (dismiss/snooze handled). */
    public static final String ACTION_STOP_ALARM = "com.ahmed.zenallinone.STOP_ALARM";

    public static final int LEVEL_SILENT = 0;
    public static final int LEVEL_SOUND = 1;
    public static final int LEVEL_RING = 2;

    /** Store key for the user's default alarm sound selection. */
    public static final String KEY_DEFAULT_SOUND = "default_alarm_sound";
    /** Store key for the user's default vibration pattern selection. */
    public static final String KEY_DEFAULT_VIBRATION = "default_vibration_pattern";
    /** Store key of the Clock vibration switch (alarms + countdowns). */
    public static final String KEY_VIBRATION_ON = "vibration_on";
    /** Fallback channels used while that switch is off. */
    private static final String CHANNEL_ALARM_STILL = "alarm_still";
    private static final String CHANNEL_REMINDERS_STILL = "reminders_still";

    private Reminders() {}

    // ---- Pure level / channel decisions (JVM-testable) ----

    /** Task priority 0 Low / 1 Normal / 2 High -> delivery level. */
    public static int levelForPriority(int priority) {
        if (priority >= 2) return LEVEL_RING;
        if (priority <= 0) return LEVEL_SILENT;
        return LEVEL_SOUND;
    }

    /** Calendar event: explicit ring flag rings, otherwise a sounding nudge. */
    public static int levelForEvent(boolean ring) {
        return ring ? LEVEL_RING : LEVEL_SOUND;
    }

    /** Countdowns always ring like an alarm when they finish. */
    public static int levelForCountdown() {
        return LEVEL_RING;
    }

    /** Default level for a kind when a caller doesn't specify one. */
    public static int defaultLevelForKind(String kind) {
        if ("countdown".equals(kind)) return LEVEL_RING;
        return LEVEL_SOUND;
    }

    public static int clampLevel(int level) {
        if (level < LEVEL_SILENT) return LEVEL_SILENT;
        if (level > LEVEL_RING) return LEVEL_RING;
        return level;
    }

    /** Notification channel id for a delivery level. */
    public static String channelForLevel(int level) {
        switch (clampLevel(level)) {
            case LEVEL_RING: return CHANNEL_ALARM;
            case LEVEL_SILENT: return CHANNEL_SILENT;
            default: return CHANNEL_REMINDERS;
        }
    }

    /** Snooze trigger wall-clock time. Delegates to the pure helper. */
    public static long snoozeTriggerMillis(long nowMillis, int minutes) {
        return Countdowns.snoozeTriggerMillis(nowMillis, minutes);
    }

    // ---- Channels ----

    public static void ensureChannel(Context c) {
        ensureChannels(c);
    }

    public static void ensureChannels(Context c) {
        if (Build.VERSION.SDK_INT < 26) return;
        NotificationManager nm = (NotificationManager)
                c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        try { nm.deleteNotificationChannel(LEGACY_CHANNEL_ID); }
        catch (Exception ignored) {}

        AudioAttributes notifAttrs = new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build();
        AudioAttributes alarmAttrs = new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build();

        if (nm.getNotificationChannel(CHANNEL_REMINDERS) == null) {
            NotificationChannel ch = new NotificationChannel(CHANNEL_REMINDERS,
                    "Reminders", NotificationManager.IMPORTANCE_DEFAULT);
            ch.setDescription("Normal task and calendar reminders");
            Uri sound = RingtoneManager.getDefaultUri(
                    RingtoneManager.TYPE_NOTIFICATION);
            if (sound != null) ch.setSound(sound, notifAttrs);
            ch.enableVibration(true);
            ch.setVibrationPattern(new long[]{0, 220, 120, 220});
            nm.createNotificationChannel(ch);
        }
        if (nm.getNotificationChannel(CHANNEL_SILENT) == null) {
            NotificationChannel ch = new NotificationChannel(CHANNEL_SILENT,
                    "Silent reminders", NotificationManager.IMPORTANCE_LOW);
            ch.setDescription("Low-priority task reminders (no sound)");
            ch.setSound(null, null);
            ch.enableVibration(false);
            nm.createNotificationChannel(ch);
        }
        if (nm.getNotificationChannel(CHANNEL_ALARM) == null) {
            NotificationChannel ch = new NotificationChannel(CHANNEL_ALARM,
                    "Alarms", NotificationManager.IMPORTANCE_HIGH);
            ch.setDescription("Ringing alarms: finished countdowns, "
                    + "high-priority tasks and ringing events");
            // Fallback sound: if the full-screen alarm launch is blocked
            // (Android 14+ full-screen-intent restriction, notification
            // permission edge cases), the heads-up notification still
            // makes noise. AlarmActivity cancels this notification as
            // soon as it opens, so overlap is at most a moment.
            Uri sound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM);
            if (sound == null) {
                sound = RingtoneManager.getDefaultUri(
                        RingtoneManager.TYPE_NOTIFICATION);
            }
            if (sound != null) ch.setSound(sound, alarmAttrs);
            ch.enableVibration(true);
            ch.setVibrationPattern(new long[]{0, 400, 200, 400});
            ch.setBypassDnd(false);
            ch.setLockscreenVisibility(android.app.Notification.VISIBILITY_PUBLIC);
            nm.createNotificationChannel(ch);
        }
        // A channel's vibration can't change after creation, so the
        // vibration switch needs its own non-vibrating channels.
        if (nm.getNotificationChannel(CHANNEL_ALARM_STILL) == null) {
            NotificationChannel ch = new NotificationChannel(CHANNEL_ALARM_STILL,
                    "Alarms (no vibration)", NotificationManager.IMPORTANCE_HIGH);
            Uri sound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM);
            if (sound == null) {
                sound = RingtoneManager.getDefaultUri(
                        RingtoneManager.TYPE_NOTIFICATION);
            }
            if (sound != null) ch.setSound(sound, alarmAttrs);
            ch.enableVibration(false);
            ch.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
            nm.createNotificationChannel(ch);
        }
        if (nm.getNotificationChannel(CHANNEL_REMINDERS_STILL) == null) {
            NotificationChannel ch = new NotificationChannel(CHANNEL_REMINDERS_STILL,
                    "Missed alarms (no vibration)",
                    NotificationManager.IMPORTANCE_DEFAULT);
            Uri sound = RingtoneManager.getDefaultUri(
                    RingtoneManager.TYPE_NOTIFICATION);
            if (sound != null) ch.setSound(sound, notifAttrs);
            ch.enableVibration(false);
            nm.createNotificationChannel(ch);
        }
        if (nm.getNotificationChannel(CHANNEL_RING) == null) {
            // The foreground AlarmService loops the chosen sound and
            // vibration pattern itself, so this channel must stay silent
            // or the system ringtone would overlap the alarm. High
            // importance is still required for the full-screen intent.
            NotificationChannel ch = new NotificationChannel(CHANNEL_RING,
                    "Ringing alarms", NotificationManager.IMPORTANCE_HIGH);
            ch.setDescription("Ongoing notification while an Orbit alarm "
                    + "rings (the app plays the sound itself)");
            ch.setSound(null, null);
            ch.enableVibration(false);
            ch.setBypassDnd(false);
            ch.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
            nm.createNotificationChannel(ch);
        }
    }

    /** Ask for POST_NOTIFICATIONS (API 33+) if not granted. Returns true if already allowed. */
    public static boolean maybeRequestNotificationPermission(MainActivity a) {
        if (Build.VERSION.SDK_INT < 33) return true;
        if (a.hasPerm(Manifest.permission.POST_NOTIFICATIONS)) return true;
        a.requestPerms(new String[]{Manifest.permission.POST_NOTIFICATIONS}, granted -> {
            if (!granted) a.toast("Reminders need notification permission to show up");
        });
        return false;
    }

    public static boolean notificationsAllowed(Context c) {
        if (Build.VERSION.SDK_INT < 33) return true;
        return c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                == PackageManager.PERMISSION_GRANTED;
    }

    /**
     * Android 14+ restricts full-screen intents: USE_FULL_SCREEN_INTENT is
     * auto-granted only to calling/alarm-clock apps, everyone else must
     * grant it in system settings. When this is false, a RING delivery
     * degrades to a high-importance heads-up notification (with alarm
     * sound + Dismiss/Snooze actions) plus a direct activity-start attempt
     * that succeeds whenever the app is in the foreground.
     */
    public static boolean canUseFullScreenIntent(Context c) {
        if (Build.VERSION.SDK_INT < 34) return true;
        NotificationManager nm = (NotificationManager)
                c.getSystemService(Context.NOTIFICATION_SERVICE);
        return nm != null && nm.canUseFullScreenIntent();
    }

    /**
     * Exact-alarm grant (Android 12+). Only non-ringing reminders need
     * it; ringing items use setAlarmClock, which also needs it.
     */
    public static boolean canScheduleExactAlarms(Context c) {
        if (Build.VERSION.SDK_INT < 31) return true;
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        return am != null && am.canScheduleExactAlarms();
    }

    /** True when Orbit is exempt from battery optimization (Doze/App Standby). */
    public static boolean isIgnoringBatteryOptimizations(Context c) {
        try {
            PowerManager pm = (PowerManager)
                    c.getSystemService(Context.POWER_SERVICE);
            return pm != null
                    && pm.isIgnoringBatteryOptimizations(c.getPackageName());
        } catch (Exception e) {
            return false;
        }
    }

    // ---- Settings deep links (only ever fired from a user tap) ----

    /** Android 14+ full-screen-intent access for Orbit (null pre-34). */
    public static Intent fullScreenIntentSettingsIntent(Context c) {
        if (Build.VERSION.SDK_INT < 34) return null;
        return new Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT,
                Uri.parse("package:" + c.getPackageName()));
    }

    /** Exact-alarm special access for Orbit (null pre-31). */
    public static Intent exactAlarmSettingsIntent(Context c) {
        if (Build.VERSION.SDK_INT < 31) return null;
        return new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                Uri.parse("package:" + c.getPackageName()));
    }

    /** Orbit's notification settings (works even after a hard deny). */
    public static Intent notificationSettingsIntent(Context c) {
        Intent i = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS);
        i.putExtra(Settings.EXTRA_APP_PACKAGE, c.getPackageName());
        return i;
    }

    /**
     * Battery-optimization exemption request for Orbit. Needs the
     * REQUEST_IGNORE_BATTERY_OPTIMIZATIONS permission in the manifest;
     * callers fall back to the generic settings list if this throws.
     */
    public static Intent batteryOptimizationIntent(Context c) {
        return new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                Uri.parse("package:" + c.getPackageName()));
    }

    public static Intent batteryOptimizationListIntent() {
        return new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS);
    }

    // ---- Vibration (patterns are pure data in Countdowns) ----

    /** The user's default vibration pattern id (always a real pattern). */
    public static String defaultVibration(Context c) {
        try {
            return Countdowns.resolveVibration(new Store(c).getString(
                    KEY_DEFAULT_VIBRATION, Countdowns.VIBRATION_DEFAULT_ID));
        } catch (Exception e) {
            return Countdowns.VIBRATION_DEFAULT_ID;
        }
    }

    // ---- Clock vibration switch (wake-up alarms + countdowns) ----

    private static boolean isClockKind(String kind) {
        return KIND_ALARM.equals(kind) || "countdown".equals(kind);
    }

    /** Never set = on, unless the saved default pattern was already "off". */
    public static boolean isVibrationOn(Context c) {
        boolean unset = !Countdowns.VIBRATION_OFF.equals(defaultVibration(c));
        try {
            return new Store(c).getBool(KEY_VIBRATION_ON, unset);
        } catch (Exception e) {
            return unset;
        }
    }

    public static void setVibrationOn(Context c, boolean on) {
        new Store(c).putBool(KEY_VIBRATION_ON, on);
        if (!on) stopVibration(c);
    }

    /** The pattern alarms use while the switch is on (never "off"). */
    public static String clockVibration(Context c) {
        String id = defaultVibration(c);
        return Countdowns.VIBRATION_OFF.equals(id)
                ? Countdowns.VIBRATION_DEFAULT_ID : id;
    }

    /**
     * What an item vibrates with, decided when it rings: alarms already
     * scheduled or snoozed carry the pattern of that earlier moment.
     * Tasks and events keep their own payload.
     */
    static String ringVibration(Context c, String kind, long id, String payload) {
        if (!isClockKind(kind)) {
            return Countdowns.effectiveVibration(payload, defaultVibration(c));
        }
        if (!isVibrationOn(c)) return Countdowns.VIBRATION_OFF;
        if (KIND_ALARM.equals(kind)) return clockVibration(c);
        JSONObject cd = storedCountdown(c, id);
        return Countdowns.effectiveVibration(
                cd == null ? payload : cd.optString("vibration", ""),
                clockVibration(c));
    }

    /** Ring-time sound, for the same reason as {@link #ringVibration}. */
    static String ringSound(Context c, String kind, long id, String payload) {
        if (KIND_ALARM.equals(kind)) return defaultSound(c);
        if ("countdown".equals(kind)) {
            JSONObject cd = storedCountdown(c, id);
            if (cd != null) {
                return AlarmSounds.effective(cd.optString("sound", ""),
                        defaultSound(c));
            }
        }
        return AlarmSounds.resolve(payload);
    }

    private static JSONObject storedCountdown(Context c, long id) {
        try {
            return Store.findById(new Store(c).countdowns(), id);
        } catch (Exception e) {
            return null;
        }
    }

    private static Vibrator vibrator(Context c) {
        try {
            if (Build.VERSION.SDK_INT >= 31) {
                VibratorManager vm = (VibratorManager)
                        c.getSystemService(Context.VIBRATOR_MANAGER_SERVICE);
                return vm != null ? vm.getDefaultVibrator() : null;
            }
            return (Vibrator) c.getSystemService(Context.VIBRATOR_SERVICE);
        } catch (Exception e) {
            return null;
        }
    }

    /** Loop a vibration pattern while ringing ("off" = stay still). */
    public static void startVibration(Context c, String patternId) {
        String id = Countdowns.resolveVibration(patternId);
        if (Countdowns.VIBRATION_OFF.equals(id)) return;
        try {
            Vibrator v = vibrator(c);
            if (v != null && v.hasVibrator()) {
                v.vibrate(VibrationEffect.createWaveform(
                        Countdowns.vibrationTimings(id),
                        Countdowns.vibrationAmplitudes(id), 0));
            }
        } catch (Exception ignored) {}
    }

    /** Play a pattern once, for the picker preview. */
    public static void previewVibration(Context c, String patternId) {
        String id = Countdowns.resolveVibration(patternId);
        stopVibration(c);
        if (Countdowns.VIBRATION_OFF.equals(id)) return;
        try {
            Vibrator v = vibrator(c);
            if (v != null && v.hasVibrator()) {
                v.vibrate(VibrationEffect.createWaveform(
                        Countdowns.vibrationTimings(id),
                        Countdowns.vibrationAmplitudes(id), -1));
            }
        } catch (Exception ignored) {}
    }

    public static void stopVibration(Context c) {
        try {
            Vibrator v = vibrator(c);
            if (v != null) v.cancel();
        } catch (Exception ignored) {}
    }

    // ---- Payload / intents ----

    static int requestCode(String kind, long id) {
        return ((kind == null ? "r" : kind) + ":" + id).hashCode() & 0x7fffffff;
    }

    /** Notification id for a reminder (shared by receiver + AlarmActivity). */
    public static int notificationId(String kind, long id) {
        return requestCode(kind, id);
    }

    /** Fill the standard reminder payload extras onto an intent. */
    public static Intent putPayload(Intent i, String kind, long id, String title,
                                    String body, int level, String sound,
                                    int snoozeCount) {
        return putPayload(i, kind, id, title, body, level, sound, snoozeCount,
                Countdowns.VIBRATION_DEFAULT_ID);
    }

    /** Payload with the vibration pattern that should ring with it. */
    public static Intent putPayload(Intent i, String kind, long id, String title,
                                    String body, int level, String sound,
                                    int snoozeCount, String vibration) {
        i.putExtra("kind", kind);
        i.putExtra("id", id);
        i.putExtra("title", title);
        i.putExtra("body", body);
        i.putExtra("level", clampLevel(level));
        i.putExtra("sound", AlarmSounds.resolve(sound));
        i.putExtra("snoozeCount", snoozeCount);
        i.putExtra("vibration", Countdowns.resolveVibration(vibration));
        return i;
    }

    /** Intent that opens the full-screen alarm for this payload. */
    public static Intent alarmIntent(Context c, String kind, long id, String title,
                                     String body, int level, String sound,
                                     int snoozeCount) {
        return alarmIntent(c, kind, id, title, body, level, sound, snoozeCount,
                defaultVibration(c));
    }

    public static Intent alarmIntent(Context c, String kind, long id, String title,
                                     String body, int level, String sound,
                                     int snoozeCount, String vibration) {
        Intent i = new Intent(c, AlarmActivity.class);
        i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                | Intent.FLAG_ACTIVITY_CLEAR_TOP
                | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        return putPayload(i, kind, id, title, body, level, sound, snoozeCount,
                vibration);
    }

    /**
     * Launch the ringing alarm screen right now (foreground countdown
     * finish, or the receiver's direct-start attempt). Note a blocked
     * background start (Android 10+) usually does NOT throw — it is
     * silently dropped — so a true return only means "attempted". The
     * foreground service + full-screen-intent notification are what make
     * background delivery reliable.
     */
    public static boolean launchAlarmActivity(Context c, String kind, long id,
                                              String title, String body,
                                              int level, String sound,
                                              int snoozeCount) {
        return launchAlarmActivity(c, kind, id, title, body, level, sound,
                snoozeCount, defaultVibration(c));
    }

    public static boolean launchAlarmActivity(Context c, String kind, long id,
                                              String title, String body,
                                              int level, String sound,
                                              int snoozeCount, String vibration) {
        try {
            c.startActivity(alarmIntent(c, kind, id, title, body, level,
                    sound, snoozeCount, vibration));
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * Start the foreground AlarmService that rings (sound + vibration +
     * wake lock + full-screen-intent notification). Returns false if the
     * platform refused the start, so the caller can post the fallback
     * sounding notification instead.
     */
    public static boolean startAlarmService(Context c, String kind, long id,
                                            String title, String body,
                                            String sound, int snoozeCount,
                                            String vibration) {
        ensureChannels(c);
        Intent i = new Intent(c, AlarmService.class);
        i.setAction(AlarmService.ACTION_START);
        putPayload(i, kind, id, title, body, LEVEL_RING, sound, snoozeCount,
                vibration);
        long token = System.nanoTime();
        i.putExtra("ringToken", token);
        // Mark pending synchronously so an AlarmActivity launched in the
        // same instant knows the service owns the ringing (no double ring).
        AlarmService.markPending(kind, id, token);
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                c.startForegroundService(i);
            } else {
                c.startService(i);
            }
            return true;
        } catch (Exception e) {
            AlarmService.clearPending(kind, id);
            return false;
        }
    }

    /**
     * Stop the ringing service if it is ringing this exact item.
     * Returns true when it was (and is now stopping).
     */
    public static boolean stopAlarmService(String kind, long id) {
        return AlarmService.requestStop(kind, id);
    }

    /**
     * Ring right now through the full delivery chain: foreground service
     * (audible regardless of permissions/lock state), its full-screen
     * notification, and a direct activity start for the foreground case.
     * Used by the receiver, the foreground countdown finish, and the
     * ring-late reconciliation. Returns true if the service took it.
     */
    public static boolean deliverRingNow(Context c, String kind, long id,
                                         String title, String body,
                                         String sound, int snoozeCount,
                                         String vibration) {
        boolean serviceUp = startAlarmService(c, kind, id, title, body,
                sound, snoozeCount, vibration);
        if (!serviceUp) {
            postFallbackRingNotification(c, kind, id, title, body, sound,
                    snoozeCount, vibration);
        }
        launchAlarmActivity(c, kind, id, title, body, LEVEL_RING, sound,
                snoozeCount, vibration);
        return serviceUp;
    }

    /**
     * The ongoing ringing notification: full-screen intent to
     * AlarmActivity, tap opens it too, Dismiss / Snooze 5m / Snooze 10m
     * actions. Posted by AlarmService on the silent CHANNEL_RING, or as
     * the fallback on the sounding CHANNEL_ALARM when the service could
     * not start. Set as a foreground-service notification by the service.
     */
    public static Notification buildRingNotification(
            Context c, String kind, long id, String title, String body,
            String sound, int snoozeCount, String vibration, String channel) {
        Intent alarm = alarmIntent(c, kind, id, title, body, LEVEL_RING,
                sound, snoozeCount, vibration);
        PendingIntent fullScreenPi = PendingIntent.getActivity(c,
                notificationId(kind, id), alarm,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(c, channel)
                .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(new Notification.BigTextStyle().bigText(body))
                .setContentIntent(fullScreenPi)
                .setFullScreenIntent(fullScreenPi, true)
                .setCategory(Notification.CATEGORY_ALARM)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setOngoing(true)
                .setAutoCancel(false)
                .setOnlyAlertOnce(true)
                .addAction(notificationAction(c, kind, id, title, body,
                        LEVEL_RING, sound, snoozeCount, vibration,
                        ACTION_DISMISS, 0, "Dismiss"))
                .addAction(notificationAction(c, kind, id, title, body,
                        LEVEL_RING, sound, snoozeCount, vibration,
                        ACTION_SNOOZE, 5, "Snooze 5m"))
                .addAction(notificationAction(c, kind, id, title, body,
                        LEVEL_RING, sound, snoozeCount, vibration,
                        ACTION_SNOOZE, 10, "Snooze 10m"))
                .build();
    }

    /** One Dismiss/Snooze notification action back into ReminderReceiver. */
    public static Notification.Action notificationAction(
            Context c, String kind, long id, String title, String body,
            int level, String sound, int snoozeCount, String vibration,
            String action, int snoozeMinutes, String label) {
        Intent i = new Intent(c, ReminderReceiver.class);
        i.setAction(action);
        putPayload(i, kind, id, title, body, level, sound, snoozeCount,
                vibration);
        if (snoozeMinutes > 0) i.putExtra("snoozeMinutes", snoozeMinutes);
        int code = (kind + ":" + id + ":" + action + ":" + snoozeMinutes)
                .hashCode() & 0x7fffffff;
        PendingIntent pi = PendingIntent.getBroadcast(c, code, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Action.Builder(
                android.graphics.drawable.Icon.createWithResource(
                        c, android.R.drawable.ic_lock_idle_alarm),
                label, pi).build();
    }

    /** Fallback when the foreground service cannot start: sounding heads-up. */
    public static void postFallbackRingNotification(
            Context c, String kind, long id, String title, String body,
            String sound, int snoozeCount, String vibration) {
        ensureChannels(c);
        NotificationManager nm = (NotificationManager)
                c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        try {
            nm.notify(notificationId(kind, id), buildRingNotification(c, kind,
                    id, title, body, sound, snoozeCount, vibration,
                    isClockKind(kind) && !isVibrationOn(c)
                            ? CHANNEL_ALARM_STILL : CHANNEL_ALARM));
        } catch (Exception ignored) {}
    }

    private static PendingIntent pendingIntent(Context c, String kind, long id,
                                               String title, String body,
                                               int level, String sound,
                                               int snoozeCount) {
        return pendingIntent(c, kind, id, title, body, level, sound,
                snoozeCount, Countdowns.VIBRATION_DEFAULT_ID);
    }

    private static PendingIntent pendingIntent(Context c, String kind, long id,
                                               String title, String body,
                                               int level, String sound,
                                               int snoozeCount,
                                               String vibration) {
        Intent i = new Intent(c, ReminderReceiver.class);
        i.setAction(ACTION_FIRE);
        // Explicit component + per-item request code: multiple countdowns
        // (and tasks/events) each own an independent alarm; re-scheduling
        // the same item replaces its payload via UPDATE_CURRENT.
        putPayload(i, kind, id, title, body, level, sound, snoozeCount,
                vibration);
        return PendingIntent.getBroadcast(c, requestCode(kind, id), i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    /** The user's default alarm sound selection (always playable). */
    public static String defaultSound(Context c) {
        try {
            return AlarmSounds.resolve(
                    new Store(c).getString(KEY_DEFAULT_SOUND, AlarmSounds.DEFAULT_ID));
        } catch (Exception e) {
            return AlarmSounds.DEFAULT_ID;
        }
    }

    // ---- Scheduling ----

    public static void scheduleAt(Context c, String kind, long id,
                                  String title, String body, long triggerMillis) {
        scheduleAt(c, kind, id, title, body, triggerMillis,
                defaultLevelForKind(kind), defaultSound(c), 0);
    }

    public static void scheduleAt(Context c, String kind, long id,
                                  String title, String body, long triggerMillis,
                                  int level, String sound) {
        scheduleAt(c, kind, id, title, body, triggerMillis, level, sound, 0);
    }

    public static void scheduleAt(Context c, String kind, long id,
                                  String title, String body, long triggerMillis,
                                  int level, String sound, int snoozeCount) {
        scheduleAt(c, kind, id, title, body, triggerMillis, level, sound,
                snoozeCount, defaultVibration(c));
    }

    public static void scheduleAt(Context c, String kind, long id,
                                  String title, String body, long triggerMillis,
                                  int level, String sound, int snoozeCount,
                                  String vibration) {
        ensureChannels(c);
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        level = clampLevel(level);
        PendingIntent pi = pendingIntent(c, kind, id, title, body, level,
                sound, snoozeCount, vibration);
        int type = Countdowns.decideAlarmType(level == LEVEL_RING,
                canScheduleExactAlarms(c), Build.VERSION.SDK_INT,
                triggerMillis, System.currentTimeMillis());
        if (type == Countdowns.ALARM_TYPE_NONE_PAST) {
            // Never schedule into the past (it would fire immediately and
            // out of context). Countdown expiry is reconciled honestly by
            // reconcileExpiredCountdowns; past task/event reminders lapse.
            // A pending snooze shares this request code: the item's
            // original time being past must not cancel it.
            if (!snoozes(c).contains(snoozeKey(kind, id))) am.cancel(pi);
            return;
        }
        boolean dropped = KIND_ALARM.equals(kind)
                && snoozes(c).contains(snoozeKey(kind, id));
        snoozes(c).edit().remove(snoozeKey(kind, id)).apply();
        if (dropped) Widgets.refreshToday(c);
        try {
            if (type == Countdowns.ALARM_TYPE_CLOCK) {
                // Alarm-clock alarms need an exact-alarm permission
                // (see the manifest) and are exempt from most
                // idle restrictions — right tool for something that rings.
                // The show intent is what tapping the system's alarm icon
                // opens; Orbit's main screen (Timer is one tap away).
                Intent show = new Intent(c, MainActivity.class);
                show.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                        | Intent.FLAG_ACTIVITY_CLEAR_TOP);
                show.putExtra("openTab",
                        KIND_ALARM.equals(kind) ? KIND_ALARM : "timer");
                PendingIntent showPi = PendingIntent.getActivity(c,
                        requestCode(kind, id), show,
                        PendingIntent.FLAG_UPDATE_CURRENT
                                | PendingIntent.FLAG_IMMUTABLE);
                am.setAlarmClock(new AlarmManager.AlarmClockInfo(
                        triggerMillis, showPi), pi);
            } else if (type == Countdowns.ALARM_TYPE_EXACT_IDLE) {
                am.setExactAndAllowWhileIdle(
                        AlarmManager.RTC_WAKEUP, triggerMillis, pi);
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMillis, pi);
            }
        } catch (Exception e) {
            // Last-resort fallback (e.g. exact grant revoked between the
            // check and the call): inexact-while-idle still delivers.
            try {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMillis, pi);
            } catch (Exception ignored) {}
        }
    }

    /**
     * Re-arm the same payload {@code minutes} from now (snooze). Uses the
     * same request code as the original reminder, so cancelling the item
     * also cancels a pending snooze, and re-scheduling replaces it.
     */
    public static long scheduleSnooze(Context c, String kind, long id, String title,
                                      String body, int level, String sound,
                                      int minutes, int snoozeCount) {
        return scheduleSnooze(c, kind, id, title, body, level, sound, minutes,
                snoozeCount, defaultVibration(c));
    }

    public static long scheduleSnooze(Context c, String kind, long id, String title,
                                      String body, int level, String sound,
                                      int minutes, int snoozeCount,
                                      String vibration) {
        long trigger = snoozeTriggerMillis(System.currentTimeMillis(), minutes);
        scheduleAt(c, kind, id, title, body, trigger, level, sound, snoozeCount,
                vibration);
        // Countdowns persist their snooze in their own JSON.
        if (!"countdown".equals(kind)) {
            try {
                JSONObject o = new JSONObject();
                o.put("kind", kind).put("id", id).put("title", title).put("body", body)
                        .put("at", trigger).put("level", level).put("sound", sound)
                        .put("count", snoozeCount).put("vibration", vibration);
                snoozes(c).edit().putString(snoozeKey(kind, id), o.toString()).commit();
                if (KIND_ALARM.equals(kind)) Widgets.refreshToday(c);
            } catch (Exception ignored) {}
        }
        return trigger;
    }

    // ---- Pending snoozes (separate prefs: device state, never backed up) ----

    private static android.content.SharedPreferences snoozes(Context c) {
        return c.getSharedPreferences("orbit_snooze", Context.MODE_PRIVATE);
    }

    private static String snoozeKey(String kind, long id) { return kind + ":" + id; }

    /** The snoozed alarm fired or was dismissed. */
    public static void clearSnooze(Context c, String kind, long id) {
        snoozes(c).edit().remove(snoozeKey(kind, id)).apply();
        if (KIND_ALARM.equals(kind)) Widgets.refreshToday(c);
    }

    private static void rearmSnoozes(Context c) {
        long now = System.currentTimeMillis();
        for (Object raw : new java.util.ArrayList<Object>(snoozes(c).getAll().values())) {
            try {
                JSONObject o = new JSONObject(String.valueOf(raw));
                String kind = o.getString("kind");
                long id = o.getLong("id");
                long at = Countdowns.snoozeRearmAt(o.getLong("at"), now);
                if (at < 0) { clearSnooze(c, kind, id); continue; }
                scheduleAt(c, kind, id, o.optString("title"), o.optString("body"), at,
                        o.optInt("level", LEVEL_SOUND), o.optString("sound"),
                        o.optInt("count"), o.optString("vibration"));
                // scheduleAt cleared the record; keep it until the alarm fires.
                snoozes(c).edit().putString(snoozeKey(kind, id), o.toString()).commit();
            } catch (Exception ignored) {}
        }
    }

    /** Cancel every item's alarm (before an import replaces the data). */
    public static void cancelAll(Context c) {
        try {
            Store store = new Store(c);
            JSONObject events = store.events();
            Iterator<String> keys = events.keys();
            while (keys.hasNext()) {
                cancelEach(c, "event", events.optJSONArray(keys.next()));
            }
            cancelEach(c, "task", store.tasks());
            cancelEach(c, "countdown", store.countdowns());
            cancelAlarms(c, store.alarms());
            snoozes(c).edit().clear().commit();
        } catch (Exception ignored) {}
    }

    private static void cancelEach(Context c, String kind, JSONArray items) {
        if (items == null) return;
        for (int i = 0; i < items.length(); i++) {
            JSONObject o = items.optJSONObject(i);
            if (o != null) cancel(c, kind, o.optLong("id", -1));
        }
    }

    /** Cancel only the scheduled alarm (keep any posted notification). */
    public static void cancelAlarmOnly(Context c, String kind, long id) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am != null) {
            am.cancel(pendingIntent(c, kind, id, "", "", LEVEL_SOUND, null, 0));
        }
    }

    /**
     * Cancel an item completely: scheduled alarm, posted notification,
     * and — if it is ringing right now — the ringing service. Used on
     * pause / reset / edit / delete so nothing rings for a gone item.
     */
    public static void cancel(Context c, String kind, long id) {
        clearSnooze(c, kind, id);
        cancelAlarmOnly(c, kind, id);
        stopAlarmService(kind, id);
        NotificationManager nm = (NotificationManager)
                c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) {
            try { nm.cancel(notificationId(kind, id)); } catch (Exception ignored) {}
        }
    }

    // ---- Calendar events ----
    /** Event JSON: {id,title,desc,startMin,endMin,allDay,reminderMin,ring?,sound?}. */
    public static long eventTriggerMillis(JSONObject ev, String dateKey) {
        int reminder = ev.optInt("reminderMin", -1);
        if (reminder < 0) return -1;
        int startMin = ev.optInt("startMin", -1);
        if (ev.optBoolean("allDay", false) || startMin < 0) startMin = 9 * 60;
        return wallClockTrigger(dateKey, startMin, reminder);
    }

    /** Local wall-clock time on the date, minus the lead; -1 if unparseable. */
    public static long wallClockTrigger(String dateKey, int startMin, int leadMin) {
        try {
            String[] p = dateKey.split("-");
            Calendar cal = Calendar.getInstance();
            cal.set(Integer.parseInt(p[0]), Integer.parseInt(p[1]) - 1,
                    Integer.parseInt(p[2]), 0, 0, 0);
            cal.set(Calendar.MILLISECOND, 0);
            // Set the clock; adding minutes from midnight drifts on DST days.
            cal.set(Calendar.HOUR_OF_DAY, startMin / 60);
            cal.set(Calendar.MINUTE, startMin % 60);
            cal.add(Calendar.MINUTE, -leadMin);
            return cal.getTimeInMillis();
        } catch (Exception e) {
            return -1;
        }
    }

    public static void scheduleEvent(Context c, JSONObject ev, String dateKey) {
        long id = ev.optLong("id", -1);
        if (id < 0) return;
        long trigger = eventTriggerMillis(ev, dateKey);
        if (trigger < 0) { cancel(c, "event", id); return; }
        String title = ev.optString("title", "Event");
        int reminder = ev.optInt("reminderMin", 0);
        String body = reminder == 0 ? "Starting now"
                : "Starts in " + humanMinutes(reminder);
        String desc = ev.optString("desc", "");
        if (!desc.isEmpty()) body = body + " · " + desc;
        int level = levelForEvent(ev.optBoolean("ring", false));
        String sound = AlarmSounds.effective(
                ev.optString("sound", ""), defaultSound(c));
        String vibration = Countdowns.effectiveVibration(
                ev.optString("vibration", ""), defaultVibration(c));
        scheduleAt(c, "event", id, title, body, trigger, level, sound, 0,
                vibration);
    }

    public static void cancelEvent(Context c, long id) { cancel(c, "event", id); }

    // ---- Tasks ----
    /** Task JSON: {id,title,done,priority,dueMillis,reminderMin,sound?}. */
    public static void scheduleTask(Context c, JSONObject task) {
        long id = task.optLong("id", -1);
        if (id < 0) return;
        long due = task.optLong("dueMillis", 0);
        int reminder = task.optInt("reminderMin", -1);
        if (due <= 0 || reminder < 0 || task.optBoolean("done", false)) {
            cancel(c, "task", id);
            return;
        }
        long trigger = due - reminder * 60000L;
        String body = reminder == 0 ? "Due now" : "Due in " + humanMinutes(reminder);
        int level = levelForPriority(task.optInt("priority", 1));
        String sound = AlarmSounds.effective(
                task.optString("sound", ""), defaultSound(c));
        String vibration = Countdowns.effectiveVibration(
                task.optString("vibration", ""), defaultVibration(c));
        scheduleAt(c, "task", id, task.optString("title", "Task"), body,
                trigger, level, sound, 0, vibration);
    }

    public static void cancelTask(Context c, long id) { cancel(c, "task", id); }

    // ---- Countdowns ----
    /**
     * Countdown JSON may carry "sound" (built-in id or custom URI;
     * "" = default) and "vibration" (pattern id; ""/missing = default,
     * so pre-v4 countdowns keep working unchanged).
     */
    public static void scheduleCountdown(Context c, long id, String name,
                                         long triggerMillis) {
        scheduleCountdown(c, id, name, triggerMillis, null, null);
    }

    public static void scheduleCountdown(Context c, long id, String name,
                                         long triggerMillis, String sound) {
        scheduleCountdown(c, id, name, triggerMillis, sound, null);
    }

    public static void scheduleCountdown(Context c, long id, String name,
                                         long triggerMillis, String sound,
                                         String vibration) {
        String effectiveSound = AlarmSounds.effective(sound, defaultSound(c));
        String effectiveVibration = Countdowns.effectiveVibration(
                vibration, defaultVibration(c));
        scheduleAt(c, "countdown", id, name, "Countdown finished",
                triggerMillis, LEVEL_RING, effectiveSound, 0,
                effectiveVibration);
    }

    public static void cancelCountdown(Context c, long id) { cancel(c, "countdown", id); }

    // ---- Wake-up alarms ----
    // Two independent alarms per item: the regular occurrence uses the
    // request code of KIND_ALARM_NEXT, a snooze uses the normal "alarm"
    // code, so snoozing never replaces tomorrow's repeat.
    public static final String KIND_ALARM = "alarm";
    private static final String KIND_ALARM_NEXT = "alarm_next";
    /** Marks a regular (not snoozed) alarm broadcast. */
    static final String EXTRA_SCHEDULED = "scheduled";

    private static PendingIntent alarmNextIntent(Context c, Alarms.Alarm a, long id) {
        Intent i = new Intent(c, ReminderReceiver.class);
        i.setAction(ACTION_FIRE);
        String label = a == null ? "" : a.label;
        boolean ar = CurrencyScreen.arabic();
        putPayload(i, KIND_ALARM, id,
                label.isEmpty() ? Alarms.tr(ar, "title") : label,
                a == null ? "" : Alarms.formatTime(ar, TimeFmt.is24(c), a.hour, a.minute),
                LEVEL_RING, defaultSound(c), 0, defaultVibration(c));
        i.putExtra(EXTRA_SCHEDULED, true);
        return PendingIntent.getBroadcast(c, requestCode(KIND_ALARM_NEXT, id), i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private static void cancelAlarmNext(Context c, long id) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am != null) am.cancel(alarmNextIntent(c, null, id));
    }

    private static void scheduleAlarmNext(Context c, Alarms.Alarm a) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        if (!a.on || (a.rang && a.days == 0)) {
            cancelAlarmNext(c, a.id);
            return;
        }
        long at = Alarms.nextTrigger(a.hour, a.minute, a.days,
                System.currentTimeMillis(), java.util.TimeZone.getDefault());
        if (at < 0) return;
        ensureChannels(c);
        PendingIntent pi = alarmNextIntent(c, a, a.id);
        Intent show = new Intent(c, MainActivity.class);
        show.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        show.putExtra("openTab", KIND_ALARM);
        PendingIntent showPi = PendingIntent.getActivity(c,
                requestCode(KIND_ALARM_NEXT, a.id), show,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        try {
            am.setAlarmClock(new AlarmManager.AlarmClockInfo(at, showPi), pi);
        } catch (Exception e) {
            try { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi); }
            catch (Exception ignored) {}
        }
    }

    private static java.util.List<Alarms.Alarm> alarmList(Store store) {
        return Alarms.parse(store.alarms().toString());
    }

    private static Alarms.Alarm findAlarm(Store store, long id) {
        for (Alarms.Alarm a : alarmList(store)) if (a.id == id) return a;
        return null;
    }

    /**
     * The user added, edited, toggled or deleted this alarm (already
     * saved): drop any snooze or ring, then schedule it again if on.
     */
    public static void alarmChanged(Context c, long id) {
        cancel(c, KIND_ALARM, id);
        cancelAlarmNext(c, id);
        Alarms.Alarm a = findAlarm(new Store(c), id);
        if (a != null) scheduleAlarmNext(c, a);
    }

    /**
     * The regular occurrence fired. Schedules the next repeat, or marks a
     * ring-once alarm as rung. False = stale broadcast, don't ring.
     */
    static boolean alarmFired(Context c, long id) {
        Store store = new Store(c);
        Alarms.Alarm a = findAlarm(store, id);
        if (a == null || !a.on) return false;
        // A leftover snooze of the previous ring must not ring again.
        cancelAlarmOnly(c, KIND_ALARM, id);
        if (a.days == 0) {
            try {
                JSONArray all = store.alarms();
                JSONObject o = Store.findById(all, id);
                if (o != null) {
                    o.put("rang", true);
                    store.saveAlarms(all);
                }
            } catch (Exception ignored) {}
        } else {
            scheduleAlarmNext(c, a);
        }
        return true;
    }

    /** Dismissed (or gave up): a rung ring-once alarm switches off. */
    public static void finishAlarm(Context c, long id) {
        try {
            clearSnooze(c, KIND_ALARM, id);
            Store store = new Store(c);
            Alarms.Alarm a = findAlarm(store, id);
            // Not rung = edited since it fired; leave the new setting alone.
            if (a == null || !a.rang) return;
            Alarms.afterRing(a);
            JSONArray all = store.alarms();
            JSONObject o = Store.findById(all, id);
            if (o == null) return;
            o.put("on", a.on);
            o.remove("rang");
            store.saveAlarms(all);
        } catch (Exception ignored) {}
    }

    /** Pending snoozes of wake-up alarms: id to trigger time. */
    public static java.util.Map<Long, Long> alarmSnoozes(Context c) {
        java.util.Map<Long, Long> out = new java.util.HashMap<>();
        for (Object raw : snoozes(c).getAll().values()) {
            try {
                JSONObject o = new JSONObject(String.valueOf(raw));
                if (KIND_ALARM.equals(o.getString("kind"))) {
                    out.put(o.getLong("id"), o.getLong("at"));
                }
            } catch (Exception ignored) {}
        }
        return out;
    }

    /**
     * Schedule every enabled alarm (app start, boot, clock change, import).
     * A rung ring-once alarm with nothing left pending is switched off.
     */
    public static void rescheduleAlarms(Context c) {
        try {
            Store store = new Store(c);
            java.util.Map<Long, Long> snoozed = alarmSnoozes(c);
            long now = System.currentTimeMillis();
            for (Alarms.Alarm a : alarmList(store)) {
                Long at = snoozed.get(a.id);
                boolean snoozePending = at != null
                        && Countdowns.snoozeRearmAt(at, now) >= 0;
                if (a.rang && a.days == 0 && !snoozePending
                        && !AlarmService.isRinging(KIND_ALARM, a.id)) {
                    finishAlarm(c, a.id);
                    a = findAlarm(store, a.id);
                    if (a == null) continue;
                }
                scheduleAlarmNext(c, a);
            }
        } catch (Exception ignored) {}
    }

    /** Cancel these alarms' schedules and snoozes (data being replaced). */
    public static void cancelAlarms(Context c, JSONArray items) {
        if (items == null) return;
        for (int i = 0; i < items.length(); i++) {
            JSONObject o = items.optJSONObject(i);
            if (o == null) continue;
            long id = o.optLong("id", -1);
            cancel(c, KIND_ALARM, id);
            cancelAlarmNext(c, id);
        }
    }

    /**
     * Reflect a ringing countdown's outcome back into its JSON so the
     * Timer screen and boot reschedule agree with reality:
     * dismissed -> finished; snoozed -> running again until the snooze
     * trigger (duration mode; a date countdown keeps its target and just
     * re-rings). No-op if the countdown no longer exists.
     */
    public static void markCountdownFinished(Context c, long id) {
        updateCountdown(c, id, false, 0);
    }

    public static void markCountdownSnoozed(Context c, long id, long triggerMillis) {
        updateCountdown(c, id, true, triggerMillis);
    }

    private static void updateCountdown(Context c, long id, boolean snoozed,
                                        long triggerMillis) {
        try {
            Store store = new Store(c);
            JSONArray cds = store.countdowns();
            boolean changed = false;
            for (int i = 0; i < cds.length(); i++) {
                JSONObject cd = cds.optJSONObject(i);
                if (cd == null || cd.optLong("id", -1) != id) continue;
                if (snoozed) {
                    // Both modes: endsAt becomes the snooze trigger (for a
                    // date countdown targetMillis keeps the original
                    // target; effective end is max of the two).
                    cd.put("running", true);
                    cd.put("endsAt", triggerMillis);
                    cd.put("remainingMillis",
                            Math.max(0, triggerMillis - System.currentTimeMillis()));
                    cd.put("missed", false);
                    cd.put("missedAt", 0);
                    changed = true;
                } else {
                    cd.put("running", false);
                    cd.put("remainingMillis", 0);
                    cd.put("missed", false);
                    cd.put("missedAt", 0);
                    if (!"date".equals(cd.optString("mode", "dur"))) {
                        cd.put("endsAt", 0);
                    }
                    changed = true;
                }
                break;
            }
            if (changed) store.saveCountdowns(cds);
        } catch (Exception ignored) {}
    }

    /**
     * A newer alarm took over before this one was answered: leave a
     * visible notice. Own id (kind "replaced"), so cancelling the
     * ringing notification never removes it; double calls collapse.
     */
    public static void postReplacedNotification(Context c, String kind, long id,
                                                String title) {
        ensureChannels(c);
        NotificationManager nm = (NotificationManager)
                c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        boolean countdown = "countdown".equals(kind);
        Intent open = new Intent(c, MainActivity.class);
        open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        if (countdown) open.putExtra("openTab", "timer");
        int nid = notificationId("replaced:" + kind, id);
        PendingIntent pi = PendingIntent.getActivity(c, nid, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        String text = title + " rang, then another alarm took over.";
        Notification n = new Notification.Builder(c,
                        isClockKind(kind) && !isVibrationOn(c)
                                ? CHANNEL_REMINDERS_STILL : CHANNEL_REMINDERS)
                .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                .setContentTitle(countdown ? "Missed countdown" : "Missed alarm")
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setContentIntent(pi)
                .setAutoCancel(true)
                .setCategory(Notification.CATEGORY_REMINDER)
                .build();
        try { nm.notify(nid, n); } catch (Exception ignored) {}
    }

    /** Finished, but flagged missed so the Timer card says so. */
    public static void markCountdownMissed(Context c, long id) {
        try {
            Store store = new Store(c);
            JSONArray cds = store.countdowns();
            for (int i = 0; i < cds.length(); i++) {
                JSONObject cd = cds.optJSONObject(i);
                if (cd == null || cd.optLong("id", -1) != id) continue;
                if (cd.optBoolean("missed", false)) return;
                boolean date = "date".equals(cd.optString("mode", "dur"));
                long ended = Math.max(cd.optLong("endsAt", 0),
                        date ? cd.optLong("targetMillis", 0) : 0);
                cd.put("running", false);
                cd.put("remainingMillis", 0);
                cd.put("missed", true);
                cd.put("missedAt", ended > 0 ? ended : System.currentTimeMillis());
                if (!date) cd.put("endsAt", 0);
                store.saveCountdowns(cds);
                return;
            }
        } catch (Exception ignored) {}
    }

    public static String humanMinutes(int mins) {
        if (mins < 60) return mins + " min";
        if (mins % 1440 == 0) return (mins / 1440) + (mins == 1440 ? " day" : " days");
        if (mins % 60 == 0) return (mins / 60) + (mins == 60 ? " hour" : " hours");
        return (mins / 60) + "h " + (mins % 60) + "m";
    }

    /**
     * Reconcile countdowns that expired while Orbit was dead, powered
     * off, or otherwise unable to ring. Called on app start, after
     * reboot, and when the Timer screen opens:
     *   - expired within MISSED_RING_WINDOW_MS and not already ringing:
     *     ring now through the full delivery chain, labelled honestly
     *     ("Finished 4 min ago"). The countdown stays running until the
     *     user dismisses/snoozes, exactly like an on-time ring.
     *   - expired longer ago: mark missed (missed=true, missedAt=endsAt,
     *     running=false), cancel the stale alarm, and post one "Missed
     *     countdown" notification. The card shows the missed state
     *     instead of pretending it finished normally.
     * Returns true if any countdown JSON changed (caller persists, or
     * pass persist=true to save here). Date countdowns reconcile against
     * their target the same way.
     */
    public static boolean reconcileExpiredCountdowns(Context c, JSONArray cds,
                                                     boolean persist) {
        long now = System.currentTimeMillis();
        boolean changed = false;
        for (int i = 0; i < cds.length(); i++) {
            JSONObject cd = cds.optJSONObject(i);
            if (cd == null) continue;
            boolean date = "date".equals(cd.optString("mode", "dur"));
            // Effective end: a snoozed date countdown ends at its snooze
            // trigger (endsAt), which is past the original target.
            long endsAt = date
                    ? Math.max(cd.optLong("targetMillis", 0),
                            cd.optLong("endsAt", 0))
                    : cd.optLong("endsAt", 0);
            boolean running = cd.optBoolean("running", false);
            // A date countdown counts toward its target even if an old
            // build left running=false; treat a future/past target with
            // no missed/finished marker as armed.
            if (date && !running && endsAt > 0
                    && !cd.optBoolean("missed", false)
                    && cd.optLong("remainingMillis", -1) != 0) {
                running = true;
            }
            int expiry = Countdowns.classifyExpiry(running, endsAt, now);
            if (expiry == Countdowns.EXPIRY_NOT_EXPIRED) continue;
            long id = cd.optLong("id", -1);
            String name = cd.optString("name", "Countdown");
            if (expiry == Countdowns.EXPIRY_RING_LATE) {
                if (AlarmService.isRinging("countdown", id)) continue;
                long lateMs = now - endsAt;
                String body = lateMs >= 90000
                        ? "Finished " + Countdowns.formatClockDuration(lateMs)
                                + " ago"
                        : "Countdown finished";
                deliverRingNow(c, "countdown", id, name, body,
                        AlarmSounds.effective(cd.optString("sound", ""),
                                defaultSound(c)),
                        0,
                        Countdowns.effectiveVibration(
                                cd.optString("vibration", ""),
                                defaultVibration(c)));
            } else { // EXPIRY_MISSED
                if (AlarmService.isRinging("countdown", id)) continue;
                try {
                    cd.put("running", false);
                    cd.put("remainingMillis", 0);
                    cd.put("missed", true);
                    cd.put("missedAt", endsAt);
                    cd.put("endsAt", 0);
                } catch (Exception ignored) {}
                cancelAlarmOnly(c, "countdown", id);
                postMissedNotification(c, id, name, endsAt);
                changed = true;
            }
        }
        if (changed && persist) {
            try { new Store(c).saveCountdowns(cds); } catch (Exception ignored) {}
        }
        return changed;
    }

    /** One honest "you missed this" notification (not a ring). */
    public static void postMissedNotification(Context c, long id, String name,
                                              long missedAtMillis) {
        ensureChannels(c);
        NotificationManager nm = (NotificationManager)
                c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        Intent open = new Intent(c, MainActivity.class);
        open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        open.putExtra("openTab", "timer");
        PendingIntent pi = PendingIntent.getActivity(c,
                notificationId("countdown", id), open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        String when = TimeFmt.time(c, missedAtMillis);
        Notification n = new Notification.Builder(c, isVibrationOn(c)
                        ? CHANNEL_REMINDERS : CHANNEL_REMINDERS_STILL)
                .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                .setContentTitle("Missed countdown")
                .setContentText(name + " finished at " + when
                        + " while Orbit couldn't ring")
                .setStyle(new Notification.BigTextStyle().bigText(
                        name + " finished at " + when
                                + " while Orbit couldn't ring. "
                                + "Open Timer to restart it."))
                .setContentIntent(pi)
                .setAutoCancel(true)
                .setCategory(Notification.CATEGORY_REMINDER)
                .build();
        try { nm.notify(notificationId("countdown", id), n); }
        catch (Exception ignored) {}
    }

    /**
     * Re-arm every future reminder (app start + after reboot + clock
     * changes). Expired countdowns are reconciled first (ring late or
     * missed), so nothing is silently dropped.
     */
    public static void rescheduleAll(Context c) {
        rescheduleAlarms(c);
        try {
            ensureChannels(c);
            Store store = new Store(c);
            JSONObject events = store.events();
            Iterator<String> keys = events.keys();
            while (keys.hasNext()) {
                String dateKey = keys.next();
                JSONArray day = events.optJSONArray(dateKey);
                if (day == null) continue;
                for (int i = 0; i < day.length(); i++) {
                    JSONObject ev = day.optJSONObject(i);
                    if (ev != null && ev.optInt("reminderMin", -1) >= 0) {
                        scheduleEvent(c, ev, dateKey);
                    }
                }
            }
            JSONArray tasks = store.tasks();
            for (int i = 0; i < tasks.length(); i++) {
                JSONObject t = tasks.optJSONObject(i);
                if (t != null) scheduleTask(c, t);
            }
            JSONArray cds = store.countdowns();
            reconcileExpiredCountdowns(c, cds, true);
            long now = System.currentTimeMillis();
            for (int i = 0; i < cds.length(); i++) {
                JSONObject cd = cds.optJSONObject(i);
                if (cd == null) continue;
                boolean date = "date".equals(cd.optString("mode", "dur"));
                long endsAt = date
                        ? Math.max(cd.optLong("targetMillis", 0),
                                cd.optLong("endsAt", 0))
                        : cd.optLong("endsAt", 0);
                boolean armed = cd.optBoolean("running", false)
                        || (date && !cd.optBoolean("missed", false)
                                && cd.optLong("remainingMillis", -1) != 0);
                if (armed && endsAt > now) {
                    scheduleCountdown(c, cd.optLong("id", -1),
                            cd.optString("name", "Countdown"), endsAt,
                            cd.optString("sound", ""),
                            cd.optString("vibration", ""));
                }
            }
            rearmSnoozes(c);
        } catch (Exception ignored) {
            // Never let reminder bookkeeping crash app start.
        }
    }
}
