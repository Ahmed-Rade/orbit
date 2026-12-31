package com.ahmed.zenallinone;

import android.app.Dialog;
import android.os.Handler;
import android.os.Looper;
import android.text.InputFilter;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.List;
import java.util.TimeZone;

/**
 * Orbit · Ahmed Radi
 *
 * Wake-up alarm tool: next-alarm summary, alarm cards and editor.
 * Model and time maths live in {@link Alarms}. Every change is applied
 * to a fresh Store read, keeping fields this screen doesn't know about.
 */
public final class AlarmScreen {
    private AlarmScreen() {}

    private static final class Screen {
        MainActivity a;
        boolean ar, h24;
        LinearLayout list;
        TextView nextTv, leftTv;
        int columns;
        String seen; // stored alarms as last shown
    }

    private static boolean arabic() {
        return CurrencyScreen.arabic();
    }

    /** Opens the Clock tool on its Alarm tab (links, tour, widgets). */
    public static Runnable build(final MainActivity a, LinearLayout root) {
        return ClockScreen.build(a, root, ClockScreen.ALARM);
    }

    /** The Alarm tab's content; {@link ClockScreen} owns the header. */
    static Runnable buildContent(final MainActivity a, LinearLayout root) {
        final Screen s = new Screen();
        s.a = a;
        s.ar = arabic();
        s.h24 = TimeFmt.is24(a);
        direction(root, s.ar);
        root.addView(Ui.subtitle(a, Alarms.tr(s.ar, "subtitle")));

        LinearLayout hero = Ui.card(a);
        hero.setBackground(Ui.glassTint(a, 24, Ui.AMBER));
        LinearLayout heroRow = Ui.row(a);
        heroRow.addView(badge(a, 60, 32));
        LinearLayout text = Ui.column(a);
        text.addView(Ui.text(a, Alarms.tr(s.ar, "next"), 12, Ui.AMBER, true));
        s.nextTv = Ui.text(a, "", 24, Ui.TEXT, true);
        text.addView(s.nextTv);
        s.leftTv = Ui.text(a, "", 14, Ui.MUTED, false);
        text.addView(s.leftTv);
        heroRow.addView(text, Ui.weight(1f));
        hero.addView(heroRow);
        root.addView(hero);

        Button add = Ui.button(a, Alarms.tr(s.ar, "add"), true);
        add.setLayoutParams(Ui.matchWrap());
        add.setOnClickListener(v -> showEditor(s, null));
        root.addView(add);
        root.addView(Ui.spacer(a, 14));

        s.list = Ui.column(a);
        s.list.setLayoutParams(Ui.matchWrap());
        root.addView(s.list);
        // Rotation doesn't rebuild screens, so re-flow when the width changes.
        s.list.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (r - l != or - ol && columnsFor(s, r - l) != s.columns) {
                v.post(() -> fill(s, -1));
            }
        });
        fill(s, -1);

        // Summary stays current: each minute boundary, and on return.
        final Handler handler = new Handler(Looper.getMainLooper());
        final Runnable tick = new Runnable() {
            public void run() {
                handler.removeCallbacks(this);
                // A ring-once alarm may have switched itself off.
                if (!a.store.alarms().toString().equals(s.seen)) fill(s, -1);
                refreshNext(s, false);
                handler.postDelayed(this, 60_000 - System.currentTimeMillis() % 60_000 + 50);
            }
        };
        tick.run();
        final ViewTreeObserver.OnWindowFocusChangeListener focus = has -> {
            if (has) tick.run();
        };
        s.list.getViewTreeObserver().addOnWindowFocusChangeListener(focus);
        return () -> {
            handler.removeCallbacks(tick);
            s.list.getViewTreeObserver().removeOnWindowFocusChangeListener(focus);
        };
    }

    private static void direction(View v, boolean ar) {
        v.setLayoutDirection(ar ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
    }

    private static LinearLayout badge(MainActivity a, int sizeDp, int iconDp) {
        LinearLayout circle = Ui.column(a);
        circle.setGravity(Gravity.CENTER);
        int[] tint = Ui.toolTint("alarm");
        circle.setBackground(Ui.shape(tint[1], 999, a));
        circle.addView(Icons.make(a, "alarm", tint[0], iconDp));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                Ui.dp(a, sizeDp), Ui.dp(a, sizeDp));
        lp.setMarginEnd(Ui.dp(a, 16));
        circle.setLayoutParams(lp);
        return circle;
    }

    private static List<Alarms.Alarm> load(MainActivity a) {
        return Alarms.parse(a.store.alarms().toString());
    }

    private static Alarms.Upcoming upcoming(MainActivity a, long now, TimeZone tz) {
        return Alarms.next(load(a), now, tz, Reminders.alarmSnoozes(a));
    }

    private static void refreshNext(Screen s, boolean animate) {
        // animate = the user's own change: keep its card animations.
        if (animate) s.seen = s.a.store.alarms().toString();
        long now = System.currentTimeMillis();
        TimeZone tz = TimeZone.getDefault();
        Alarms.Upcoming up = upcoming(s.a, now, tz);
        String text = Alarms.summary(s.ar, s.h24, up, now, tz);
        boolean changed = !text.contentEquals(s.nextTv.getText());
        s.nextTv.setText(text);
        s.leftTv.setText(up == null ? "" : Alarms.timeLeft(s.ar, now, up.at)
                + (up.alarm.label.isEmpty() ? "" : " \u00b7 " + up.alarm.label));
        s.leftTv.setVisibility(up == null ? View.GONE : View.VISIBLE);
        if (animate && changed) Ui.bounce(s.nextTv);
    }

    /** Two columns on wide (landscape) layouts, more room needed at large font. */
    private static int columnsFor(Screen s, int widthPx) {
        return widthPx >= Ui.dp(s.a, Ui.largeFont(s.a) ? 760 : 600) ? 2 : 1;
    }

    private static void fill(Screen s, long enterId) {
        MainActivity a = s.a;
        s.list.removeAllViews();
        s.seen = a.store.alarms().toString();
        s.columns = columnsFor(s, s.list.getWidth());
        List<Alarms.Alarm> alarms = load(a);
        if (alarms.isEmpty()) {
            s.list.addView(Ui.emptyState(a, "alarm", Alarms.tr(s.ar, "empty")));
            return;
        }
        LinearLayout row = null;
        for (int i = 0; i < alarms.size(); i++) {
            Alarms.Alarm alarm = alarms.get(i);
            View card = alarmCard(s, alarm);
            if (s.columns == 1) {
                s.list.addView(card);
            } else {
                if (i % 2 == 0) {
                    row = Ui.row(a);
                    row.setGravity(Gravity.TOP);
                    row.setBaselineAligned(false);
                    s.list.addView(row, Ui.matchWrap());
                }
                LinearLayout.LayoutParams lp = Ui.weight(1f);
                lp.bottomMargin = Ui.dp(a, 14);
                if (i % 2 == 0) lp.setMarginEnd(Ui.dp(a, 14));
                row.addView(card, lp);
                // A lone last card keeps half width.
                if (i == alarms.size() - 1 && i % 2 == 0) {
                    row.addView(new View(a), Ui.weight(1f));
                }
            }
            if (alarm.id == enterId) Motion.enter(card, 0);
        }
    }

    private static LinearLayout alarmCard(final Screen s, final Alarms.Alarm alarm) {
        final MainActivity a = s.a;
        final LinearLayout card = Ui.card(a);
        final String time = Alarms.formatTime(s.ar, s.h24, alarm.hour, alarm.minute);

        LinearLayout top = Ui.row(a);
        final LinearLayout words = Ui.column(a);
        TextView timeTv = Ui.text(a, time, 40, Ui.TEXT, true);
        timeTv.setFontFeatureSettings("tnum");
        Ui.singleLine(timeTv);
        timeTv.setEllipsize(null);
        timeTv.setAutoSizeTextTypeUniformWithConfiguration(20, 40, 2,
                android.util.TypedValue.COMPLEX_UNIT_SP);
        // Autosizing text needs a fixed height.
        words.addView(timeTv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                Ui.dp(a, 50 * Math.max(1f, Ui.fontScale(a)))));
        if (!alarm.label.isEmpty()) {
            TextView labelTv = Ui.text(a, alarm.label, 16, Ui.MUTED, false);
            labelTv.setMaxLines(2);
            labelTv.setEllipsize(TextUtils.TruncateAt.END);
            words.addView(labelTv);
        }
        top.addView(words, Ui.weight(1f));
        final AlarmViews.Toggle toggle = new AlarmViews.Toggle(a, alarm.on);
        toggle.setContentDescription(time + " " + alarm.label);
        LinearLayout.LayoutParams tlp = Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.setMarginStart(Ui.dp(a, 12));
        top.addView(toggle, tlp);
        card.addView(top);
        card.addView(Ui.spacer(a, 10));

        final int[] days = {alarm.days};
        final TextView repeatTv = Ui.text(a, Alarms.repeatText(s.ar, days[0]),
                13, Ui.MUTED, false);
        final View dayGrid = dayGrid(a, s.ar, days, () -> {
            update(a, alarm.id, "days", days[0]);
            repeatTv.setText(Alarms.repeatText(s.ar, days[0]));
            refreshNext(s, true);
        });
        card.addView(dayGrid, Ui.matchWrap());
        card.addView(Ui.spacer(a, 10));

        LinearLayout foot = Ui.row(a);
        foot.addView(repeatTv, Ui.weight(1f));
        Button edit = Ui.chip(a, Alarms.tr(s.ar, "editShort"), false);
        edit.setOnClickListener(v -> showEditor(s, alarm.id));
        foot.addView(edit);
        FrameLayout del = new FrameLayout(a);
        del.setBackground(Ui.glassBg(a, Ui.R_CONTROL));
        del.setClickable(true);
        del.setFocusable(true);
        del.setContentDescription(Alarms.tr(s.ar, "delete") + " " + time);
        del.addView(Icons.make(a, "trash", Ui.FAINT, 20),
                new FrameLayout.LayoutParams(Ui.dp(a, 20), Ui.dp(a, 20), Gravity.CENTER));
        Ui.pressFeedback(del);
        del.setOnClickListener(v -> GlassDialog.confirm(a, Alarms.tr(s.ar, "deleteQ"),
                Alarms.tr(s.ar, "removed") + " " + time,
                Alarms.tr(s.ar, "delete"), true, () -> {
                    a.store.saveAlarms(Store.removeById(a.store.alarms(), alarm.id));
                    Reminders.alarmChanged(a, alarm.id);
                    refreshNext(s, true);
                    Motion.out(card, () -> card.post(() -> fill(s, -1)));
                }));
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                Ui.dp(a, 48), Ui.dp(a, 48));
        dlp.setMarginStart(Ui.dp(a, 8));
        foot.addView(del, dlp);
        card.addView(foot);

        final Runnable look = () -> {
            card.setBackground(alarm.on ? Ui.selectedBg(a, 22, Ui.AMBER) : Ui.glassBg(a, 22));
            float alpha = alarm.on ? 1f : 0.55f;
            words.setAlpha(alpha);
            dayGrid.setAlpha(alpha);
        };
        look.run();
        toggle.setListener(on -> {
            alarm.on = on;
            update(a, alarm.id, "on", on);
            look.run();
            refreshNext(s, true);
        });
        card.setClickable(true);
        card.setOnClickListener(v -> showEditor(s, alarm.id));
        Ui.pressFeedback(card);
        return card;
    }

    /** Seven Mon-Sun toggles editing days[0] in place. */
    private static View dayGrid(final MainActivity a, final boolean ar,
                                final int[] days, final Runnable onChange) {
        // Narrowest comfortable cell; larger text wraps the week to 4 + 3.
        float scale = Math.max(1f, Math.min(1.5f, Ui.fontScale(a)));
        AlarmViews.DayGrid grid = new AlarmViews.DayGrid(a,
                Math.round((ar ? 46 : 34) * scale));
        for (int i = 0; i < 7; i++) {
            final int bit = 1 << i;
            final TextView cell = Ui.text(a, Alarms.dayName(ar, i), 13, Ui.MUTED, true);
            cell.setGravity(Gravity.CENTER);
            cell.setSingleLine(true);
            cell.setPadding(Ui.dp(a, 2), 0, Ui.dp(a, 2), 0);
            cell.setAutoSizeTextTypeUniformWithConfiguration(8, 14, 1,
                    android.util.TypedValue.COMPLEX_UNIT_SP);
            final Runnable paint = () -> {
                boolean on = (days[0] & bit) != 0;
                cell.setBackground(on ? Ui.accentGradient(a, Ui.R_CONTROL)
                        : Ui.glassBg(a, Ui.R_CONTROL));
                cell.setTextColor(on ? Ui.ON_ACCENT : Ui.MUTED);
                cell.setSelected(on);
            };
            paint.run();
            cell.setClickable(true);
            cell.setFocusable(true);
            Ui.pressFeedback(cell);
            cell.setOnClickListener(v -> {
                days[0] ^= bit;
                paint.run();
                Motion.pop(cell, 0.9f);
                Motion.tick(cell);
                onChange.run();
            });
            grid.addView(cell);
        }
        return grid;
    }

    private static void update(MainActivity a, long id, String key, Object value) {
        JSONArray all = a.store.alarms();
        JSONObject o = Store.findById(all, id);
        if (o == null) return;
        try { o.put(key, value); } catch (JSONException e) { return; }
        o.remove("rang");
        a.store.saveAlarms(all);
        Reminders.alarmChanged(a, id);
        if (o.optBoolean("on")) Reminders.maybeRequestNotificationPermission(a);
    }

    /** New alarm (id == null) or edit. Nothing persists until Save. */
    private static void showEditor(final Screen s, final Long id) {
        final MainActivity a = s.a;
        Alarms.Alarm old = null;
        if (id != null) {
            for (Alarms.Alarm x : load(a)) if (x.id == id) old = x;
            if (old == null) { fill(s, -1); return; }
        }
        final int hour = old == null ? 7 : old.hour;
        final int[] days = {old == null ? 0 : old.days};
        final boolean[] pm = {hour >= 12};

        LinearLayout content = Ui.column(a);
        direction(content, s.ar);
        ScrollView scroll = new ScrollView(a);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.addView(content, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        final AlarmViews.Wheel hours = new AlarmViews.Wheel(a,
                s.h24 ? 0 : 1, s.h24 ? 23 : 12,
                s.h24 ? hour : (hour + 11) % 12 + 1,
                s.h24 ? "%02d" : "%d", Alarms.tr(s.ar, "hour"));
        final AlarmViews.Wheel minutes = new AlarmViews.Wheel(a, 0, 59,
                old == null ? 0 : old.minute, "%02d", Alarms.tr(s.ar, "minute"));
        // Clock digits read hour-then-minute in both languages.
        LinearLayout wheels = Ui.row(a);
        direction(wheels, false);
        wheels.setGravity(Gravity.CENTER);
        int wheelW = Ui.dp(a, 96);
        wheels.addView(hours, new LinearLayout.LayoutParams(wheelW,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView colon = Ui.text(a, ":", 34, Ui.TEXT, true);
        colon.setPadding(Ui.dp(a, 8), 0, Ui.dp(a, 8), 0);
        wheels.addView(colon);
        wheels.addView(minutes, new LinearLayout.LayoutParams(wheelW,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        content.addView(wheels, Ui.matchWrap());

        if (!s.h24) {
            content.addView(Ui.spacer(a, 10));
            final LinearLayout half = Ui.row(a);
            half.setGravity(Gravity.CENTER);
            final Runnable[] paint = new Runnable[1];
            paint[0] = () -> {
                half.removeAllViews();
                for (boolean option : new boolean[]{false, true}) {
                    Button chip = Ui.chip(a, Alarms.tr(s.ar, option ? "pm" : "am"),
                            pm[0] == option);
                    chip.setOnClickListener(v -> {
                        pm[0] = option;
                        paint[0].run();
                    });
                    half.addView(chip);
                }
            };
            paint[0].run();
            content.addView(half, Ui.matchWrap());
        }

        content.addView(Ui.spacer(a, 16));
        final EditText label = Ui.input(a, Alarms.tr(s.ar, "label"), false);
        label.setFilters(new InputFilter[]{new InputFilter.LengthFilter(40)});
        label.setSingleLine(true);
        if (old != null) label.setText(old.label);
        content.addView(label, Ui.matchWrap());

        content.addView(Ui.spacer(a, 16));
        LinearLayout repeatHead = Ui.row(a);
        repeatHead.addView(Ui.text(a, Alarms.tr(s.ar, "repeat"), 14, Ui.TEXT, true),
                Ui.weight(1f));
        final TextView repeatTv = Ui.text(a, Alarms.repeatText(s.ar, days[0]),
                13, Ui.MUTED, false);
        repeatTv.setGravity(Gravity.END);
        repeatHead.addView(repeatTv, Ui.weight(2f));
        content.addView(repeatHead);
        content.addView(Ui.spacer(a, 8));
        content.addView(dayGrid(a, s.ar, days,
                () -> repeatTv.setText(Alarms.repeatText(s.ar, days[0]))), Ui.matchWrap());

        final Dialog dialog = GlassDialog.custom(a,
                Alarms.tr(s.ar, old == null ? "new" : "edit"), scroll);

        content.addView(Ui.spacer(a, 18));
        Button cancel = Ui.button(a, Alarms.tr(s.ar, "cancel"), false);
        cancel.setOnClickListener(v -> dialog.dismiss());
        Button save = Ui.button(a, Alarms.tr(s.ar, "save"), true);
        save.setOnClickListener(v -> {
            int h = s.h24 ? hours.getValue()
                    : hours.getValue() % 12 + (pm[0] ? 12 : 0);
            JSONArray all = a.store.alarms();
            JSONObject o = id == null ? null : Store.findById(all, id);
            long savedId = o == null ? Store.newId() : id;
            try {
                if (o == null) {
                    o = new JSONObject();
                    o.put("id", savedId);
                    all.put(o);
                }
                o.put("hour", h);
                o.put("minute", minutes.getValue());
                o.put("label", label.getText().toString().trim());
                o.put("days", days[0]);
                o.put("on", true);
                o.remove("rang");
            } catch (JSONException e) {
                return;
            }
            a.store.saveAlarms(all);
            Reminders.alarmChanged(a, savedId);
            Reminders.maybeRequestNotificationPermission(a);
            dialog.dismiss();
            fill(s, savedId);
            refreshNext(s, true);
        });
        boolean stack = Ui.largeFont(a);
        LinearLayout buttons = stack ? Ui.column(a) : Ui.row(a);
        LinearLayout.LayoutParams clp = stack ? Ui.matchWrap() : Ui.weight(1f);
        if (stack) clp.bottomMargin = Ui.dp(a, 10);
        else clp.setMarginEnd(Ui.dp(a, 10));
        buttons.addView(cancel, clp);
        buttons.addView(save, stack ? Ui.matchWrap() : Ui.weight(1f));
        content.addView(buttons);
    }
}
