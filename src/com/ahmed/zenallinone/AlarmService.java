package com.ahmed.zenallinone;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;

/**
 * Foreground service that actually rings an alarm (Orbit v4).
 *
 * Why this exists: the v3 chain (notification full-screen intent +
 * direct startActivity from the receiver) silently failed when Orbit
 * was backgrounded or the screen was locked — background activity
 * starts are blocked since Android 10, full-screen intents are demoted
 * on Android 14+ without the special-access grant, and the notification
 * itself is dropped when POST_NOTIFICATIONS is denied. Nothing rang.
 *
 * This service is started from the exact-alarm broadcast (alarm-clock
 * receivers are exempt from the background foreground-service-start
 * restriction), immediately goes foreground with a mediaPlayback type,
 * holds a partial wake lock, and loops the chosen sound + vibration
 * pattern itself. It therefore rings audibly in every permission/lock
 * combination. Its ongoing notification carries the full-screen intent
 * to AlarmActivity plus Dismiss/Snooze actions; AlarmActivity is then
 * just the UI and does not double-ring (see isRinging).
 *
 * Lifecycle mirrors the old AlarmActivity behaviour: ring for
 * {@link #AUTO_STOP_MS}, auto-snooze 5 minutes up to
 * {@link #MAX_AUTO_SNOOZES} times, then dismiss. A second alarm
 * replaces the first (marking a replaced countdown finished so its
 * state stays honest). START_REDELIVER_INTENT means a process kill
 * mid-ring re-rings instead of losing the alarm; a normal stop does
 * not redeliver.
 *
 * Manifest (coordinator): service .AlarmService, exported=false,
 * foregroundServiceType="mediaPlayback", stopWithTask="false";
 * permissions FOREGROUND_SERVICE, FOREGROUND_SERVICE_MEDIA_PLAYBACK,
 * WAKE_LOCK.
 */
public class AlarmService extends Service {

    public static final String ACTION_START =
            "com.ahmed.zenallinone.ALARM_SERVICE_START";
    public static final String ACTION_STOP =
            "com.ahmed.zenallinone.ALARM_SERVICE_STOP";

    static final long AUTO_STOP_MS = 2 * 60 * 1000L;
    static final int MAX_AUTO_SNOOZES = 3;
    private static final int AUTO_SNOOZE_MINUTES = 5;

    // Same-process ringing state. The service always runs in Orbit's own
    // process, so AlarmActivity / ReminderReceiver / Reminders can ask
    // directly instead of binding. "Pending" is set synchronously by
    // Reminders.startAlarmService before the async service start, closing
    // the race with an AlarmActivity launched in the same instant.
    private static volatile String pendingKind;
    private static volatile long pendingId;
    private static volatile long pendingToken;
    private static volatile long cancelledToken;
    private static volatile String ringingKind;
    private static volatile long ringingId;
    private static volatile AlarmService instance;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private Runnable autoStop;
    private PowerManager.WakeLock wakeLock;

    private String kind = "reminder";
    private long id = 0;
    private String title = "Orbit alarm";
    private String body = "";
    private String sound = AlarmSounds.DEFAULT_ID;
    private String vibration = Countdowns.VIBRATION_DEFAULT_ID;
    private int snoozeCount = 0;
    private boolean ringing = false;

    // ---- Same-process state queries / control ----

    static void markPending(String kind, long id, long token) {
        pendingKind = kind;
        pendingId = id;
        pendingToken = token;
    }

    static void clearPending(String kind, long id) {
        if (kind != null && kind.equals(pendingKind) && id == pendingId) {
            pendingKind = null;
        }
    }

    /** True while this exact item is ringing (or its start is in flight). */
    public static boolean isRinging(String kind, long id) {
        if (kind == null) return false;
        return (kind.equals(ringingKind) && id == ringingId)
                || (kind.equals(pendingKind) && id == pendingId);
    }

    public static boolean isAnyRinging() {
        return ringingKind != null || pendingKind != null;
    }

    /**
     * Stop ringing this exact item, if it is the one ringing. Called by
     * notification Dismiss/Snooze (via ReminderReceiver), AlarmActivity
     * buttons, and Reminders.cancel. Bookkeeping (mark finished /
     * schedule snooze) is the caller's job, exactly once.
     */
    public static boolean requestStop(String kind, long id) {
        AlarmService s = instance;
        if (s != null && s.ringing && kind != null
                && kind.equals(s.kind) && id == s.id) {
            s.stopRingingAndSelf();
            return true;
        }
        if (isRinging(kind, id)) {
            // Start still in flight: tombstone its token so
            // onStartCommand drops that exact start instead of ringing
            // a zombie alarm after the user already dismissed it. A
            // later legitimate ring carries a different token.
            cancelledToken = pendingToken;
            clearPending(kind, id);
            if (s != null && s.ringing) s.stopRingingAndSelf();
            return true;
        }
        return false;
    }

    // ---- Service lifecycle ----

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        instance = this;
        if (intent == null) {
            // Redelivery normally carries the intent; a null one has no
            // payload to ring, so don't linger as an empty foreground svc.
            stopSelf();
            return START_NOT_STICKY;
        }
        if (ACTION_STOP.equals(intent.getAction())) {
            String k = intent.getStringExtra("kind");
            long stopId = intent.getLongExtra("id", -1);
            if (ringing && kind.equals(k) && id == stopId) {
                stopRingingAndSelf();
            }
            return START_NOT_STICKY;
        }

        long token = intent.getLongExtra("ringToken", 0);
        if (token != 0 && token == cancelledToken) {
            cancelledToken = 0;
            if (!ringing) stopSelf();
            return START_NOT_STICKY;
        }
        String newKind = intent.getStringExtra("kind");
        if (newKind == null) newKind = "reminder";
        long newId = intent.getLongExtra("id", 0);
        if (ringing && kind.equals(newKind) && id == newId) {
            // Same alarm delivered twice (receiver + ring-late reconcile,
            // redelivery after kill handled below by ringing=false).
            // Keep ringing; just refresh the foreground notification.
            goForeground();
            return START_REDELIVER_INTENT;
        }
        if (ringing) {
            // Replaced by a newer alarm: drop the old foreground
            // notification, and mark a replaced countdown finished
            // rather than leaving it "running" in the past to be
            // reconciled as missed.
            NotificationManager nm = (NotificationManager)
                    getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) {
                try { nm.cancel(Reminders.notificationId(kind, id)); }
                catch (Exception ignored) {}
            }
            if ("countdown".equals(kind)) {
                Reminders.markCountdownMissed(this, id);
            }
            if (Reminders.KIND_ALARM.equals(kind)) Reminders.finishAlarm(this, id);
            Reminders.postReplacedNotification(this, kind, id, title);
        }

        kind = newKind;
        id = newId;
        String t = intent.getStringExtra("title");
        title = (t != null && !t.isEmpty()) ? t : "Orbit alarm";
        String b = intent.getStringExtra("body");
        body = b != null ? b : "";
        sound = Reminders.ringSound(this, kind, id,
                intent.getStringExtra("sound"));
        vibration = Reminders.ringVibration(this, kind, id,
                intent.getStringExtra("vibration"));
        snoozeCount = intent.getIntExtra("snoozeCount", 0);
        ringing = true;
        ringingKind = kind;
        ringingId = id;
        clearPending(kind, id);

        // Foreground first (must happen within ~5s of startForegroundService),
        // then wake lock, sound, vibration.
        goForeground();
        acquireWakeLock();
        AlarmSounds.startLoop(this, sound);
        Reminders.startVibration(this, vibration);
        scheduleAutoStop();
        return START_REDELIVER_INTENT;
    }

    private void goForeground() {
        Reminders.ensureChannels(this);
        Notification n = Reminders.buildRingNotification(this, kind, id,
                title, body, sound, snoozeCount, vibration,
                Reminders.CHANNEL_RING);
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(Reminders.notificationId(kind, id), n,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
            } else {
                startForeground(Reminders.notificationId(kind, id), n);
            }
        } catch (Exception e) {
            // Foreground promotion refused (rare OEM/permission edge):
            // still post the notification and keep ringing from the
            // service body for as long as the process lives.
            NotificationManager nm = (NotificationManager)
                    getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) {
                try { nm.notify(Reminders.notificationId(kind, id), n); }
                catch (Exception ignored) {}
            }
        }
    }

    private void acquireWakeLock() {
        try {
            PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
            if (pm == null) return;
            if (wakeLock == null) {
                wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,
                        "Orbit:AlarmRinging");
                wakeLock.setReferenceCounted(false);
            }
            // Bounded: auto-stop fires well before this; the timeout is
            // only a safety net so a bug can never drain the battery.
            wakeLock.acquire(AUTO_STOP_MS + 60 * 1000L);
        } catch (Exception ignored) {}
    }

    private void releaseWakeLock() {
        try {
            if (wakeLock != null && wakeLock.isHeld()) wakeLock.release();
        } catch (Exception ignored) {}
    }

    private void scheduleAutoStop() {
        if (autoStop != null) handler.removeCallbacks(autoStop);
        autoStop = () -> {
            if (!ringing) return;
            if (snoozeCount < MAX_AUTO_SNOOZES) {
                long trigger = Reminders.scheduleSnooze(this, kind, id, title,
                        body, Reminders.LEVEL_RING, sound,
                        AUTO_SNOOZE_MINUTES, snoozeCount + 1, vibration);
                if ("countdown".equals(kind)) {
                    Reminders.markCountdownSnoozed(this, id, trigger);
                }
            } else {
                if ("countdown".equals(kind)) {
                    Reminders.markCountdownFinished(this, id);
                }
                if (Reminders.KIND_ALARM.equals(kind)) {
                    Reminders.finishAlarm(this, id);
                }
            }
            stopActivityUi();
            stopRingingAndSelf();
        };
        handler.postDelayed(autoStop, AUTO_STOP_MS);
    }

    /** Tell a showing AlarmActivity for this item to close. */
    private void stopActivityUi() {
        Intent stop = new Intent(Reminders.ACTION_STOP_ALARM);
        stop.setPackage(getPackageName());
        stop.putExtra("kind", kind);
        stop.putExtra("id", id);
        try { sendBroadcast(stop); } catch (Exception ignored) {}
    }

    private void stopRingingAndSelf() {
        ringing = false;
        if (kind.equals(ringingKind) && id == ringingId) {
            ringingKind = null;
        }
        clearPending(kind, id);
        if (autoStop != null) handler.removeCallbacks(autoStop);
        AlarmSounds.stop();
        Reminders.stopVibration(this);
        releaseWakeLock();
        try { stopForeground(STOP_FOREGROUND_REMOVE); }
        catch (Exception ignored) {}
        NotificationManager nm = (NotificationManager)
                getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) {
            try { nm.cancel(Reminders.notificationId(kind, id)); }
            catch (Exception ignored) {}
        }
        stopSelf();
    }

    @Override
    public void onDestroy() {
        if (ringing) {
            // Killed while ringing: silence everything we own. The
            // countdown stays "running" in the past, so reopen/boot
            // reconciliation rings it late or marks it missed honestly.
            ringing = false;
            if (kind.equals(ringingKind) && id == ringingId) {
                ringingKind = null;
            }
            if (autoStop != null) handler.removeCallbacks(autoStop);
            AlarmSounds.stop();
            Reminders.stopVibration(this);
            releaseWakeLock();
        }
        if (instance == this) instance = null;
        super.onDestroy();
    }

    @Override
    public void onTaskRemoved(Intent rootIntent) {
        // Swiping Orbit out of recents must not silence a ringing alarm.
        super.onTaskRemoved(rootIntent);
    }
}
