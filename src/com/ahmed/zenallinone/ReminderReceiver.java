package com.ahmed.zenallinone;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.PowerManager;

/**
 * Delivers fired reminders by level, handles notification
 * Dismiss/Snooze actions, and re-arms everything after reboot / clock
 * changes / app update.
 *
 *   RING   — the full v4 delivery chain (Reminders.deliverRingNow):
 *            foreground AlarmService rings sound + vibration under a
 *            wake lock (audible locked/backgrounded even with
 *            notifications or full-screen access denied), its ongoing
 *            notification carries the full-screen intent to
 *            AlarmActivity, and a direct activity start covers the
 *            foreground case. If the service start is refused, a
 *            sounding fallback notification is posted instead.
 *   SOUND  — "reminders" channel notification (sound + vibration from
 *            the channel), Snooze 10m action, tap opens Orbit.
 *   SILENT — "silent" channel notification (low importance, no sound),
 *            Snooze 10m action, tap opens Orbit.
 *
 * The receiver holds a short partial wake lock while delivering so the
 * CPU cannot sleep between the alarm broadcast and the service/activity
 * taking over. Manifest: exported=false (system broadcasts such as
 * BOOT_COMPLETED are still delivered; other apps cannot spoof a ring),
 * intent filters for BOOT_COMPLETED / QUICKBOOT_POWERON / TIME_SET /
 * TIMEZONE_CHANGED / MY_PACKAGE_REPLACED.
 */
public class ReminderReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context c, Intent intent) {
        if (intent == null) return;
        String action = intent.getAction();
        if (Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)) {
            Widgets.keepExistingComboTabs(c);
        }
        PowerManager.WakeLock wl = acquireWakeLock(c);
        try {
            handle(c, intent, action);
            Widgets.refreshToday(c); // the next alarm may have moved
        } finally {
            if (wl != null) {
                try { if (wl.isHeld()) wl.release(); } catch (Exception ignored) {}
            }
        }
    }

    /**
     * Short partial wake lock for delivery. The alarm broadcast wakes
     * the CPU, but without this the device can sleep again before the
     * foreground service / activity start completes. Bounded by timeout
     * as a safety net; released as soon as delivery returns (the
     * service then holds its own lock while ringing).
     */
    private PowerManager.WakeLock acquireWakeLock(Context c) {
        try {
            PowerManager pm = (PowerManager)
                    c.getSystemService(Context.POWER_SERVICE);
            if (pm == null) return null;
            PowerManager.WakeLock wl = pm.newWakeLock(
                    PowerManager.PARTIAL_WAKE_LOCK, "Orbit:ReminderDelivery");
            wl.setReferenceCounted(false);
            wl.acquire(30 * 1000L);
            return wl;
        } catch (Exception e) {
            return null;
        }
    }

    private void handle(Context c, Intent intent, String action) {
        if (Intent.ACTION_BOOT_COMPLETED.equals(action)
                || "android.intent.action.QUICKBOOT_POWERON".equals(action)
                || Intent.ACTION_TIME_CHANGED.equals(action)
                || Intent.ACTION_TIMEZONE_CHANGED.equals(action)
                || Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)
                || "android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED"
                        .equals(action)) {
            // Re-arm everything future; countdowns that expired while
            // off/dead ring late or are marked missed, never dropped.
            Reminders.rescheduleAll(c);
            Widgets.refreshAll(c); // times/dates shown on widgets moved
            return;
        }

        String kind = intent.getStringExtra("kind");
        if (kind == null) kind = "reminder";
        long id = intent.getLongExtra("id", 0);
        String title = intent.getStringExtra("title");
        String body = intent.getStringExtra("body");
        int level = Reminders.clampLevel(intent.getIntExtra("level",
                Reminders.defaultLevelForKind(kind)));
        String sound = AlarmSounds.resolve(intent.getStringExtra("sound"));
        String vibration = Countdowns.effectiveVibration(
                intent.getStringExtra("vibration"),
                Reminders.defaultVibration(c));
        int snoozeCount = intent.getIntExtra("snoozeCount", 0);
        if (title == null) title = "Orbit reminder";
        if (body == null) body = "";

        if (Reminders.ACTION_DISMISS.equals(action)) {
            Reminders.clearSnooze(c, kind, id);
            Reminders.stopAlarmService(kind, id);
            cancelNotification(c, kind, id);
            stopRingingActivity(c, kind, id);
            if ("countdown".equals(kind)) Reminders.markCountdownFinished(c, id);
            if (Reminders.KIND_ALARM.equals(kind)) Reminders.finishAlarm(c, id);
            return;
        }
        if (Reminders.ACTION_SNOOZE.equals(action)) {
            int minutes = Countdowns.clampSnoozeMinutes(
                    intent.getIntExtra("snoozeMinutes", 10));
            Reminders.stopAlarmService(kind, id);
            cancelNotification(c, kind, id);
            stopRingingActivity(c, kind, id);
            long trigger = Reminders.scheduleSnooze(c, kind, id, title, body,
                    level, sound, minutes, snoozeCount + 1, vibration);
            if ("countdown".equals(kind)) {
                Reminders.markCountdownSnoozed(c, id, trigger);
            }
            return;
        }
        if (!Reminders.ACTION_FIRE.equals(action)) return;
        if (intent.getBooleanExtra(Reminders.EXTRA_SCHEDULED, false)
                && !Reminders.alarmFired(c, id)) {
            return;
        }
        Reminders.clearSnooze(c, kind, id);

        Reminders.ensureChannels(c);
        if (level == Reminders.LEVEL_RING) {
            // Foreground service first (rings no matter what), its
            // full-screen notification, direct start for foreground.
            Reminders.deliverRingNow(c, kind, id, title, body, sound,
                    snoozeCount, vibration);
        } else {
            deliverNotification(c, kind, id, title, body, level, sound,
                    snoozeCount, vibration);
        }
    }

    // ---- SOUND / SILENT delivery ----

    private void deliverNotification(Context c, String kind, long id, String title,
                                     String body, int level, String sound,
                                     int snoozeCount, String vibration) {
        Intent open = new Intent(c, MainActivity.class);
        open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent contentPi = PendingIntent.getActivity(c,
                Reminders.notificationId(kind, id), open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Notification.Builder b = new Notification.Builder(
                c, Reminders.channelForLevel(level))
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(new Notification.BigTextStyle().bigText(body))
                .setContentIntent(contentPi)
                .setAutoCancel(true)
                .setCategory(Notification.CATEGORY_REMINDER)
                .addAction(Reminders.notificationAction(c, kind, id, title, body,
                        level, sound, snoozeCount, vibration,
                        Reminders.ACTION_SNOOZE, 10, "Snooze 10m"))
                .addAction(Reminders.notificationAction(c, kind, id, title, body,
                        level, sound, snoozeCount, vibration,
                        Reminders.ACTION_DISMISS, 0, "Dismiss"));
        post(c, kind, id, b.build());
        // Sound/vibration come from the channel; silent level stays quiet.
    }

    // ---- Helpers ----

    private void post(Context c, String kind, long id, Notification n) {
        NotificationManager nm = (NotificationManager)
                c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        // Without POST_NOTIFICATIONS (API 33+) this is a silent no-op.
        // RING delivery does not depend on it (the service rings anyway);
        // SOUND/SILENT reminders genuinely need the permission, which is
        // why the Timer screen surfaces it in Alarm reliability.
        try { nm.notify(Reminders.notificationId(kind, id), n); }
        catch (Exception ignored) {}
    }

    private void cancelNotification(Context c, String kind, long id) {
        NotificationManager nm = (NotificationManager)
                c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) {
            try { nm.cancel(Reminders.notificationId(kind, id)); }
            catch (Exception ignored) {}
        }
    }

    /** Tell a ringing AlarmActivity for this item to stop and close. */
    private void stopRingingActivity(Context c, String kind, long id) {
        Intent stop = new Intent(Reminders.ACTION_STOP_ALARM);
        stop.setPackage(c.getPackageName());
        stop.putExtra("kind", kind);
        stop.putExtra("id", id);
        try { c.sendBroadcast(stop); } catch (Exception ignored) {}
    }
}
