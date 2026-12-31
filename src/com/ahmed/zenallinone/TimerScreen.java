// Orbit · Ahmed Radi
package com.ahmed.zenallinone;

import android.app.Dialog;
import android.content.Intent;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.InputType;
import android.view.Choreographer;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Timer & Clock v4: live clock, millisecond stopwatch with laps, and
 * multiple persisted countdowns (duration or target date/time) that
 * RING like an alarm when they finish — foreground AlarmService +
 * full-screen AlarmActivity with the countdown's chosen sound and
 * vibration pattern, foreground, backgrounded, or screen locked.
 * Countdown JSON: {id,name,mode:"dur"|"date",durMillis,targetMillis,
 * remainingMillis,running,endsAt,sound,vibration,missed,missedAt}.
 * "sound" is a built-in AlarmSounds id or a persisted custom
 * content:// URI; "vibration" is a Countdowns pattern id; ""/missing
 * means the user's default (Store "default_alarm_sound" /
 * "default_vibration_pattern"), so pre-v4 countdowns work unchanged.
 * "missed"/"missedAt" mark a countdown that expired while Orbit could
 * not ring (see Reminders.reconcileExpiredCountdowns). Duration
 * countdowns persist endsAt (wall clock) so they survive leaving the
 * screen and app restarts; the ringing alarm is armed via Reminders.
 *
 * Font-scale: chip rows scroll (Ui.scrollRow) with single-line chips,
 * action buttons stack at large font, big mono readouts auto-size —
 * nothing crushes or wraps letter-by-letter.
 */
public final class TimerScreen {
    private TimerScreen() {}

    // Stopwatch state (survives navigation within the app session).
    private static boolean swRunning = false;
    private static long swAccumulated = 0;
    private static long swStartedAt = 0;
    private static final List<Long> laps = new ArrayList<>(); // lap totals, oldest first

    /** Live views for one countdown card, updated by the tick loop. */
    private static final class Holder {
        JSONObject cd;
        LinearLayout card;
        TextView remainingTv;
        TextView subTv;
        Button toggleBtn;
        Button resetBtn;
        View progressFill;      // duration mode only, else null
        boolean wasRunning;     // for finish-transition detection
        // Smooth-progress state (see smoothProgress): displayed
        // fraction lerps toward the predicted target each frame.
        float dispFrac = -1f, tgtFrac, tgtRatePerMs;
        long tgtAtMs, lastFrameMs;
        boolean progressAnimating;
        Choreographer.FrameCallback progressFrame;
    }

    /** Everything the countdown list needs, shared by tick + actions. */
    private static final class CdUi {
        JSONArray cds;
        LinearLayout listBox;
        View emptyTv;
        final List<Holder> holders = new ArrayList<>();
    }

    /** Opens the Clock tool on Countdown (timer links, tour, widgets). */
    public static Runnable build(final MainActivity a, LinearLayout root) {
        return ClockScreen.build(a, root, ClockScreen.COUNTDOWN);
    }

    /** The Stopwatch tab: animated dial, controls and laps. */
    static Runnable buildStopwatch(final MainActivity a, LinearLayout root) {
        final boolean ar = CurrencyScreen.arabic();
        final StopwatchView dial = new StopwatchView(a, new StopwatchView.Source() {
            public long elapsed() { return swElapsed(); }
            public boolean running() { return swRunning; }
            public long lapAt(int i) { return laps.get(i); }
            public int lapCount() { return laps.size(); }
        }, ar, Motion.reducedMotion(a));

        final LinearLayout lapsCard = Ui.card(a);
        final LinearLayout lapsBox = Ui.column(a);
        lapsBox.setLayoutDirection(ar
                ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        lapsCard.addView(lapsBox, Ui.matchWrap());
        fillLaps(a, lapsCard, lapsBox);

        final Button swToggle = Ui.button(a, swToggleLabel(ar), true);
        swToggle.setOnClickListener(v -> {
            if (swRunning) {
                swAccumulated = swElapsed();
                swRunning = false;
            } else {
                swStartedAt = SystemClock.elapsedRealtime();
                swRunning = true;
            }
            swToggle.setText(swToggleLabel(ar));
            Motion.pop(swToggle, 0.95f);
            Motion.tick(swToggle);
            Motion.pop(dial, 0.97f);
            dial.invalidate();
        });

        Button lapBtn = Ui.button(a, ar ? "لفة" : "Lap", false);
        lapBtn.setOnClickListener(v -> {
            long elapsed = swElapsed();
            if (elapsed <= 0) {
                a.toast(ar ? "ابدأ ساعة الإيقاف أولًا"
                        : "Start the stopwatch first");
                return;
            }
            laps.add(elapsed);
            fillLaps(a, lapsCard, lapsBox);
            // Divider, header, then the newest lap.
            Motion.enter(lapsBox.getChildAt(2), 0);
            dial.invalidate();
        });

        Button swReset = Ui.button(a, ar ? "تصفير" : "Reset", false);
        swReset.setOnClickListener(v -> {
            swRunning = false;
            swAccumulated = 0;
            laps.clear();
            swToggle.setText(swToggleLabel(ar));
            fillLaps(a, lapsCard, lapsBox);
            dial.invalidate();
        });

        final LinearLayout side = Ui.column(a);
        side.addView(actionRow(a, swToggle, lapBtn, swReset), Ui.matchWrap());
        LinearLayout.LayoutParams cardLp = Ui.matchWrap();
        cardLp.topMargin = Ui.dp(a, 14);
        cardLp.bottomMargin = Ui.dp(a, 14);
        side.addView(lapsCard, cardLp);

        final LinearLayout body = Ui.column(a);
        body.setClipChildren(false);
        body.addView(dial);
        body.addView(side);
        root.addView(body, Ui.matchWrap());
        arrangeStopwatch(a, body, dial, side, 0);
        // Rotation doesn't rebuild screens, so re-flow on width change.
        body.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (r - l != or - ol) {
                v.post(() -> arrangeStopwatch(a, body, dial, side, r - l));
            }
        });
        // The dial stops asking for frames once it is off screen.
        return () -> { };
    }

    /** Dial above the controls; side by side when wide (landscape). */
    private static void arrangeStopwatch(MainActivity a, LinearLayout body,
                                         View dial, View side, int widthPx) {
        boolean wide = widthPx >= Ui.dp(a, Ui.largeFont(a) ? 720 : 600);
        body.setOrientation(wide ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        LinearLayout.LayoutParams dlp = wide ? Ui.weight(1f) : Ui.matchWrap();
        LinearLayout.LayoutParams slp = wide ? Ui.weight(1f) : Ui.matchWrap();
        if (wide) slp.setMarginStart(Ui.dp(a, 16));
        else dlp.bottomMargin = Ui.dp(a, 14);
        dial.setLayoutParams(dlp);
        side.setLayoutParams(slp);
    }

    /** The Countdown tab: permission alert and the countdown list. */
    static Runnable buildCountdowns(final MainActivity a, LinearLayout root) {
        final CdUi ui = new CdUi();
        ui.cds = a.store.countdowns();
        normalize(a, ui.cds);

        final View alert = permissionAlert(a);
        root.addView(alert);
        Button addBtn = Ui.button(a, SettingsScreen.t("+  New countdown", "+  عدّ تنازلي جديد"), true);
        addBtn.setLayoutParams(Ui.matchWrap());
        addBtn.setOnClickListener(v -> showEditor(a, ui, null));
        root.addView(addBtn);
        Tour.mark(addBtn, "timer.add");
        root.addView(Ui.spacer(a, 14));

        ui.listBox = Ui.column(a);
        ui.listBox.setLayoutParams(Ui.matchWrap());
        root.addView(ui.listBox);
        long now = System.currentTimeMillis();
        for (int i = 0; i < ui.cds.length(); i++) {
            JSONObject cd = ui.cds.optJSONObject(i);
            if (cd != null) ui.listBox.addView(countdownCard(a, ui, cd, now));
        }
        refreshEmpty(a, ui);

        final Handler handler = new Handler(Looper.getMainLooper());
        final Runnable tick = new Runnable() {
            private int ticks;
            public void run() {
                // Once a second: covers split-screen, where focus stays away.
                if (++ticks % 4 == 0) updateAlert(a, alert);
                tickCountdowns(a, ui, System.currentTimeMillis());
                handler.postDelayed(this, 250);
            }
        };
        handler.post(tick);
        return () -> {
            handler.removeCallbacks(tick);
            AlarmSounds.stopPreview();
        };
    }

    /** Default alarm sound picker, opened from the Clock top section. */
    static void pickDefaultSound(MainActivity a) {
        showSoundSelector(a, null, null);
    }

    /** Default vibration picker, opened from the Clock top section. */
    static void pickDefaultVibration(MainActivity a) {
        showVibrationSelector(a, null, null);
    }

    // ---- Stopwatch helpers ----

    private static long swElapsed() {
        return swAccumulated + (swRunning
                ? SystemClock.elapsedRealtime() - swStartedAt : 0);
    }

    private static String swToggleLabel(boolean ar) {
        if (swRunning) return ar ? "إيقاف مؤقت" : "Pause";
        if (swAccumulated > 0) return ar ? "استئناف" : "Resume";
        return ar ? "بدء" : "Start";
    }

    private static void fillLaps(MainActivity a, View card, LinearLayout box) {
        box.removeAllViews();
        card.setVisibility(laps.isEmpty() ? View.GONE : View.VISIBLE);
        if (laps.isEmpty()) return;
        boolean ar = CurrencyScreen.arabic();
        box.addView(Ui.divider(a));
        box.addView(lapRow(a, ar ? "اللفة" : "LAP", ar ? "زمن اللفة" : "LAP TIME",
                ar ? "الإجمالي" : "TOTAL", Ui.FAINT, true));

        long fastest = Long.MAX_VALUE, slowest = Long.MIN_VALUE;
        for (int i = 0; i < laps.size(); i++) {
            long delta = laps.get(i) - (i == 0 ? 0 : laps.get(i - 1));
            fastest = Math.min(fastest, delta);
            slowest = Math.max(slowest, delta);
        }
        for (int i = laps.size() - 1; i >= 0; i--) {
            long total = laps.get(i);
            long delta = total - (i == 0 ? 0 : laps.get(i - 1));
            int color = Ui.TEXT;
            if (laps.size() >= 2 && delta == fastest) color = Ui.GREEN;
            else if (laps.size() >= 2 && delta == slowest) color = Ui.RED;
            box.addView(lapRow(a, (ar ? "اللفة " : "Lap ") + (i + 1),
                    Countdowns.formatStopwatch(delta),
                    Countdowns.formatStopwatch(total), color, false));
        }
    }

    private static LinearLayout lapRow(MainActivity a, String lap, String delta,
                                       String total, int color, boolean header) {
        LinearLayout row = Ui.row(a);
        row.setPadding(0, Ui.dp(a, 4), 0, Ui.dp(a, 4));
        TextView lapTv = Ui.text(a, lap, header ? 11 : 14,
                header ? Ui.FAINT : Ui.MUTED, header);
        row.addView(lapTv, Ui.weight(1f));
        TextView deltaTv = Ui.text(a, delta, header ? 11 : 14, color, header);
        deltaTv.setTypeface(Typeface.MONOSPACE, header ? Typeface.BOLD : Typeface.NORMAL);
        deltaTv.setGravity(Gravity.END);
        row.addView(deltaTv, Ui.weight(1.4f));
        TextView totalTv = Ui.text(a, total, header ? 11 : 14,
                header ? Ui.FAINT : Ui.MUTED, header);
        totalTv.setTypeface(Typeface.MONOSPACE, header ? Typeface.BOLD : Typeface.NORMAL);
        totalTv.setGravity(Gravity.END);
        row.addView(totalTv, Ui.weight(1.4f));
        return row;
    }

    // ---- Shared widgets ----

    static TextView mono(MainActivity a, String s, float sizeSp, int color) {
        TextView t = Ui.text(a, s, sizeSp, color, true);
        t.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        // Tabular numerals: digit width never changes, so the
        // stopwatch/countdown readout cannot jitter sideways.
        t.setFontFeatureSettings("tnum");
        t.setGravity(Gravity.CENTER);
        // One line, auto-shrinking at large font scales / long values
        // ("1d 02:03:04") instead of wrapping or overflowing the card.
        Ui.singleLine(t);
        t.setEllipsize(null); // autosize must shrink, not ellipsize
        t.setAutoSizeTextTypeUniformWithConfiguration(
                16, Math.max(17, (int) sizeSp), 2,
                android.util.TypedValue.COMPLEX_UNIT_SP);
        return t;
    }

    // ---- Alarm permission alert ----
    // The full checklist lives in Settings. Countdown only shows a
    // one-line alert while a permission is missing.

    /** Grant bits, in card order. Pure mask math lives in {@link Pure}. */
    private static final int REL_NOTIFICATIONS = 1;
    private static final int REL_FULL_SCREEN = 2;
    private static final int REL_EXACT = 4;
    private static final int REL_BATTERY = 8;

    /** The on-screen alert, if any (weak: never leaks it). */
    private static WeakReference<View> currentAlert;

    /** Re-check now; MainActivity calls this on resume and focus. */
    public static void refreshReliabilityStatus() {
        View alert = currentAlert == null ? null : currentAlert.get();
        if (alert != null) updateAlert((MainActivity) alert.getContext(), alert);
    }

    private static void updateAlert(MainActivity a, View alert) {
        android.app.NotificationManager nm = (android.app.NotificationManager)
                a.getSystemService(android.content.Context.NOTIFICATION_SERVICE);
        // Same tests as the Settings rows, so the two never disagree.
        int mask = Pure.mask(
                Reminders.notificationsAllowed(a)
                        && nm != null && nm.areNotificationsEnabled(),
                Reminders.canUseFullScreenIntent(a),
                Reminders.canScheduleExactAlarms(a),
                Reminders.isIgnoringBatteryOptimizations(a));
        int visibility = Pure.allGranted(mask) ? View.GONE : View.VISIBLE;
        if (alert.getVisibility() != visibility) alert.setVisibility(visibility);
    }

    private static View permissionAlert(final MainActivity a) {
        boolean ar = CurrencyScreen.arabic();
        LinearLayout row = Ui.row(a);
        row.setLayoutDirection(ar
                ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        row.setBackground(Ui.glassTint(a, 18, Ui.AMBER));
        Ui.tile(row);
        int side = Ui.dp(a, 14);
        row.setPadding(side, Ui.dp(a, 10), side, Ui.dp(a, 10));
        row.setMinimumHeight(Ui.dp(a, 48));
        row.addView(Icons.make(a, "bell", Ui.AMBER, 18));
        String text = ar ? "إذن للمنبّه غير مفعّل" : "An alarm permission is off";
        TextView label = Ui.text(a, text, 14, Ui.TEXT, true);
        label.setPaddingRelative(Ui.dp(a, 10), 0, Ui.dp(a, 10), 0);
        row.addView(label, Ui.weight(1f));
        row.addView(Ui.text(a, ar ? "إصلاح" : "Fix", 14, Ui.AMBER, true));
        row.setClickable(true);
        row.setFocusable(true);
        row.setContentDescription(text + (ar
                ? "، افتح إعدادات المنبّه" : ", open alarm settings"));
        row.setOnClickListener(v -> {
            SettingsScreen.showAlarmSettings();
            a.goTab("settings");
        });
        Ui.pressFeedback(row);
        LinearLayout.LayoutParams lp = Ui.matchWrap();
        lp.bottomMargin = Ui.dp(a, 10);
        row.setLayoutParams(lp);
        updateAlert(a, row);
        currentAlert = new WeakReference<>(row);
        return row;
    }

    /** Pure grant-mask math (JVM-testable, see WidgetV41Test). */
    public static final class Pure {
        private Pure() {}

        public static int mask(boolean notifications, boolean fullScreen,
                               boolean exact, boolean battery) {
            return (notifications ? REL_NOTIFICATIONS : 0)
                    | (fullScreen ? REL_FULL_SCREEN : 0)
                    | (exact ? REL_EXACT : 0)
                    | (battery ? REL_BATTERY : 0);
        }

        public static int grantedCount(int mask) {
            return Integer.bitCount(mask & 0xF);
        }

        /** Bits granted now that weren't before; first read pops nothing. */
        public static int newlyGranted(int prevMask, int mask) {
            if (prevMask < 0) return 0;
            return mask & ~prevMask & 0xF;
        }

        public static boolean allGranted(int mask) {
            return (mask & 0xF) == 0xF;
        }
    }

    private static LinearLayout.LayoutParams btnLp(MainActivity a) {
        // Wrap height (Ui.button sets a min height): at large font the
        // button grows instead of clipping its label.
        LinearLayout.LayoutParams lp = Ui.weight(1f);
        lp.setMargins(Ui.dp(a, 4), Ui.dp(a, 2), Ui.dp(a, 4), Ui.dp(a, 2));
        return lp;
    }

    /**
     * Action-button row that stacks vertically at large font scale, so
     * labels keep their full scaled size instead of ellipsizing.
     */
    private static LinearLayout actionRow(MainActivity a, Button... buttons) {
        if (Ui.largeFont(a)) {
            LinearLayout col = Ui.column(a);
            for (Button b : buttons) {
                LinearLayout.LayoutParams lp = Ui.matchWrap();
                lp.setMargins(0, Ui.dp(a, 3), 0, Ui.dp(a, 3));
                b.setLayoutParams(lp);
                col.addView(b);
            }
            return col;
        }
        LinearLayout row = Ui.row(a);
        for (Button b : buttons) {
            b.setLayoutParams(btnLp(a));
            row.addView(b);
        }
        return row;
    }

    // ---- Countdown state ----

    private static boolean isDate(JSONObject cd) {
        return "date".equals(cd.optString("mode", "dur"));
    }

    /** Effective end: snoozed date countdowns end at their snooze trigger. */
    private static long effectiveEnd(JSONObject cd) {
        if (isDate(cd)) {
            return Math.max(cd.optLong("targetMillis", 0),
                    cd.optLong("endsAt", 0));
        }
        return cd.optLong("endsAt", 0);
    }

    private static boolean isMissed(JSONObject cd) {
        return cd.optBoolean("missed", false);
    }

    private static long remainingOf(JSONObject cd, long now) {
        if (isDate(cd)) return effectiveEnd(cd) - now;
        if (cd.optBoolean("running", false)) return cd.optLong("endsAt", 0) - now;
        return cd.optLong("remainingMillis", 0);
    }

    private static boolean isFinished(JSONObject cd, long now) {
        if (isMissed(cd)) return true;
        if (isDate(cd)) {
            return effectiveEnd(cd) <= now
                    && (cd.optBoolean("running", false)
                            || cd.optLong("remainingMillis", -1) == 0);
        }
        return !cd.optBoolean("running", false)
                && cd.optLong("remainingMillis", 0) <= 0
                && cd.optLong("durMillis", 0) > 0;
    }

    private static boolean isRunning(JSONObject cd, long now) {
        if (isFinished(cd, now)) return false;
        return isDate(cd) || cd.optBoolean("running", false);
    }

    /**
     * Reconcile persisted state on screen entry. Expired-while-away
     * countdowns go through Reminders.reconcileExpiredCountdowns first
     * (ring late within the window, else honest missed state) — never
     * silently finished and never cancelling a posted notification.
     * Then date countdowns sync running/remaining to their target and
     * paused duration countdowns clamp remaining to the duration.
     */
    private static void normalize(MainActivity a, JSONArray cds) {
        long now = System.currentTimeMillis();
        boolean changed = Reminders.reconcileExpiredCountdowns(a, cds, false);
        for (int i = 0; i < cds.length(); i++) {
            JSONObject cd = cds.optJSONObject(i);
            if (cd == null) continue;
            try {
                if (isDate(cd)) {
                    long target = cd.optLong("targetMillis", 0);
                    long end = effectiveEnd(cd);
                    boolean running = end > now && !isMissed(cd);
                    if (running && (!cd.optBoolean("running", false)
                            || cd.optLong("remainingMillis", 0) != end - now)) {
                        cd.put("running", true);
                        if (cd.optLong("endsAt", 0) < target) {
                            cd.put("endsAt", target);
                        }
                        cd.put("remainingMillis", end - now);
                        changed = true;
                    }
                } else if (cd.optBoolean("running", false)) {
                    long remaining = cd.optLong("endsAt", 0) - now;
                    if (remaining > 0
                            && cd.optLong("remainingMillis", 0) != remaining) {
                        cd.put("remainingMillis", remaining);
                        changed = true;
                    }
                    // remaining <= 0 was handled by reconcile above
                    // (ringing late, missed, or already ringing).
                } else if (!isMissed(cd)) {
                    long dur = cd.optLong("durMillis", 0);
                    long remaining = cd.optLong("remainingMillis", dur);
                    long clamped = Math.max(0, Math.min(dur, remaining));
                    if (clamped != remaining) {
                        cd.put("remainingMillis", clamped);
                        changed = true;
                    }
                }
            } catch (JSONException ignored) {}
        }
        if (changed) a.store.saveCountdowns(cds);
    }

    private static void refreshEmpty(MainActivity a, CdUi ui) {
        if (ui.holders.isEmpty() && ui.emptyTv == null) {
            ui.emptyTv = Ui.emptyState(a, "timer",
                    SettingsScreen.t("No countdowns yet.\nAdd a timer or count down to a date.", "لا يوجد عدّ تنازلي بعد.\nأضف مؤقّتًا أو ابدأ العدّ حتى تاريخ محدّد."));
            ui.listBox.addView(ui.emptyTv);
        } else if (!ui.holders.isEmpty() && ui.emptyTv != null) {
            ui.listBox.removeView(ui.emptyTv);
            ui.emptyTv = null;
        }
    }

    // ---- Countdown cards ----

    private static LinearLayout countdownCard(final MainActivity a, final CdUi ui,
                                              final JSONObject cd, long now) {
        final Holder h = new Holder();
        h.cd = cd;
        ui.holders.add(h);

        LinearLayout card = Ui.card(a);
        h.card = card;
        if (!isDate(cd)) card.setBackground(Ui.glassTint(a, 22, Ui.VIOLET));

        // Name row
        LinearLayout nameRow = Ui.row(a);
        nameRow.addView(Icons.make(a, isDate(cd) ? "calendar" : "timer",
                Ui.toolTint(isDate(cd) ? "calendar" : "timer")[0], 20));
        TextView nameTv = Ui.text(a, "  " + cd.optString("name", SettingsScreen.t("Countdown", "عدّ تنازلي")),
                16, Ui.TEXT, true);
        nameRow.addView(nameTv, Ui.weight(1f));
        FrameLayout del = new FrameLayout(a);
        del.setBackground(Ui.glassBg(a, Ui.R_CONTROL));
        del.setClickable(true);
        del.setFocusable(true);
        del.setContentDescription(SettingsScreen.t("Delete countdown", "حذف العدّ التنازلي"));
        int delSize = Ui.dp(a, 44);
        del.setLayoutParams(new LinearLayout.LayoutParams(delSize, delSize));
        del.addView(Icons.make(a, "trash", Ui.FAINT, 20),
                new FrameLayout.LayoutParams(Ui.dp(a, 20), Ui.dp(a, 20), Gravity.CENTER));
        Ui.pressFeedback(del);
        del.setOnClickListener(v -> GlassDialog.confirm(a, SettingsScreen.t("Delete countdown?", "حذف العدّ التنازلي؟"),
                SettingsScreen.t("\"", "سيتم حذف \"") + cd.optString("name", SettingsScreen.t("Countdown", "عدّ تنازلي")) + SettingsScreen.t("\" will be removed.", "\"."), () -> {
                    Reminders.cancelCountdown(a, cd.optLong("id", -1));
                    removeById(ui.cds, cd.optLong("id", -1));
                    a.store.saveCountdowns(ui.cds);
                    ui.holders.remove(h);
                    Motion.out(h.card, () -> h.card.post(() -> {
                        ui.listBox.removeView(h.card);
                        refreshEmpty(a, ui);
                        if (ui.emptyTv != null) Motion.enter(ui.emptyTv, 0L);
                    }));
                }));
        nameRow.addView(del);
        card.addView(nameRow);

        h.remainingTv = mono(a, "", 38, Ui.VIOLET);
        card.addView(h.remainingTv);
        h.subTv = Ui.text(a, "", 13, Ui.MUTED, false);
        h.subTv.setGravity(Gravity.CENTER);
        card.addView(h.subTv);

        // Alarm sound + vibration for this countdown (tap to change /
        // preview). Scrollable single-line chips: at large font they
        // scroll instead of crushing.
        LinearLayout soundRow = Ui.row(a);
        soundRow.setGravity(Gravity.CENTER);
        final View.OnClickListener edit = v -> {
            JSONObject fresh = findById(a.store.countdowns(), cd.optLong("id", -1));
            if (fresh != null) showEditor(a, ui, fresh);
        };
        card.setOnClickListener(edit);
        Ui.pressFeedback(card);
        Button editBtn = Ui.chip(a, SettingsScreen.t("Edit", "تعديل"), false);
        editBtn.setOnClickListener(edit);
        soundRow.addView(editBtn);
        Button soundBtn = Ui.chip(a, SettingsScreen.t("Sound: ", "الصوت: ") + AlarmSounds.nameFor(
                AlarmSounds.effective(cd.optString("sound", ""),
                        Reminders.defaultSound(a))), false);
        soundBtn.setOnClickListener(v -> showSoundSelector(a, ui, cd));
        soundRow.addView(soundBtn);
        Button vibBtn = Ui.chip(a, SettingsScreen.t("Vibration: ", "الاهتزاز: ") + vibrationLabel(a,
                        cd.optString("vibration", "")), false);
        vibBtn.setOnClickListener(v -> showVibrationSelector(a, ui, cd));
        soundRow.addView(vibBtn);
        android.widget.HorizontalScrollView soundScroll = Ui.scrollRow(a, soundRow);
        LinearLayout.LayoutParams soundLp = Ui.matchWrap();
        soundLp.topMargin = Ui.dp(a, 10);
        soundScroll.setLayoutParams(soundLp);
        card.addView(soundScroll);

        // A missed date countdown has no start/pause; let the owner clear
        // the missed marker (it stays as a finished countdown).
        if (isDate(cd) && isMissed(cd)) {
            Button clear = Ui.button(a, SettingsScreen.t("Clear missed", "مسح الفائت"), false);
            LinearLayout.LayoutParams clearLp = Ui.matchWrap();
            clearLp.topMargin = Ui.dp(a, 12);
            clear.setLayoutParams(clearLp);
            clear.setOnClickListener(v -> {
                try {
                    cd.put("missed", false);
                    cd.put("missedAt", 0);
                    cd.put("running", false);
                    cd.put("remainingMillis", 0);
                } catch (JSONException ignored) {}
                Reminders.cancelCountdown(a, cd.optLong("id", -1));
                a.store.saveCountdowns(ui.cds);
                a.rerender();
            });
            card.addView(clear);
        }

        // Progress bar (duration mode)
        if (!isDate(cd)) {
            card.addView(Ui.spacer(a, 12));
            FrameLayout track = new FrameLayout(a);
            track.setBackground(Ui.glassBg(a, 999));
            track.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(a, 8)));
            h.progressFill = new View(a);
            h.progressFill.setBackground(Ui.accentGradient(a, 999));
            h.progressFill.setPivotX(0f);
            track.addView(h.progressFill, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            card.addView(track);
        }

        // Actions (date countdowns always count, so no start/pause/reset)
        if (!isDate(cd)) {
            card.addView(Ui.spacer(a, 14));
            h.toggleBtn = Ui.button(a, SettingsScreen.t("Start", "بدء"), true);
            h.toggleBtn.setOnClickListener(v -> toggleCountdown(a, ui, h));
            h.resetBtn = Ui.button(a, SettingsScreen.t("Reset", "تصفير"), false);
            h.resetBtn.setOnClickListener(v -> {
                try {
                    cd.put("running", false);
                    cd.put("remainingMillis", cd.optLong("durMillis", 0));
                    cd.put("endsAt", 0);
                    cd.put("missed", false);
                    cd.put("missedAt", 0);
                } catch (JSONException ignored) {}
                Reminders.cancelCountdown(a, cd.optLong("id", -1));
                AlarmSounds.stopPreview();
                a.store.saveCountdowns(ui.cds);
                updateHolder(h, System.currentTimeMillis());
                Motion.pop((View) v, 0.95f);
            });
            card.addView(actionRow(a, h.toggleBtn, h.resetBtn));
        }

        updateHolder(h, now);
        return card;
    }

    private static void removeById(JSONArray arr, long id) {
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o != null && o.optLong("id", -1) == id) {
                arr.remove(i);
                return;
            }
        }
    }

    private static void toggleCountdown(MainActivity a, CdUi ui, Holder h) {
        JSONObject cd = h.cd;
        long now = System.currentTimeMillis();
        long id = cd.optLong("id", -1);
        try {
            if (cd.optBoolean("running", false)) {
                // Pause: freeze remaining, drop the background notification.
                cd.put("remainingMillis", Math.max(0, cd.optLong("endsAt", 0) - now));
                cd.put("running", false);
                cd.put("endsAt", 0);
                Reminders.cancelCountdown(a, id);
            } else {
                // Start / resume / restart-from-finished.
                AlarmSounds.stopPreview();
                long remaining = cd.optLong("remainingMillis", 0);
                if (remaining <= 0) remaining = cd.optLong("durMillis", 0);
                if (remaining <= 0) { a.toast(SettingsScreen.t("This countdown has no duration", "لا توجد مدة لهذا العدّ التنازلي")); return; }
                long endsAt = now + remaining;
                cd.put("remainingMillis", remaining);
                cd.put("running", true);
                cd.put("endsAt", endsAt);
                cd.put("missed", false);
                cd.put("missedAt", 0);
                Reminders.scheduleCountdown(a, id,
                        cd.optString("name", SettingsScreen.t("Countdown", "عدّ تنازلي")), endsAt,
                        cd.optString("sound", ""),
                        cd.optString("vibration", ""));
                Reminders.maybeRequestNotificationPermission(a);
            }
        } catch (JSONException ignored) {}
        a.store.saveCountdowns(ui.cds);
        updateHolder(h, now);
        // Start/pause morph-lite: label already swapped by
        // updateHolder; pop + tick sells the state change.
        if (h.toggleBtn != null) {
            Motion.pop(h.toggleBtn, 0.95f);
            Motion.tick(h.toggleBtn);
        }
        Ui.bounce(h.remainingTv);
    }

    /** Refresh one card's texts/progress from its JSON state. */
    /** setText re-measures even for the same words; skip those. */
    static void setIfChanged(TextView v, CharSequence text) {
        if (!android.text.TextUtils.equals(v.getText(), text)) v.setText(text);
    }

    private static void updateHolder(Holder h, long now) {
        JSONObject cd = h.cd;
        boolean finished = isFinished(cd, now);
        boolean running = isRunning(cd, now);
        h.wasRunning = running;
        long remaining = Math.max(0, remainingOf(cd, now));

        boolean missed = isMissed(cd);
        if (missed) {
            setIfChanged(h.remainingTv, SettingsScreen.t("Missed", "فائت"));
            h.remainingTv.setTextColor(Ui.RED);
        } else if (finished) {
            setIfChanged(h.remainingTv, SettingsScreen.t("Finished", "انتهى"));
            h.remainingTv.setTextColor(Ui.AMBER);
        } else {
            setIfChanged(h.remainingTv, Countdowns.formatRemaining(remaining));
            h.remainingTv.setTextColor(running
                    ? (isDate(cd) ? Ui.TEAL : Ui.VIOLET) : Ui.MUTED);
        }

        if (isDate(cd)) {
            long target = cd.optLong("targetMillis", 0);
            long end = effectiveEnd(cd);
            setIfChanged(h.subTv, missed
                    ? SettingsScreen.t("Finished ", "انتهى ") + TasksScreen.dueLabel(h.card.getContext(), 
                            cd.optLong("missedAt", target))
                            + SettingsScreen.t(" while Orbit couldn't ring", " بينما تعذّر على Orbit الرنين")
                    : finished
                    ? SettingsScreen.t("Reached ", "حان الموعد: ") + TasksScreen.dueLabel(h.card.getContext(), target)
                    : (end > target ? SettingsScreen.t("Snoozed until ", "غفوة حتى ") : SettingsScreen.t("Ends ", "ينتهي "))
                            + TasksScreen.dueLabel(h.card.getContext(), end)
                            + SettingsScreen.t(" \u00b7 in ", " \u00b7 بعد ") + Countdowns.formatClockDuration(remaining));
        } else {
            long dur = cd.optLong("durMillis", 0);
            String state = missed
                    ? SettingsScreen.t("Missed \u00b7 finished ", "فائت \u00b7 انتهى ") + TasksScreen.dueLabel(h.card.getContext(), 
                            cd.optLong("missedAt", 0)) + SettingsScreen.t(" while away", " أثناء غيابك")
                    : finished ? SettingsScreen.t("Finished", "انتهى")
                    : running ? SettingsScreen.t("Running", "يعمل")
                    : remaining >= dur ? SettingsScreen.t("Ready", "جاهز") : SettingsScreen.t("Paused", "متوقف مؤقتًا");
            setIfChanged(h.subTv, state + SettingsScreen.t(" · of ", " · من ") + Countdowns.formatRemaining(dur));
            if (h.toggleBtn != null) {
                setIfChanged(h.toggleBtn, finished ? SettingsScreen.t("Restart", "إعادة التشغيل") : running ? SettingsScreen.t("Pause", "إيقاف مؤقت")
                        : remaining < dur ? SettingsScreen.t("Resume", "استئناف") : SettingsScreen.t("Start", "بدء"));
            }
            if (h.progressFill != null) {
                float frac = dur > 0 ? (float) remaining / (float) dur : 0f;
                float rate = running && !finished && dur > 0
                        ? -1f / (float) dur : 0f;
                smoothProgress(h, Math.max(0f, Math.min(1f, frac)), rate);
            }
        }
    }

    /**
     * Smooth countdown progress between the 200ms ticks. Motion.to
     * cannot drive this: its scale channel is uniform (scaleY would
     * squash the 8dp bar), so the fill's scaleX lerps per frame
     * toward the PREDICTED fraction (target + rate * elapsed, led by
     * the lerp time-constant so steady-state lag cancels). Big jumps
     * (reset/restart/first paint) and reduced motion snap. The frame
     * loop stops when settled, finished, or detached — no idle cost.
     * Display only: remaining/alarm math is untouched.
     */
    private static void smoothProgress(final Holder h, float frac,
                                       float ratePerMs) {
        View fill = h.progressFill;
        if (fill == null) return;
        h.tgtFrac = frac;
        h.tgtRatePerMs = ratePerMs;
        h.tgtAtMs = SystemClock.uptimeMillis();
        if (h.dispFrac < 0f || Math.abs(frac - h.dispFrac) > 0.25f
                || Motion.reducedMotion(fill.getContext())) {
            h.dispFrac = frac;
            fill.setScaleX(frac);
            return;
        }
        if (!h.progressAnimating) {
            h.progressAnimating = true;
            h.lastFrameMs = 0L;
            if (h.progressFrame == null) {
                h.progressFrame = frameTimeNanos ->
                        stepProgress(h, frameTimeNanos / 1_000_000L);
            }
            Choreographer.getInstance().postFrameCallback(h.progressFrame);
        }
    }

    private static void stepProgress(Holder h, long nowMs) {
        View fill = h.progressFill;
        if (fill == null || !fill.isAttachedToWindow()) {
            h.progressAnimating = false;
            return;
        }
        float dt = h.lastFrameMs == 0L ? 1f / 60f
                : Math.min(0.05f, (nowMs - h.lastFrameMs) / 1000f);
        h.lastFrameMs = nowMs;
        long leadMs = h.tgtRatePerMs != 0f ? 75L : 0L;
        float predicted = h.tgtFrac
                + h.tgtRatePerMs * (nowMs - h.tgtAtMs + leadMs);
        predicted = Math.max(0f, Math.min(1f, predicted));
        float k = 1f - (float) Math.exp(-dt / 0.075f);
        h.dispFrac += (predicted - h.dispFrac) * k;
        boolean settled = Math.abs(predicted - h.dispFrac) < 0.0006f
                && (h.tgtRatePerMs == 0f || predicted <= 0f);
        if (settled) {
            h.dispFrac = predicted;
            fill.setScaleX(predicted);
            h.progressAnimating = false;
            return;
        }
        fill.setScaleX(Math.max(0f, Math.min(1f, h.dispFrac)));
        Choreographer.getInstance().postFrameCallback(h.progressFrame);
    }

    /**
     * Tick all countdown cards; any that cross zero while this screen is
     * open ring immediately via the full-screen AlarmActivity (the same
     * screen the background receiver launches). The armed background
     * alarm is cancelled first so it can't double-ring; if it fired in
     * the same instant anyway, AlarmActivity dedupes by kind+id.
     * Several finishing together ring once, naming them all.
     */
    private static void tickCountdowns(MainActivity a, CdUi ui, long now) {
        List<JSONObject> justFinished = null;
        for (Holder h : ui.holders) {
            boolean was = h.wasRunning;
            updateHolder(h, now);
            if (was && isFinished(h.cd, now)) {
                try {
                    h.cd.put("running", false);
                    h.cd.put("remainingMillis", 0);
                    h.cd.put("missed", false);
                    h.cd.put("missedAt", 0);
                    if (!isDate(h.cd)) h.cd.put("endsAt", 0);
                } catch (JSONException ignored) {}
                Reminders.cancelCountdown(a, h.cd.optLong("id", -1));
                if (justFinished == null) justFinished = new ArrayList<>();
                justFinished.add(h.cd);
                updateHolder(h, now);
            }
        }
        if (justFinished != null) {
            a.store.saveCountdowns(ui.cds);
            JSONObject first = justFinished.get(0);
            String title;
            String body;
            if (justFinished.size() == 1) {
                title = first.optString("name", SettingsScreen.t("Countdown", "عدّ تنازلي"));
                body = SettingsScreen.t("Countdown finished", "انتهى العدّ التنازلي");
            } else {
                title = SettingsScreen.t(justFinished.size() + " countdowns finished",
                        "عدّادات تنازلية انتهت: " + justFinished.size());
                StringBuilder sb = new StringBuilder();
                for (JSONObject cd : justFinished) {
                    if (sb.length() > 0) sb.append(" · ");
                    sb.append(cd.optString("name", SettingsScreen.t("Countdown", "عدّ تنازلي")));
                }
                body = sb.toString();
            }
            // Full delivery chain (service rings, activity shows) —
            // same as a background finish, so snooze/dismiss behave
            // identically however the countdown ends.
            Reminders.deliverRingNow(a, "countdown",
                    first.optLong("id", -1), title, body,
                    AlarmSounds.effective(first.optString("sound", ""),
                            Reminders.defaultSound(a)),
                    0,
                    Countdowns.effectiveVibration(
                            first.optString("vibration", ""),
                            Reminders.defaultVibration(a)));
        }
    }

    // ---- Add-countdown dialog ----

    private static EditText numberInput(MainActivity a, String hint, String value) {
        EditText e = Ui.input(a, hint, false);
        e.setInputType(InputType.TYPE_CLASS_NUMBER);
        e.setGravity(Gravity.CENTER);
        e.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        e.setText(value);
        e.setSelection(value.length());
        return e;
    }

    private static int parseNum(EditText e) {
        try {
            return Integer.parseInt(e.getText().toString().trim());
        } catch (Exception ex) {
            return 0;
        }
    }

    /** Create (old == null) or edit a countdown. Nothing persists until Save/Add. */
    private static void showEditor(final MainActivity a, final CdUi ui,
                                   final JSONObject old) {
        final int[] mode = {old != null && isDate(old) ? 1 : 0}; // 0 duration, 1 date & time
        final long[] target = {old != null && isDate(old)
                ? old.optLong("targetMillis", 0) : 0};
        final long oldSec = old != null && !isDate(old)
                ? old.optLong("durMillis", 0) / 1000L : 0;
        // Sound/vibration picks stay in this draft until Save.
        final JSONObject draft = new JSONObject();
        if (old != null) {
            try {
                draft.put("name", old.optString("name", SettingsScreen.t("Countdown", "عدّ تنازلي")));
                draft.put("sound", old.optString("sound", ""));
                draft.put("vibration", old.optString("vibration", ""));
            } catch (JSONException ignored) {}
        }
        final EditText nameIn = Ui.input(a, SettingsScreen.t("Name (optional)", "الاسم (اختياري)"), false);
        final EditText hoursIn = numberInput(a, SettingsScreen.t("h", "س"),
                oldSec > 0 ? String.valueOf(oldSec / 3600) : "0");
        final EditText minsIn = numberInput(a, SettingsScreen.t("m", "د"),
                oldSec > 0 ? String.valueOf((oldSec / 60) % 60) : "5");
        final EditText secsIn = numberInput(a, SettingsScreen.t("s", "ث"),
                oldSec > 0 ? String.valueOf(oldSec % 60) : "0");
        if (old != null) nameIn.setText(old.optString("name", ""));

        final LinearLayout content = Ui.column(a);
        ScrollView scroll = new ScrollView(a);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.addView(content, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        final Dialog dialog = GlassDialog.custom(a,
                old == null ? SettingsScreen.t("New countdown", "عدّ تنازلي جديد") : SettingsScreen.t("Edit countdown", "تعديل العدّ التنازلي"), scroll);

        final Runnable[] refresh = new Runnable[1];
        refresh[0] = () -> {
            content.removeAllViews();
            detach(nameIn);
            content.addView(nameIn, Ui.matchWrap());
            content.addView(Ui.spacer(a, 14));

            // Single-line chips in a scroll row: "Date & time" keeps its
            // full label at large font instead of wrapping/crushing.
            LinearLayout modeRow = Ui.row(a);
            Button durChip = Ui.chip(a, SettingsScreen.t("Duration", "المدة"), mode[0] == 0);
            durChip.setOnClickListener(v -> { Ui.armSelector("cdMode"); mode[0] = 0; refresh[0].run(); });
            modeRow.addView(durChip);
            Button dateChip = Ui.chip(a, SettingsScreen.t("Date & time", "التاريخ والوقت"), mode[0] == 1);
            dateChip.setOnClickListener(v -> { Ui.armSelector("cdMode"); mode[0] = 1; refresh[0].run(); });
            modeRow.addView(dateChip);
            Ui.slideSelector(modeRow, "cdMode",
                    mode[0] == 0 ? durChip : dateChip, Ui.chipIdle(a));
            content.addView(Ui.scrollRow(a, modeRow));
            content.addView(Ui.spacer(a, 14));

            if (mode[0] == 0) {
                LinearLayout hms = Ui.row(a);
                // Hours-minutes-seconds read left to right, like the alarm wheels.
                hms.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
                String[] labels = {SettingsScreen.t("Hours", "ساعات"), SettingsScreen.t("Minutes", "دقائق"), SettingsScreen.t("Seconds", "ثوانٍ")};
                EditText[] fields = {hoursIn, minsIn, secsIn};
                for (int i = 0; i < 3; i++) {
                    LinearLayout col = Ui.column(a);
                    detach(fields[i]);
                    col.addView(fields[i], Ui.matchWrap());
                    TextView lab = Ui.text(a, labels[i], 12, Ui.MUTED, false);
                    lab.setGravity(Gravity.CENTER);
                    Ui.singleLine(lab);
                    col.addView(lab);
                    LinearLayout.LayoutParams clp = Ui.weight(1f);
                    clp.setMargins(Ui.dp(a, 4), 0, Ui.dp(a, 4), 0);
                    hms.addView(col, clp);
                }
                content.addView(hms);
                content.addView(Ui.spacer(a, 12));

                LinearLayout presets = Ui.row(a);
                String[][] presetDefs = {
                        {SettingsScreen.t("1m", "1 د"), "0", "1"}, {SettingsScreen.t("5m", "5 د"), "0", "5"}, {SettingsScreen.t("10m", "10 د"), "0", "10"},
                        {SettingsScreen.t("25m", "25 د"), "0", "25"}, {SettingsScreen.t("1h", "1 س"), "1", "0"}};
                for (String[] p : presetDefs) {
                    final String ph = p[1], pm = p[2];
                    boolean selected = ph.equals(hoursIn.getText().toString().trim())
                            && pm.equals(minsIn.getText().toString().trim())
                            && parseNum(secsIn) == 0;
                    Button chip = Ui.chip(a, p[0], selected);
                    chip.setOnClickListener(v -> {
                        hoursIn.setText(ph);
                        minsIn.setText(pm);
                        secsIn.setText("0");
                        refresh[0].run();
                    });
                    presets.addView(chip);
                }
                content.addView(Ui.scrollRow(a, presets));
            } else {
                LinearLayout targetRow = Ui.row(a);
                targetRow.addView(Icons.make(a, "calendar",
                        target[0] > 0 ? Ui.TEAL : Ui.FAINT, 22));
                long remaining = target[0] - System.currentTimeMillis();
                TextView targetTv = Ui.text(a, target[0] <= 0
                        ? SettingsScreen.t("  No date picked yet", "  لم يتم اختيار تاريخ")
                        : "  " + TasksScreen.dueLabel(a, target[0])
                                + (remaining > 0
                                        ? SettingsScreen.t("\nin ", "\nبعد ") + Countdowns.formatClockDuration(remaining)
                                        : old != null && target[0] == old.optLong("targetMillis", 0)
                                        ? SettingsScreen.t("\nAlready reached", "\nحان الموعد")
                                        : SettingsScreen.t("\nThat's in the past — pick a future time", "\nهذا الوقت مضى — اختر وقتًا قادمًا")),
                        15, target[0] > 0 && remaining > 0 ? Ui.TEXT : Ui.MUTED,
                        target[0] > 0);
                targetRow.addView(targetTv, Ui.weight(1f));
                Button pick = Ui.chip(a, target[0] > 0 ? SettingsScreen.t("Change", "تغيير") : SettingsScreen.t("Pick", "اختيار"), target[0] > 0);
                pick.setOnClickListener(v -> TasksScreen.pickDateTime(a, target[0], ms -> {
                    target[0] = ms;
                    refresh[0].run();
                }));
                targetRow.addView(pick);
                content.addView(targetRow);
            }

            if (old != null) {
                content.addView(Ui.spacer(a, 14));
                LinearLayout picks = Ui.row(a);
                Button snd = Ui.chip(a, SettingsScreen.t("Sound: ", "الصوت: ") + AlarmSounds.nameFor(
                        AlarmSounds.effective(draft.optString("sound", ""),
                                Reminders.defaultSound(a))), false);
                snd.setOnClickListener(v ->
                        showSoundSelector(a, ui, draft, () -> refresh[0].run()));
                picks.addView(snd);
                Button vib = Ui.chip(a, SettingsScreen.t("Vibration: ", "الاهتزاز: ") + vibrationLabel(a,
                        draft.optString("vibration", "")), false);
                vib.setOnClickListener(v ->
                        showVibrationSelector(a, ui, draft, () -> refresh[0].run()));
                picks.addView(vib);
                content.addView(Ui.scrollRow(a, picks));
            }

            content.addView(Ui.spacer(a, 18));
            Button cancel = Ui.button(a, SettingsScreen.t("Cancel", "إلغاء"), false);
            cancel.setOnClickListener(v -> dialog.dismiss());
            Button add = Ui.button(a, old != null ? SettingsScreen.t("Save", "حفظ")
                    : mode[0] == 0 ? SettingsScreen.t("Start countdown", "بدء العدّ التنازلي") : SettingsScreen.t("Add countdown", "إضافة عدّ تنازلي"), true);
            add.setOnClickListener(v -> {
                if (old != null) {
                    if (saveEdit(a, old.optLong("id", -1), mode[0],
                            nameIn.getText().toString(), parseNum(hoursIn),
                            parseNum(minsIn), parseNum(secsIn), target[0], draft)) {
                        dialog.dismiss();
                        a.rerender();
                    }
                } else if (createCountdown(a, ui, mode[0], nameIn.getText().toString(),
                        parseNum(hoursIn), parseNum(minsIn), parseNum(secsIn),
                        target[0])) {
                    dialog.dismiss();
                }
            });
            content.addView(actionRow(a, cancel, add));
        };
        refresh[0].run();
        dialog.setOnDismissListener(d -> AlarmSounds.stopPreview());
    }

    private static void detach(View v) {
        if (v.getParent() instanceof ViewGroup) {
            ((ViewGroup) v.getParent()).removeView(v);
        }
    }

    /** Validate + persist a new countdown, append its card. False = keep dialog open. */
    private static boolean createCountdown(MainActivity a, CdUi ui, int mode, String rawName,
                                           int hours, int mins, int secs, long target) {
        long now = System.currentTimeMillis();
        String name = rawName == null ? "" : rawName.trim();
        JSONObject cd = new JSONObject();
        try {
            cd.put("id", Store.newId());
            if (mode == 0) {
                long dur = ((hours * 3600L) + (mins * 60L) + secs) * 1000L;
                if (dur <= 0) {
                    a.toast(SettingsScreen.t("Enter a duration longer than zero", "أدخل مدة أكبر من صفر"));
                    return false;
                }
                if (dur > 365L * 86400000L) {
                    a.toast(SettingsScreen.t("That's over a year — trim it down", "المدة تتجاوز سنة — قلّلها"));
                    return false;
                }
                if (name.isEmpty()) {
                    name = SettingsScreen.t(Countdowns.formatClockDuration(dur) + " timer",
                            "مؤقّت " + Countdowns.formatClockDuration(dur));
                }
                cd.put("name", name);
                cd.put("mode", "dur");
                cd.put("durMillis", dur);
                cd.put("targetMillis", 0);
                cd.put("remainingMillis", dur);
                cd.put("running", true);          // duration timers start right away
                cd.put("endsAt", now + dur);
            } else {
                if (target <= now) {
                    a.toast(SettingsScreen.t("Pick a date & time in the future", "اختر تاريخًا ووقتًا في المستقبل"));
                    return false;
                }
                if (name.isEmpty()) name = SettingsScreen.t("Countdown to ", "العدّ التنازلي حتى ") + TasksScreen.dueLabel(a, target);
                cd.put("name", name);
                cd.put("mode", "date");
                cd.put("durMillis", 0);
                cd.put("targetMillis", target);
                cd.put("remainingMillis", target - now);
                cd.put("running", true);
                cd.put("endsAt", target);
            }
            cd.put("sound", "");       // "" = use the default alarm sound
            cd.put("vibration", "");   // "" = use the default pattern
            cd.put("missed", false);
            cd.put("missedAt", 0);
        } catch (JSONException ignored) {
            return false;
        }
        ui.cds.put(cd);
        a.store.saveCountdowns(ui.cds);
        Reminders.scheduleCountdown(a, cd.optLong("id", -1), name,
                cd.optLong("endsAt", 0), cd.optString("sound", ""),
                cd.optString("vibration", ""));
        Reminders.maybeRequestNotificationPermission(a);
        LinearLayout card = countdownCard(a, ui, cd, now);
        ui.listBox.addView(card);
        refreshEmpty(a, ui);
        Motion.enter(card, 0);
        return true;
    }

    /**
     * Apply an edit in place (same id). Works on a fresh Store read, so a
     * snooze/dismiss that happened meanwhile is not overwritten.
     * Same mode + same duration/target: state is kept, only name/sound/
     * vibration change. Timing changed: the old alarm and any ring are
     * cancelled first, then at most one new alarm is armed.
     */
    private static boolean saveEdit(MainActivity a, long id, int mode, String rawName,
                                    int hours, int mins, int secs, long target,
                                    JSONObject draft) {
        JSONArray cds = a.store.countdowns();
        JSONObject cd = findById(cds, id);
        if (cd == null) { a.toast(SettingsScreen.t("That countdown no longer exists", "هذا العدّ التنازلي لم يعد موجودًا")); return true; }
        long now = System.currentTimeMillis();
        long dur = ((hours * 3600L) + (mins * 60L) + secs) * 1000L;
        boolean wasDate = isDate(cd);
        boolean changed = mode == 1
                ? !wasDate || target != cd.optLong("targetMillis", 0)
                : wasDate || dur != cd.optLong("durMillis", 0);
        if (changed && mode == 0) {
            if (dur <= 0) { a.toast(SettingsScreen.t("Enter a duration longer than zero", "أدخل مدة أكبر من صفر")); return false; }
            if (dur > 365L * 86400000L) {
                a.toast(SettingsScreen.t("That's over a year — trim it down", "المدة تتجاوز سنة — قلّلها"));
                return false;
            }
        }
        if (changed && mode == 1 && target <= now) {
            a.toast(SettingsScreen.t("Pick a date & time in the future", "اختر تاريخًا ووقتًا في المستقبل"));
            return false;
        }
        String name = rawName == null ? "" : rawName.trim();
        if (name.isEmpty()) {
            name = mode == 0 ? SettingsScreen.t(Countdowns.formatClockDuration(dur) + " timer",
                            "مؤقّت " + Countdowns.formatClockDuration(dur))
                    : SettingsScreen.t("Countdown to ", "العدّ التنازلي حتى ") + TasksScreen.dueLabel(a, target);
        }
        // Decided before mutating: a duration timer keeps running, a live
        // date countdown converted to duration starts running.
        boolean run = !isMissed(cd) && cd.optBoolean("running", false);
        try {
            cd.put("name", name);
            cd.put("sound", draft.optString("sound", ""));
            cd.put("vibration", draft.optString("vibration", ""));
            if (changed) {
                if (mode == 1) {
                    cd.put("mode", "date");
                    cd.put("durMillis", 0);
                    cd.put("targetMillis", target);
                    cd.put("remainingMillis", target - now);
                    cd.put("running", true);
                    cd.put("endsAt", target);
                } else {
                    cd.put("mode", "dur");
                    cd.put("durMillis", dur);
                    cd.put("targetMillis", 0);
                    cd.put("remainingMillis", dur);
                    cd.put("running", run);
                    cd.put("endsAt", run ? now + dur : 0);
                }
                cd.put("missed", false);
                cd.put("missedAt", 0);
            }
        } catch (JSONException ignored) {
            return false;
        }
        if (changed) {
            Reminders.cancelCountdown(a, id);
            // Close a showing alarm screen so its Dismiss/Snooze can't
            // overwrite the edited countdown.
            Intent stop = new Intent(Reminders.ACTION_STOP_ALARM);
            stop.setPackage(a.getPackageName());
            stop.putExtra("kind", "countdown");
            stop.putExtra("id", id);
            a.sendBroadcast(stop);
        }
        a.store.saveCountdowns(cds);
        // Replaces any pending alarm (same request code); skips paused,
        // finished and currently-ringing items.
        rearmIfRunning(a, cd);
        if (changed && cd.optBoolean("running", false)) {
            Reminders.maybeRequestNotificationPermission(a);
        }
        return true;
    }

    private static JSONObject findById(JSONArray arr, long id) {
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o != null && o.optLong("id", -1) == id) return o;
        }
        return null;
    }

    // ---- Alarm sound selector ----

    /**
     * Glass dialog listing the six built-in sounds (tap a row to select +
     * preview, play button toggles preview) plus "Choose my own…" for a
     * custom file. cd == null edits the default sound; otherwise it edits
     * that countdown's own "sound" (with a leading "Default" row that
     * clears the per-countdown pick). Selecting re-arms any running
     * countdown it affects so the new sound is what actually rings.
     */
    private static void showSoundSelector(final MainActivity a, final CdUi ui,
                                          final JSONObject cd) {
        showSoundSelector(a, ui, cd, null);
    }

    /** onDraft != null: cd is an editor draft; change it only, persist nothing. */
    private static void showSoundSelector(final MainActivity a, final CdUi ui,
                                          final JSONObject cd,
                                          final Runnable onDraft) {
        final LinearLayout content = Ui.column(a);
        ScrollView scroll = new ScrollView(a);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.addView(content, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        String title = cd == null ? SettingsScreen.t("Default alarm sound", "صوت المنبّه الافتراضي")
                : SettingsScreen.t("Sound · ", "الصوت · ") + cd.optString("name", SettingsScreen.t("Countdown", "عدّ تنازلي"));
        final Dialog dialog = GlassDialog.custom(a, title, scroll);
        final String[] previewing = {null};
        final Runnable[] refresh = new Runnable[1];

        refresh[0] = () -> {
            content.removeAllViews();
            String selected = cd != null
                    ? cd.optString("sound", "")
                    : a.store.getString(Reminders.KEY_DEFAULT_SOUND,
                            AlarmSounds.DEFAULT_ID);
            content.addView(Ui.text(a,
                    SettingsScreen.t("Tap a sound to hear it. It loops on the alarm volume until you dismiss or snooze.", "اضغط على أي صوت لسماعه. يتكرر بمستوى صوت المنبّه حتى توقفه أو تختار الغفوة."),
                    12.5f, Ui.MUTED, false));
            content.addView(Ui.spacer(a, 12));

            if (cd != null) {
                content.addView(soundRow(a, SettingsScreen.t("Default · ", "الافتراضي · ")
                                + AlarmSounds.nameFor(Reminders.defaultSound(a)),
                        selected.isEmpty(),
                        Reminders.defaultSound(a), previewing, refresh,
                        () -> applySound(a, ui, cd, onDraft != null, "")));
            }
            String[] ids = AlarmSounds.ids();
            String[] names = AlarmSounds.names();
            for (int i = 0; i < ids.length; i++) {
                final String soundId = ids[i];
                content.addView(soundRow(a, names[i],
                        soundId.equals(selected), soundId, previewing, refresh,
                        () -> applySound(a, ui, cd, onDraft != null, soundId)));
            }
            if (AlarmSounds.isCustomUri(selected)) {
                content.addView(soundRow(a, AlarmSounds.CUSTOM_LABEL, true,
                        selected, previewing, refresh,
                        () -> applySound(a, ui, cd, onDraft != null, selected)));
            }

            content.addView(Ui.spacer(a, 10));
            Button own = Ui.button(a, SettingsScreen.t("Choose my own…", "اختيار ملف صوتي…"), false);
            own.setLayoutParams(Ui.matchWrap());
            own.setOnClickListener(v -> a.pickAudio(uri -> {
                if (uri == null) return;   // cancelled: keep current pick
                try {
                    a.getContentResolver().takePersistableUriPermission(uri,
                            Intent.FLAG_GRANT_READ_URI_PERMISSION);
                } catch (Exception ignored) {
                    // Some providers don't offer persistable grants; the
                    // URI may stop working after reboot, in which case
                    // playback falls back to the built-in default.
                }
                applySound(a, ui, cd, onDraft != null, uri.toString());
                previewing[0] = uri.toString();
                AlarmSounds.preview(a, uri.toString());
                refresh[0].run();
            }));
            content.addView(own);

            content.addView(Ui.spacer(a, 14));
            Button done = Ui.button(a, SettingsScreen.t("Done", "تم"), true);
            done.setLayoutParams(Ui.matchWrap());
            done.setOnClickListener(v -> {
                AlarmSounds.stopPreview();
                dialog.dismiss();
            });
            content.addView(done);
        };
        refresh[0].run();
        dialog.setOnDismissListener(d -> {
            AlarmSounds.stopPreview();
            if (onDraft != null) onDraft.run();
            else a.rerender(); // refresh card / top-section labels
        });
    }

    /** One selectable sound row: check + name (tap = select & preview), play/stop. */
    private static LinearLayout soundRow(final MainActivity a, String label,
                                         boolean selected, final String previewSound,
                                         final String[] previewing,
                                         final Runnable[] refresh,
                                         final Runnable onSelect) {
        LinearLayout row = Ui.row(a);
        row.setBackground(selected
                ? Ui.selectedBg(a, 16, Ui.TEAL) : Ui.glassBg(a, 16));
        row.setPadding(Ui.dp(a, 14), Ui.dp(a, 8), Ui.dp(a, 8), Ui.dp(a, 8));
        LinearLayout.LayoutParams lp = Ui.matchWrap();
        lp.bottomMargin = Ui.dp(a, 8);
        row.setLayoutParams(lp);
        row.setClickable(true);
        row.setFocusable(true);
        Ui.pressFeedback(row);

        TextView name = Ui.text(a, (selected ? "✓  " : "     ") + label, 15,
                selected ? Ui.TEXT : Ui.MUTED, selected);
        row.addView(name, Ui.weight(1f));

        boolean playing = previewSound.equals(previewing[0]);
        FrameLayout play = new FrameLayout(a);
        play.setBackground(Ui.glassBg(a, 999));
        play.setClickable(true);
        play.setFocusable(true);
        play.setContentDescription(playing ? SettingsScreen.t("Stop preview", "إيقاف المعاينة") : SettingsScreen.t("Preview ", "معاينة ") + label);
        int size = Ui.dp(a, 44);
        play.setLayoutParams(new LinearLayout.LayoutParams(size, size));
        play.addView(Icons.make(a, playing ? "pause" : "play", Ui.TEAL, 18),
                new FrameLayout.LayoutParams(
                        Ui.dp(a, 18), Ui.dp(a, 18), Gravity.CENTER));
        Ui.pressFeedback(play);
        play.setOnClickListener(v -> {
            if (previewSound.equals(previewing[0])) {
                AlarmSounds.stopPreview();
                previewing[0] = null;
            } else {
                previewing[0] = previewSound;
                AlarmSounds.preview(a, previewSound);
            }
            refresh[0].run();
        });
        row.addView(play);

        row.setOnClickListener(v -> {
            onSelect.run();
            previewing[0] = previewSound;
            AlarmSounds.preview(a, previewSound);
            refresh[0].run();
        });
        return row;
    }

    /**
     * Persist a sound selection and re-arm affected running countdowns:
     * a per-countdown pick re-arms just that countdown; a new default
     * re-arms every running countdown without its own pick.
     */
    private static void applySound(MainActivity a, CdUi ui, JSONObject cd,
                                   boolean draft, String sound) {
        if (cd != null) {
            try { cd.put("sound", sound); } catch (JSONException ignored) {}
            if (draft) return;
            a.store.saveCountdowns(ui.cds);
            rearmIfRunning(a, cd);
        } else {
            a.store.putString(Reminders.KEY_DEFAULT_SOUND, sound);
            JSONArray cds = a.store.countdowns();
            for (int i = 0; i < cds.length(); i++) {
                JSONObject other = cds.optJSONObject(i);
                if (other == null) continue;
                if (!other.optString("sound", "").isEmpty()) continue;
                rearmIfRunning(a, other);
            }
        }
    }

    // ---- Vibration pattern selector ----

    /** A countdown's pattern, marked when the Clock switch mutes it. */
    private static String vibrationLabel(MainActivity a, String pick) {
        return Countdowns.vibrationNameFor(Countdowns.effectiveVibration(
                pick, Reminders.clockVibration(a)))
                + (Reminders.isVibrationOn(a) ? "" : SettingsScreen.t(" (off)", " (متوقف)"));
    }

    /**
     * Glass dialog listing the five vibration patterns (tap a row to
     * select + feel a one-cycle preview). cd == null edits the default
     * pattern; otherwise that countdown's own "vibration" (with a
     * leading "Default" row clearing the per-countdown pick). Selecting
     * re-arms affected running countdowns so the new pattern is what
     * actually rings.
     */
    private static void showVibrationSelector(final MainActivity a, final CdUi ui,
                                          final JSONObject cd) {
        showVibrationSelector(a, ui, cd, null);
    }

    /** onDraft != null: cd is an editor draft; change it only, persist nothing. */
    private static void showVibrationSelector(final MainActivity a, final CdUi ui,
                                          final JSONObject cd,
                                          final Runnable onDraft) {
        final LinearLayout content = Ui.column(a);
        ScrollView scroll = new ScrollView(a);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.addView(content, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        String title = cd == null ? SettingsScreen.t("Default vibration", "الاهتزاز الافتراضي")
                : SettingsScreen.t("Vibration \u00b7 ", "الاهتزاز \u00b7 ") + cd.optString("name", SettingsScreen.t("Countdown", "عدّ تنازلي"));
        final Dialog dialog = GlassDialog.custom(a, title, scroll);
        final Runnable[] refresh = new Runnable[1];

        refresh[0] = () -> {
            content.removeAllViews();
            String selected = cd != null
                    ? cd.optString("vibration", "")
                    : Reminders.clockVibration(a);
            content.addView(Ui.text(a,
                    SettingsScreen.t("Tap a pattern to feel it. It repeats while the alarm rings, until you dismiss or snooze.", "اضغط على أي نمط لتجربته. يتكرر أثناء رنين المنبّه حتى توقفه أو تختار الغفوة."),
                    12.5f, Ui.MUTED, false));
            if (!Reminders.isVibrationOn(a)) {
                content.addView(Ui.text(a, SettingsScreen.t("Vibration is switched off at the top of Clock. Your pick applies when it is on.", "الاهتزاز متوقف من أعلى شاشة الساعة. سيُطبَّق اختيارك عند تفعيله."),
                        12.5f, Ui.AMBER, true));
            }
            content.addView(Ui.spacer(a, 12));

            if (cd != null) {
                String def = Reminders.clockVibration(a);
                content.addView(vibrationRow(a,
                        SettingsScreen.t("Default \u00b7 ", "الافتراضي \u00b7 ") + Countdowns.vibrationNameFor(def),
                        selected.isEmpty(), def, refresh,
                        () -> applyVibration(a, ui, cd, onDraft != null, "")));
            }
            String[] ids = Countdowns.vibrationIds();
            String[] names = Countdowns.vibrationNames();
            for (int i = 0; i < ids.length; i++) {
                final String patternId = ids[i];
                // The default has the switch for "off"; one countdown
                // can still be set to Off on its own.
                if (cd == null && Countdowns.VIBRATION_OFF.equals(patternId)) continue;
                content.addView(vibrationRow(a, names[i],
                        patternId.equals(selected), patternId, refresh,
                        () -> applyVibration(a, ui, cd, onDraft != null, patternId)));
            }

            content.addView(Ui.spacer(a, 14));
            Button done = Ui.button(a, SettingsScreen.t("Done", "تم"), true);
            done.setLayoutParams(Ui.matchWrap());
            done.setOnClickListener(v -> {
                Reminders.stopVibration(a);
                dialog.dismiss();
            });
            content.addView(done);
        };
        refresh[0].run();
        dialog.setOnDismissListener(d -> {
            Reminders.stopVibration(a);
            if (onDraft != null) onDraft.run();
            else a.rerender(); // refresh card / top-section labels
        });
    }

    /** One selectable pattern row: check + name; tap = select + preview. */
    private static LinearLayout vibrationRow(final MainActivity a, String label,
                                             boolean selected,
                                             final String previewPattern,
                                             final Runnable[] refresh,
                                             final Runnable onSelect) {
        LinearLayout row = Ui.row(a);
        row.setBackground(selected
                ? Ui.selectedBg(a, 16, Ui.TEAL) : Ui.glassBg(a, 16));
        row.setPadding(Ui.dp(a, 14), Ui.dp(a, 12), Ui.dp(a, 14), Ui.dp(a, 12));
        LinearLayout.LayoutParams lp = Ui.matchWrap();
        lp.bottomMargin = Ui.dp(a, 8);
        row.setLayoutParams(lp);
        row.setClickable(true);
        row.setFocusable(true);
        Ui.pressFeedback(row);
        TextView name = Ui.text(a, (selected ? "\u2713  " : "     ") + label, 15,
                selected ? Ui.TEXT : Ui.MUTED, selected);
        row.addView(name, Ui.weight(1f));
        row.setOnClickListener(v -> {
            onSelect.run();
            Reminders.previewVibration(a, previewPattern);
            refresh[0].run();
        });
        return row;
    }

    /**
     * Persist a vibration selection and re-arm affected running
     * countdowns, mirroring applySound.
     */
    private static void applyVibration(MainActivity a, CdUi ui, JSONObject cd,
                                       boolean draft, String vibration) {
        if (cd != null) {
            try { cd.put("vibration", vibration); } catch (JSONException ignored) {}
            if (draft) return;
            a.store.saveCountdowns(ui.cds);
            rearmIfRunning(a, cd);
        } else {
            a.store.putString(Reminders.KEY_DEFAULT_VIBRATION, vibration);
            JSONArray cds = a.store.countdowns();
            for (int i = 0; i < cds.length(); i++) {
                JSONObject other = cds.optJSONObject(i);
                if (other == null) continue;
                if (!other.optString("vibration", "").isEmpty()) continue;
                rearmIfRunning(a, other);
            }
        }
    }

    /** Re-arm one running countdown with its current sound + vibration. */
    private static void rearmIfRunning(MainActivity a, JSONObject cd) {
        long end = effectiveEnd(cd);
        if (cd.optBoolean("running", false)
                && end > System.currentTimeMillis()) {
            Reminders.scheduleCountdown(a, cd.optLong("id", -1),
                    cd.optString("name", SettingsScreen.t("Countdown", "عدّ تنازلي")), end,
                    cd.optString("sound", ""),
                    cd.optString("vibration", ""));
        }
    }
}
