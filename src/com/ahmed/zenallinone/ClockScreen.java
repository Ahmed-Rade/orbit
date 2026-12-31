package com.ahmed.zenallinone;

import android.graphics.drawable.ColorDrawable;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Calendar;

/**
 * Orbit · Ahmed Radi
 *
 * The one Clock tool: header, a top section shared by all tabs (live
 * time, alarm sound, vibration), Alarm | Stopwatch | Countdown
 * segments and the selected tab's content, which lives in
 * {@link AlarmScreen} and {@link TimerScreen}.
 */
public final class ClockScreen {
    private ClockScreen() {}

    static final int ALARM = 0;
    static final int STOPWATCH = 1;
    static final int COUNTDOWN = 2;
    private static final int TABS = 3;

    private static final String SELECTOR = "clockTab";

    /**
     * Segment tapped since this screen was opened, else -1. Lets an
     * in-place rebuild (theme, font size, sound pick) stay on the tab
     * being viewed rather than the one the screen was opened on.
     */
    private static int picked = -1;

    /** A fresh navigation: the opener's tab applies again. */
    static void forgetPicked() {
        picked = -1;
    }

    /** Screen builder for "stopwatch" links. */
    static Runnable openStopwatch(MainActivity a, LinearLayout root) {
        return build(a, root, STOPWATCH);
    }

    static String title(boolean ar) {
        return ar ? "الساعة" : "Clock";
    }

    private static String label(boolean ar, int tab) {
        if (tab == ALARM) return Alarms.tr(ar, "title");
        if (tab == STOPWATCH) return ar ? "ساعة الإيقاف" : "Stopwatch";
        return ar ? "العدّ التنازلي" : "Countdown";
    }

    private static final class State {
        MainActivity a;
        boolean ar;
        int tab;
        LinearLayout segments, panel;
        final Button[] buttons = new Button[TABS];
        Runnable cleanup;
    }

    static Runnable build(final MainActivity a, LinearLayout root, int openOn) {
        final State s = new State();
        s.a = a;
        s.ar = CurrencyScreen.arabic();
        s.tab = picked >= 0 ? picked : openOn;

        // Direction is set per piece, not on root: the stopwatch and
        // countdown content keeps the direction it has always had.
        LinearLayout header = Ui.toolHeader(a, "clock", Ui.title(a, title(s.ar)));
        direction(header, s.ar);
        root.addView(header);

        final TextView timeTv = TimerScreen.mono(a, "", 44, Ui.TEXT);
        final TextView dateTv = Ui.text(a, "", 14, Ui.MUTED, false);
        dateTv.setGravity(Gravity.CENTER);
        View top = topSection(s, timeTv, dateTv);
        root.addView(top);
        Tour.mark(top, "clock.top");
        View tabs = segments(s);
        root.addView(tabs);
        Tour.mark(tabs, "clock.tabs");

        s.panel = Ui.column(a);
        s.panel.setClipChildren(false);
        root.addView(s.panel, Ui.matchWrap());
        show(s, 0);

        // Live clock, on each second boundary.
        final Handler handler = new Handler(Looper.getMainLooper());
        final boolean h24 = TimeFmt.is24(a);
        final Runnable tick = new Runnable() {
            public void run() {
                long now = System.currentTimeMillis();
                // Nobody can see it while the window is hidden: skip the work.
                if (timeTv.length() == 0 || !timeTv.isAttachedToWindow()
                        || timeTv.getWindowVisibility() == View.VISIBLE) {
                    timeTv.setText(TimeFmt.withSeconds(h24, now, s.ar));
                    Calendar today = Calendar.getInstance();
                    TimerScreen.setIfChanged(dateTv, s.ar
                            ? TimeFmt.arabicDate(today)
                            : MainActivity.prettyDate(today));
                }
                handler.postDelayed(this, 1000 - now % 1000 + 20);
            }
        };
        tick.run();

        return () -> {
            handler.removeCallbacks(tick);
            if (s.cleanup != null) s.cleanup.run();
            s.cleanup = null;
        };
    }

    /**
     * Time and date beside the two ringing settings: one column on
     * phones and at large font, side by side when there is room.
     */
    private static View topSection(final State s, TextView timeTv, TextView dateTv) {
        final MainActivity a = s.a;
        final LinearLayout card = Ui.card(a);
        card.setBackground(Ui.glassTint(a, 24, Ui.TEAL));
        direction(card, s.ar);

        final LinearLayout clock = Ui.column(a);
        clock.addView(timeTv, Ui.matchWrap());
        clock.addView(dateTv, Ui.matchWrap());
        card.addView(clock);

        final boolean stack = Ui.largeFont(a);
        final LinearLayout tiles = stack ? Ui.column(a) : Ui.row(a);
        tiles.setBaselineAligned(false);
        View sound = pick(s, "bell", s.ar ? "صوت التنبيه" : "Alarm sound",
                AlarmSounds.nameFor(Reminders.defaultSound(a), s.ar),
                v -> TimerScreen.pickDefaultSound(a));
        final View pattern = pick(s, "timer",
                s.ar ? "نمط الاهتزاز" : "Pattern",
                Countdowns.vibrationNameFor(Reminders.clockVibration(a)),
                v -> TimerScreen.pickDefaultVibration(a));
        pattern.setAlpha(Reminders.isVibrationOn(a) ? 1f : 0.55f);
        tiles.addView(sound, pickLp(a, stack, true));
        tiles.addView(pattern, pickLp(a, stack, false));

        final LinearLayout picks = Ui.column(a);
        picks.addView(tiles, Ui.matchWrap());
        LinearLayout.LayoutParams swLp = Ui.matchWrap();
        swLp.topMargin = Ui.dp(a, 8);
        picks.addView(vibrationSwitch(s, pattern), swLp);
        card.addView(picks);

        arrange(a, card, clock, picks, 0);
        // Rotation doesn't rebuild screens, so re-flow on width change.
        card.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (r - l != or - ol) {
                v.post(() -> arrange(a, card, clock, picks, r - l));
            }
        });
        return card;
    }

    /** Vibration on/off for alarms and countdowns; the whole row taps. */
    private static View vibrationSwitch(final State s, final View pattern) {
        final MainActivity a = s.a;
        LinearLayout row = Ui.row(a);
        row.setBackground(Ui.glassBg(a, Ui.R_CONTROL));
        int side = Ui.dp(a, 12);
        row.setPadding(side, Ui.dp(a, 2), side, Ui.dp(a, 2));
        String name = s.ar ? "الاهتزاز" : "Vibration";
        TextView nameTv = Ui.text(a, name, 15, Ui.TEXT, true);
        row.addView(nameTv, Ui.weight(1f));
        final AlarmViews.Toggle toggle =
                new AlarmViews.Toggle(a, Reminders.isVibrationOn(a));
        toggle.setContentDescription(name);
        toggle.setListener(on -> {
            Reminders.setVibrationOn(a, on);
            pattern.setAlpha(on ? 1f : 0.55f);
            // Countdown cards mark their pattern when muted.
            if (s.tab == COUNTDOWN) show(s, 0);
        });
        row.addView(toggle, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
        row.setOnClickListener(v -> toggle.performClick());
        // One switch for screen readers, not a row and a switch.
        row.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return row;
    }

    private static void arrange(MainActivity a, LinearLayout card,
                                View clock, View picks, int widthPx) {
        boolean wide = !Ui.largeFont(a) && widthPx >= Ui.dp(a, 600);
        card.setOrientation(wide ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams clp = wide ? Ui.weight(1f) : Ui.matchWrap();
        LinearLayout.LayoutParams plp = wide ? Ui.weight(1.2f) : Ui.matchWrap();
        if (wide) plp.setMarginStart(Ui.dp(a, 16));
        else plp.topMargin = Ui.dp(a, 12);
        clock.setLayoutParams(clp);
        picks.setLayoutParams(plp);
    }

    private static LinearLayout.LayoutParams pickLp(MainActivity a,
                                                    boolean stack, boolean first) {
        LinearLayout.LayoutParams lp = stack ? Ui.matchWrap() : Ui.weight(1f);
        if (!stack) lp.height = LinearLayout.LayoutParams.MATCH_PARENT;
        if (first) {
            if (stack) lp.bottomMargin = Ui.dp(a, 8);
            else lp.setMarginEnd(Ui.dp(a, 8));
        }
        return lp;
    }

    /** One tappable setting: icon and name over the current choice. */
    private static View pick(State s, String icon, String name, String value,
                             View.OnClickListener onClick) {
        MainActivity a = s.a;
        LinearLayout box = Ui.column(a);
        box.setBackground(Ui.glassBg(a, Ui.R_CONTROL));
        int side = Ui.dp(a, 12);
        box.setPadding(side, Ui.dp(a, 10), side, Ui.dp(a, 10));
        LinearLayout head = Ui.row(a);
        head.addView(Icons.make(a, icon, Ui.TEAL, 16));
        TextView nameTv = Ui.text(a, name, 12, Ui.TEAL, true);
        nameTv.setPaddingRelative(Ui.dp(a, 6), 0, 0, 0);
        head.addView(nameTv, Ui.weight(1f));
        box.addView(head);
        TextView valueTv = Ui.text(a, value, 15, Ui.TEXT, true);
        valueTv.setPadding(0, Ui.dp(a, 3), 0, 0);
        box.addView(valueTv);
        box.setClickable(true);
        box.setFocusable(true);
        box.setContentDescription(name + ": " + value);
        box.setOnClickListener(onClick);
        Ui.pressFeedback(box);
        return box;
    }

    /** Glass pill holding two equal segments; the accent pill slides. */
    private static View segments(final State s) {
        MainActivity a = s.a;
        s.segments = Ui.row(a);
        direction(s.segments, s.ar);
        s.segments.setBackground(Ui.glassBg(a, 999));
        int pad = Ui.dp(a, 4);
        s.segments.setPadding(pad, pad, pad, pad);
        for (int i = 0; i < TABS; i++) {
            final int tab = i;
            Button b = Ui.chip(a, label(s.ar, tab), false);
            // Three labels share the width: shrink to fit, never clip.
            b.setEllipsize(null);
            int side = Ui.dp(a, 4);
            b.setPadding(side, 0, side, 0);
            float scale = Math.max(1f, Ui.fontScale(a));
            b.setAutoSizeTextTypeUniformWithConfiguration(9,
                    Math.round(14 * scale), 1, TypedValue.COMPLEX_UNIT_DIP);
            b.setOnClickListener(v -> {
                if (s.tab == tab) return;
                int step = tab > s.tab ? 1 : -1;
                s.tab = tab;
                picked = tab;
                Ui.armSelector(SELECTOR);
                paint(s);
                Motion.tick(v);
                show(s, s.ar ? -step : step);
            });
            s.buttons[i] = b;
            s.segments.addView(b, new LinearLayout.LayoutParams(0, Ui.dp(a,
                    48 * Math.max(1f, Ui.fontScale(a))), 1f));
        }
        paint(s);
        LinearLayout.LayoutParams lp = Ui.matchWrap();
        lp.bottomMargin = Ui.dp(a, 14);
        s.segments.setLayoutParams(lp);
        return s.segments;
    }

    private static void paint(State s) {
        for (int i = 0; i < TABS; i++) {
            Button b = s.buttons[i];
            boolean on = i == s.tab;
            b.setBackground(on ? Ui.accentGradient(s.a, 999) : new ColorDrawable(0));
            b.setTextColor(on ? Ui.ON_ACCENT : Ui.MUTED);
            b.setSelected(on);
        }
        Ui.slideSelector(s.segments, SELECTOR, s.buttons[s.tab], new ColorDrawable(0));
    }

    /**
     * Swap in the selected tab. The outgoing tab is cleaned up while
     * still attached, so its timers and listeners are really removed.
     *
     * @param from side the content slides in from: 1 right, -1 left, 0 none
     */
    private static void show(State s, int from) {
        if (s.cleanup != null) s.cleanup.run();
        s.cleanup = null;
        s.panel.removeAllViews();
        LinearLayout page = Ui.column(s.a);
        page.setClipChildren(false);
        s.cleanup = s.tab == ALARM ? AlarmScreen.buildContent(s.a, page)
                : s.tab == STOPWATCH ? TimerScreen.buildStopwatch(s.a, page)
                : TimerScreen.buildCountdowns(s.a, page);
        s.panel.addView(page, Ui.matchWrap());
        if (from != 0 && !Motion.reducedMotion(s.a)) {
            page.setAlpha(0f);
            page.setTranslationX(from * Ui.dp(s.a, 32));
            Motion.to(page, 1f, 0f, Float.NaN, Float.NaN, MotionLogic.SNAPPY);
        }
    }

    private static void direction(View v, boolean ar) {
        v.setLayoutDirection(ar ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
    }
}
