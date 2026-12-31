package com.ahmed.zenallinone;

import android.app.Activity;
import android.app.NotificationManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.WindowManager;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;


/**
 * Full-screen ringing alarm (Orbit v3): finished countdowns, high-priority
 * tasks and ringing calendar events land here.
 *
 * Shows over the lock screen (setShowWhenLocked / setTurnScreenOn on
 * API 27+, window-flag fallback on API 26). Ringing itself is owned by
 * AlarmService (sound + chosen vibration pattern + wake lock) so it
 * works locked/backgrounded; this activity is the UI and only rings on
 * its own if the service is not ringing this item (fallback path).
 *   Dismiss      — stop, mark countdown finished, close.
 *   Snooze 5/10m — stop, re-arm the same payload, close.
 *   Back         — same as Dismiss (never leaves a silent zombie alarm).
 *   No response for ~2 minutes — auto-snoozes 5 minutes so the alarm
 *   isn't lost, up to {@link #MAX_AUTO_SNOOZES} times; after that it
 *   dismisses itself rather than ringing forever unattended.
 *
 * A second alarm arriving while one rings replaces it via onNewIntent
 * (same kind+id is deduped — the full-screen intent and the receiver's
 * direct start can both deliver the same alarm).
 *
 * Extras (see Reminders.putPayload): kind, id, title, body, level,
 * sound, snoozeCount, vibration.
 */
public class AlarmActivity extends Activity {

    static final long AUTO_STOP_MS = 2 * 60 * 1000L;
    static final int MAX_AUTO_SNOOZES = 3;
    private static final int AUTO_SNOOZE_MINUTES = 5;

    private String kind = "reminder";
    private long id = 0;
    private String title = "Orbit alarm";
    private String body = "";
    private int level = Reminders.LEVEL_RING;
    private String sound = AlarmSounds.DEFAULT_ID;
    private String vibration = Countdowns.VIBRATION_DEFAULT_ID;
    private int snoozeCount = 0;
    /** True when this activity (not AlarmService) owns sound/vibration. */
    private boolean ownRinging = false;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private Runnable autoStop;
    private Runnable pulse;
    private View pulseView;
    private boolean finished = false;
    private BroadcastReceiver stopReceiver;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // Theme-aware palette (light/dark/follow-phone) before any views.
        Theme.apply(this);
        showOverLockScreen();
        readPayload(getIntent());
        registerStopReceiver();
        startRinging();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        String newKind = intent.getStringExtra("kind");
        long newId = intent.getLongExtra("id", 0);
        if (!finished && kind.equals(newKind) && id == newId) {
            return; // same alarm delivered twice (FSI + direct start)
        }
        if (!finished) {
            // Replaced while showing and never answered.
            cancelOwnNotification();
            if ("countdown".equals(kind)) Reminders.markCountdownMissed(this, id);
            if (Reminders.KIND_ALARM.equals(kind)) Reminders.finishAlarm(this, id);
            Reminders.postReplacedNotification(this, kind, id, title);
        }
        stopRinging(); // drop old pulse + auto-stop before rebuilding
        title = "Orbit alarm";
        finished = false;
        readPayload(intent);
        startRinging();
    }

    private void showOverLockScreen() {
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true);
            setTurnScreenOn(true);
        } else {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
                    | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON);
        }
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }

    private void readPayload(Intent intent) {
        if (intent == null) return;
        String k = intent.getStringExtra("kind");
        if (k != null) kind = k;
        id = intent.getLongExtra("id", 0);
        String t = intent.getStringExtra("title");
        if (t != null && !t.isEmpty()) title = t;
        String b = intent.getStringExtra("body");
        body = b != null ? b : "";
        level = Reminders.clampLevel(
                intent.getIntExtra("level", Reminders.LEVEL_RING));
        sound = Reminders.ringSound(this, kind, id,
                intent.getStringExtra("sound"));
        vibration = Reminders.ringVibration(this, kind, id,
                intent.getStringExtra("vibration"));
        snoozeCount = intent.getIntExtra("snoozeCount", 0);
    }

    // ---- Ringing lifecycle ----

    private void startRinging() {
        buildUi();
        if (AlarmService.isRinging(kind, id)) {
            // Service owns sound/vibration/wake-lock/auto-stop and its
            // foreground notification must stay. UI only — no double ring.
            ownRinging = false;
            return;
        }
        // Fallback: service could not start (or foreground finish raced
        // it). Ring here exactly like v3, and drop the fallback
        // notification so its channel sound does not overlap.
        ownRinging = true;
        cancelOwnNotification();
        AlarmSounds.startLoop(this, sound);
        Reminders.startVibration(this, vibration);
        scheduleAutoStop();
    }

    private void stopRinging() {
        // Sound is shared: never cut off whatever the service rings now.
        if (ownRinging && !AlarmService.isAnyRinging()) {
            AlarmSounds.stop();
            Reminders.stopVibration(this);
        }
        ownRinging = false;
        if (autoStop != null) handler.removeCallbacks(autoStop);
        if (pulse != null) handler.removeCallbacks(pulse);
        if (pulseView != null) {
            Motion.cancel(pulseView);
            pulseView.setScaleX(1f);
            pulseView.setScaleY(1f);
            pulseView = null;
        }
    }

    private void scheduleAutoStop() {
        if (autoStop != null) handler.removeCallbacks(autoStop);
        autoStop = () -> {
            if (finished) return;
            if (snoozeCount < MAX_AUTO_SNOOZES) {
                snooze(AUTO_SNOOZE_MINUTES);
            } else {
                dismiss();
            }
        };
        handler.postDelayed(autoStop, AUTO_STOP_MS);
    }

    private void dismiss() {
        if (finished) return;
        finished = true;
        Reminders.stopAlarmService(kind, id);
        stopRinging();
        cancelOwnNotification();
        if ("countdown".equals(kind)) Reminders.markCountdownFinished(this, id);
        if (Reminders.KIND_ALARM.equals(kind)) Reminders.finishAlarm(this, id);
        finish();
    }

    private void snooze(int minutes) {
        if (finished) return;
        finished = true;
        Reminders.stopAlarmService(kind, id);
        stopRinging();
        cancelOwnNotification();
        long trigger = Reminders.scheduleSnooze(this, kind, id, title, body,
                level, sound, minutes, snoozeCount + 1, vibration);
        if ("countdown".equals(kind)) {
            Reminders.markCountdownSnoozed(this, id, trigger);
        }
        finish();
    }

    @Override
    public void onBackPressed() {
        dismiss();
    }

    @Override
    protected void onDestroy() {
        stopRinging();
        if (stopReceiver != null) {
            try { unregisterReceiver(stopReceiver); } catch (Exception ignored) {}
            stopReceiver = null;
        }
        super.onDestroy();
    }

    /** Notification Dismiss/Snooze actions stop this screen via broadcast. */
    private void registerStopReceiver() {
        stopReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context c, Intent intent) {
                String k = intent.getStringExtra("kind");
                long stopId = intent.getLongExtra("id", -1);
                if (kind.equals(k) && id == stopId && !finished) {
                    // The receiver already handled dismiss/snooze
                    // bookkeeping; just stop ringing and close.
                    finished = true;
                    stopRinging();
                    finish();
                }
            }
        };
        IntentFilter filter = new IntentFilter(Reminders.ACTION_STOP_ALARM);
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(stopReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(stopReceiver, filter);
        }
    }

    private void cancelOwnNotification() {
        NotificationManager nm = (NotificationManager)
                getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) {
            try { nm.cancel(Reminders.notificationId(kind, id)); }
            catch (Exception ignored) {}
        }
    }

    // ---- UI ----

    private String kindLabel() {
        if ("countdown".equals(kind)) return "COUNTDOWN FINISHED";
        if ("task".equals(kind)) return "HIGH-PRIORITY TASK";
        if ("event".equals(kind)) return "CALENDAR EVENT";
        return "ALARM";
    }

    private void buildUi() {
        FrameLayout root = new FrameLayout(this);
        root.setBackground(Ui.bgGradient());

        LinearLayout col = Ui.column(this);
        col.setGravity(Gravity.CENTER);
        int pad = Ui.dp(this, 28);
        col.setPadding(pad, pad, pad, pad);

        // Pulsing bell in a glass circle.
        FrameLayout circle = new FrameLayout(this);
        circle.setBackground(Ui.glassTint(this, 999, Ui.TEAL));
        int circleSize = Ui.dp(this, 104);
        LinearLayout.LayoutParams circleLp =
                new LinearLayout.LayoutParams(circleSize, circleSize);
        circleLp.gravity = Gravity.CENTER_HORIZONTAL;
        circleLp.bottomMargin = Ui.dp(this, 26);
        View bell = Icons.make(this, "bell", Ui.TEAL, 52);
        circle.addView(bell, new FrameLayout.LayoutParams(
                Ui.dp(this, 52), Ui.dp(this, 52), Gravity.CENTER));
        col.addView(circle, circleLp);
        startPulse(circle);

        TextView label = Ui.text(this, kindLabel(), 13, Ui.TEAL, true);
        label.setGravity(Gravity.CENTER);
        label.setLetterSpacing(CurrencyScreen.arabic() ? 0f : 0.16f);
        col.addView(label, Ui.matchWrap());

        TextView time = Ui.text(this,
                TimeFmt.time(this, System.currentTimeMillis()),
                17, Ui.MUTED, false);
        time.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams timeLp = Ui.matchWrap();
        timeLp.topMargin = Ui.dp(this, 6);
        col.addView(time, timeLp);

        TextView titleTv = Ui.text(this, title, 34, Ui.TEXT, true);
        titleTv.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams titleLp = Ui.matchWrap();
        titleLp.topMargin = Ui.dp(this, 16);
        col.addView(titleTv, titleLp);

        if (!body.isEmpty()) {
            TextView bodyTv = Ui.text(this, body, 16, Ui.MUTED, false);
            bodyTv.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams bodyLp = Ui.matchWrap();
            bodyLp.topMargin = Ui.dp(this, 8);
            col.addView(bodyTv, bodyLp);
        }

        col.addView(Ui.spacer(this, 40));

        Button dismiss = Ui.button(this, "Dismiss", true);
        dismiss.setTextSize(18);
        dismiss.setSingleLine(false);
        dismiss.setMinHeight(Ui.dp(this, 64));
        dismiss.setLayoutParams(Ui.matchWrap());
        dismiss.setOnClickListener(v -> dismiss());
        col.addView(dismiss);

        col.addView(Ui.spacer(this, 14));

        LinearLayout snoozeRow = Ui.row(this);
        for (int minutes : Countdowns.SNOOZE_MINUTES) {
            final int m = minutes;
            Button snooze = Ui.button(this, "Snooze " + m + "m", false);
            snooze.setTextSize(16);
            snooze.setSingleLine(false);
            snooze.setMinHeight(Ui.dp(this, 56));
            LinearLayout.LayoutParams lp = Ui.weight(1f);
            lp.setMargins(Ui.dp(this, 5), 0, Ui.dp(this, 5), 0);
            snooze.setLayoutParams(lp);
            snooze.setOnClickListener(v -> snooze(m));
            snoozeRow.addView(snooze);
        }
        col.addView(snoozeRow, Ui.matchWrap());

        TextView hint = Ui.text(this, snoozeCount > 0
                ? "Snoozed " + snoozeCount + (snoozeCount == 1 ? " time" : " times")
                : "Rings for 2 minutes, then snoozes itself"
                        + (Countdowns.VIBRATION_OFF.equals(vibration)
                                ? "" : " · vibration: "
                                        + Countdowns.vibrationNameFor(vibration)),
                12.5f, Ui.FAINT, false);
        hint.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams hintLp = Ui.matchWrap();
        hintLp.topMargin = Ui.dp(this, 22);
        col.addView(hint, hintLp);

        // Scrolls when landscape or large font can't fit everything.
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.addView(col, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(scroll, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        setContentView(root);
        // Entrance stagger (bell, label, title, actions rise in);
        // transform/alpha only, buttons stay tappable throughout.
        Motion.stagger(col);
    }

    /**
     * Gentle spring pulse on the bell while ringing. The handler
     * loop is the metronome; each beat is a Motion spring retarget,
     * so beats blend instead of restarting. Stops on dismiss/snooze/
     * destroy via stopRinging() (callbacks removed + Motion.cancel)
     * and self-terminates if finished; reduced motion = still bell.
     */
    private void startPulse(final View v) {
        if (pulse != null) handler.removeCallbacks(pulse);
        pulseView = v;
        if (Motion.reducedMotion(this)) return;
        pulse = new Runnable() {
            private boolean up = true;

            public void run() {
                if (finished || pulseView != v) return;
                float target = up ? 1.07f : 1.0f;
                up = !up;
                Motion.to(v, Float.NaN, Float.NaN, Float.NaN, target,
                        MotionLogic.GENTLE);
                handler.postDelayed(this, 640);
            }
        };
        handler.post(pulse);
    }
}
