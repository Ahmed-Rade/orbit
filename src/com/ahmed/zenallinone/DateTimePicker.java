package com.ahmed.zenallinone;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

/**
 * Glass picker: date + time (two steps), date only, or time only. 12h or
 * 24h per TimeFmt, Monday-first like CalendarScreen. Past values stay selectable (tasks
 * may be overdue) but are flagged; callers keep their own validation.
 */
final class DateTimePicker {
    private static final String[] DOWS = {"Mo", "Tu", "We", "Th", "Fr", "Sa", "Su"};

    private final Activity a;
    private Consumer<Long> onPicked;
    private OnDate onDate;
    private IntConsumer onMinutes;
    private final boolean h24;
    private Button amChip, pmChip;
    private int year, month, day, hour, minute;
    private int viewYear, viewMonth;
    private boolean timeStep = false;
    private LinearLayout body, footer;
    private TextView status;
    private Button dateTab, timeTab;
    private Dialog dialog;

    private DateTimePicker(Activity a, long initial, Consumer<Long> onPicked) {
        this.a = a;
        this.h24 = TimeFmt.is24(a);
        this.onPicked = onPicked;
        Calendar c = Calendar.getInstance();
        if (initial > 0) {
            c.setTimeInMillis(initial);
        } else {
            c.add(Calendar.HOUR_OF_DAY, 1);
            c.set(Calendar.MINUTE, 0);
        }
        take(c);
    }

    static void show(Activity a, long initial, Consumer<Long> onPicked) {
        if (!GlassDialog.live(a)) return;
        new DateTimePicker(a, initial, onPicked).open();
    }

    interface OnDate { void set(int year, int month, int day); }

    /** Date only (calendar event start/end date). */
    static void showDate(Activity a, Calendar initial, OnDate onDate) {
        if (!GlassDialog.live(a)) return;
        DateTimePicker p = new DateTimePicker(a, initial.getTimeInMillis(), null);
        p.onDate = onDate;
        p.open();
    }

    /** Time only, as minutes from midnight (calendar event start/end). */
    static void showTime(Activity a, int initialMinutes, IntConsumer onMinutes) {
        if (!GlassDialog.live(a)) return;
        DateTimePicker p = new DateTimePicker(a, 0, null);
        p.hour = initialMinutes / 60;
        p.minute = initialMinutes % 60;
        p.onMinutes = onMinutes;
        p.timeStep = true;
        p.open();
    }

    private boolean both() {
        return onDate == null && onMinutes == null;
    }

    private void take(Calendar c) {
        year = c.get(Calendar.YEAR);
        month = c.get(Calendar.MONTH);
        day = c.get(Calendar.DAY_OF_MONTH);
        hour = c.get(Calendar.HOUR_OF_DAY);
        minute = c.get(Calendar.MINUTE);
        viewYear = year;
        viewMonth = month;
    }

    private static Calendar at(int y, int m, int d, int h, int min) {
        Calendar c = Calendar.getInstance();
        c.clear(); // zeroes seconds and millis
        c.set(y, m, d, h, min);
        return c;
    }

    private long millis() {
        return at(year, month, day, hour, minute).getTimeInMillis();
    }

    private String format(String pattern, Calendar c) {
        return new SimpleDateFormat(pattern, Locale.ENGLISH).format(c.getTime());
    }

    private void open() {
        LinearLayout root = Ui.column(a);
        TextView title = Ui.text(a, onDate != null ? "Date"
                : onMinutes != null ? "Time" : "Date & time", 20, Ui.TEXT, true);
        title.setPadding(Ui.dp(a, 4), 0, 0, Ui.dp(a, 12));
        root.addView(title);

        LinearLayout tabs = Ui.row(a);
        dateTab = Ui.chip(a, "", true);
        dateTab.setOnClickListener(v -> step(false));
        tabs.addView(dateTab);
        timeTab = Ui.chip(a, "", false);
        timeTab.setOnClickListener(v -> step(true));
        tabs.addView(timeTab);
        if (both()) root.addView(Ui.scrollRow(a, tabs));

        status = Ui.text(a, "", 12.5f, Ui.MUTED, false);
        status.setPadding(Ui.dp(a, 4), Ui.dp(a, 8), 0, Ui.dp(a, 8));
        if (both()) root.addView(status);

        // Body scrolls when tall (large font); buttons stay pinned.
        ScrollView scroll = new ScrollView(a);
        body = Ui.column(a);
        scroll.addView(body, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams slp = Ui.matchWrap();
        slp.weight = 1f;
        root.addView(scroll, slp);

        footer = Ui.row(a);
        footer.setPadding(0, Ui.dp(a, 12), 0, 0);
        root.addView(footer, Ui.matchWrap());

        render();
        dialog = GlassDialog.custom(a, root);
        // Narrower side padding so seven day cells stay about 44dp wide.
        if (root.getParent() instanceof View) {
            int side = Ui.dp(a, 12), end = Ui.dp(a, 20);
            ((View) root.getParent()).setPadding(side, end, side, end);
        }
    }

    private void step(boolean time) {
        InputMethodManager imm = (InputMethodManager)
                a.getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null && body.getWindowToken() != null) {
            imm.hideSoftInputFromWindow(body.getWindowToken(), 0);
        }
        timeStep = time;
        Ui.armSelector("pickerStep");
        render();
    }

    private void render() {
        Ui.styleChip(dateTab, !timeStep);
        Ui.styleChip(timeTab, timeStep);
        Ui.slideSelector((android.view.ViewGroup) dateTab.getParent(), "pickerStep",
                timeStep ? timeTab : dateTab, Ui.chipIdle(a));
        updateLabels();
        body.removeAllViews();
        if (timeStep) buildTime(); else buildDate();

        footer.removeAllViews();
        Button cancel = Ui.button(a, "Cancel", false);
        cancel.setOnClickListener(v -> dialog.dismiss());
        LinearLayout.LayoutParams clp = Ui.weight(1f);
        clp.rightMargin = Ui.dp(a, 10);
        footer.addView(cancel, clp);
        Button ok = Ui.button(a, !both() || timeStep ? "Set" : "Next", true);
        ok.setOnClickListener(v -> {
            if (both() && !timeStep) { step(true); return; }
            dialog.dismiss();
            if (onDate != null) onDate.set(year, month, day);
            else if (onMinutes != null) onMinutes.accept(hour * 60 + minute);
            else onPicked.accept(millis());
        });
        footer.addView(ok, Ui.weight(1f));
    }

    private void updateLabels() {
        Calendar c = at(year, month, day, hour, minute);
        dateTab.setText(format("EEE d MMM", c));
        timeTab.setText(TimeFmt.time(h24, c.getTimeInMillis()));
        long left = c.getTimeInMillis() - System.currentTimeMillis();
        status.setText(left > 0 ? "In " + Countdowns.formatClockDuration(left)
                : "That time is in the past");
        status.setTextColor(left > 0 ? Ui.MUTED : Ui.RED);
    }

    // ---- Date step ----

    private void buildDate() {
        LinearLayout quick = Ui.row(a);
        quick.addView(quickChip("Today", () -> setDay(0)));
        quick.addView(quickChip("Tomorrow", () -> setDay(1)));
        if (both()) quick.addView(quickChip("+1h", () -> {
            Calendar c = Calendar.getInstance();
            c.add(Calendar.HOUR_OF_DAY, 1);
            take(c);
        }));
        body.addView(Ui.scrollRow(a, quick));
        body.addView(Ui.spacer(a, 8));

        Calendar first = at(viewYear, viewMonth, 1, 12, 0);
        body.addView(navRow(format("MMMM", first), "month", Calendar.MONTH));
        body.addView(navRow(String.valueOf(viewYear), "year", Calendar.YEAR));
        body.addView(Ui.spacer(a, 8));

        LinearLayout head = Ui.row(a);
        for (String d : DOWS) {
            TextView t = Ui.text(a, d, 12, Ui.MUTED, true);
            t.setGravity(Gravity.CENTER);
            t.setSingleLine(true);
            head.addView(t, Ui.weight(1f));
        }
        body.addView(head);

        int lead = (first.get(Calendar.DAY_OF_WEEK) + 5) % 7; // Mon = 0
        int days = first.getActualMaximum(Calendar.DAY_OF_MONTH);
        Calendar now = Calendar.getInstance();
        Calendar today = at(now.get(Calendar.YEAR), now.get(Calendar.MONTH),
                now.get(Calendar.DAY_OF_MONTH), 12, 0);
        // 44dp floor; grows with font scale so numbers never clip.
        int height = Ui.dp(a, Math.max(44f, 22f + 18f * Ui.fontScale(a)));
        LinearLayout week = null;
        int cells = (lead + days + 6) / 7 * 7;
        for (int i = 0; i < cells; i++) {
            if (i % 7 == 0) {
                week = Ui.row(a);
                body.addView(week);
            }
            final int d = i - lead + 1;
            LinearLayout.LayoutParams lp =
                    new LinearLayout.LayoutParams(0, height, 1f);
            if (d < 1 || d > days) {
                week.addView(new View(a), lp);
                continue;
            }
            Calendar date = at(viewYear, viewMonth, d, 12, 0);
            boolean selected = viewYear == year && viewMonth == month && d == day;
            boolean isToday = date.getTimeInMillis() == today.getTimeInMillis();
            TextView cell = Ui.text(a, String.valueOf(d), 15,
                    selected ? Ui.ON_ACCENT
                            : date.before(today) ? Ui.FAINT : Ui.TEXT,
                    selected || isToday);
            cell.setGravity(Gravity.CENTER);
            cell.setSingleLine(true);
            if (selected) cell.setBackground(Ui.accentGradient(a, 14));
            else if (isToday) cell.setBackground(Ui.selectedBg(a, 14, Ui.TEAL));
            cell.setContentDescription(format("EEEE d MMMM yyyy", date));
            cell.setSelected(selected);
            cell.setClickable(true);
            cell.setFocusable(true);
            Ui.pressFeedback(cell);
            cell.setOnClickListener(v -> {
                year = viewYear;
                month = viewMonth;
                day = d;
                Motion.tick(v);
                render();
            });
            week.addView(cell, lp);
        }
    }

    private void setDay(int offset) {
        Calendar c = Calendar.getInstance();
        c.add(Calendar.DAY_OF_MONTH, offset);
        year = viewYear = c.get(Calendar.YEAR);
        month = viewMonth = c.get(Calendar.MONTH);
        day = c.get(Calendar.DAY_OF_MONTH);
    }

    private Button quickChip(String label, Runnable action) {
        Button b = Ui.chip(a, label, false);
        b.setOnClickListener(v -> {
            action.run();
            render();
        });
        return b;
    }

    private LinearLayout navRow(String label, String unit, int field) {
        LinearLayout row = Ui.row(a);
        row.addView(arrow(false, "Previous " + unit, () -> shift(field, -1)));
        TextView t = Ui.text(a, label, 16, Ui.TEXT, true);
        t.setGravity(Gravity.CENTER);
        row.addView(t, Ui.weight(1f));
        row.addView(arrow(true, "Next " + unit, () -> shift(field, 1)));
        LinearLayout.LayoutParams lp = Ui.matchWrap();
        lp.topMargin = Ui.dp(a, 4);
        row.setLayoutParams(lp);
        return row;
    }

    private void shift(int field, int by) {
        Calendar c = at(viewYear, viewMonth, 1, 12, 0);
        c.add(field, by);
        viewYear = c.get(Calendar.YEAR);
        viewMonth = c.get(Calendar.MONTH);
        render();
        slideGrid(by > 0 ? 1 : -1);
    }

    /** Direction-aware month/year change: weekday header stays put. */
    private void slideGrid(int dir) {
        if (Motion.reducedMotion(a)) return;
        // quick, spacer, month, year, spacer, weekday head, then weeks
        for (int i = 6; i < body.getChildCount(); i++) {
            View week = body.getChildAt(i);
            week.setAlpha(0f);
            week.setTranslationX(dir * Ui.dp(a, 24));
            Motion.to(week, 1f, 0f, Float.NaN, Float.NaN, MotionLogic.SNAPPY);
        }
    }

    private FrameLayout arrow(boolean next, String desc, Runnable action) {
        FrameLayout f = new FrameLayout(a);
        f.setBackground(Ui.glassBg(a, 14));
        f.setClickable(true);
        f.setFocusable(true);
        f.setContentDescription(desc);
        int size = Ui.dp(a, 44);
        f.setLayoutParams(new LinearLayout.LayoutParams(size, size));
        View icon = Icons.make(a, "back", Ui.TEAL, 20);
        if (next) icon.setRotation(180f);
        f.addView(icon, new FrameLayout.LayoutParams(
                Ui.dp(a, 20), Ui.dp(a, 20), Gravity.CENTER));
        Ui.pressFeedback(f);
        f.setOnClickListener(v -> action.run());
        return f;
    }

    // ---- Time step ----

    private void buildTime() {
        LinearLayout row = Ui.row(a);
        row.addView(spinner("Hour", h24 ? 23 : 12, false), Ui.weight(1f));
        TextView colon = Ui.text(a, ":", 28, Ui.MUTED, true);
        colon.setPadding(Ui.dp(a, 8), 0, Ui.dp(a, 8), 0);
        row.addView(colon);
        row.addView(spinner("Minute", 59, true), Ui.weight(1f));
        body.addView(row);
        body.addView(Ui.spacer(a, 12));

        if (!h24) {
            LinearLayout half = Ui.row(a);
            amChip = Ui.chip(a, "AM", hour < 12);
            amChip.setOnClickListener(v -> setPm(false));
            half.addView(amChip);
            pmChip = Ui.chip(a, "PM", hour >= 12);
            pmChip.setOnClickListener(v -> setPm(true));
            half.addView(pmChip);
            body.addView(Ui.scrollRow(a, half));
            body.addView(Ui.text(a, "12 AM is midnight \u00b7 12 PM is noon",
                    12, Ui.MUTED, false));
            body.addView(Ui.spacer(a, 12));
        }

        LinearLayout quick = Ui.row(a);
        for (int m : new int[]{0, 15, 30, 45}) {
            quick.addView(quickChip(String.format(Locale.US, ":%02d", m),
                    () -> minute = m));
        }
        body.addView(Ui.scrollRow(a, quick));
    }

    private void setPm(boolean pm) {
        hour = hour % 12 + (pm ? 12 : 0);
        Ui.armSelector("amPm");
        styleHalf();
        updateLabels();
    }

    private void styleHalf() {
        if (h24 || amChip == null) return;
        Ui.styleChip(amChip, hour < 12);
        Ui.styleChip(pmChip, hour >= 12);
        Ui.slideSelector((android.view.ViewGroup) amChip.getParent(), "amPm",
                hour < 12 ? amChip : pmChip, Ui.chipIdle(a));
    }

    private String shown(boolean isMinute) {
        return two(isMinute ? minute : h24 ? hour : TimeFmt.hour12(hour));
    }

    /** +, typeable value, minus. Wraps around; never changes the date. */
    private LinearLayout spinner(String name, int max, boolean isMinute) {
        LinearLayout col = Ui.column(a);
        EditText field = Ui.input(a, name, false);
        field.setInputType(InputType.TYPE_CLASS_NUMBER);
        field.setFilters(new InputFilter[]{new InputFilter.LengthFilter(2)});
        field.setGravity(Gravity.CENTER);
        field.setTextSize(28);
        field.setSelectAllOnFocus(true);
        field.setContentDescription(name);
        field.setText(shown(isMinute));
        field.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int st, int c, int n) {}
            public void onTextChanged(CharSequence s, int st, int b, int n) {}
            public void afterTextChanged(Editable s) {
                int value;
                try { value = Integer.parseInt(s.toString()); }
                catch (NumberFormatException e) { return; }
                if (value > max) { // rewrite so screen matches the value
                    s.replace(0, s.length(), String.valueOf(max));
                    return;
                }
                if (isMinute) {
                    minute = value;
                } else if (h24) {
                    hour = value;
                } else {
                    if (value == 0 && s.length() == 2) {
                        s.replace(0, 2, "12");
                        return;
                    }
                    hour = value % 12 + (hour >= 12 ? 12 : 0);
                }
                updateLabels();
            }
        });

        col.addView(nudge("+", "Increase " + name, field, isMinute, 1));
        LinearLayout.LayoutParams lp = Ui.matchWrap();
        lp.topMargin = lp.bottomMargin = Ui.dp(a, 8);
        col.addView(field, lp);
        col.addView(nudge("\u2212", "Decrease " + name, field, isMinute, -1));
        TextView label = Ui.text(a, name, 12, Ui.MUTED, false);
        label.setGravity(Gravity.CENTER);
        label.setPadding(0, Ui.dp(a, 6), 0, 0);
        col.addView(label);
        return col;
    }

    private Button nudge(String glyph, String desc, EditText field,
                         boolean isMinute, int by) {
        Button b = Ui.button(a, glyph, false);
        b.setContentDescription(desc);
        b.setLayoutParams(Ui.matchWrap());
        b.setOnClickListener(v -> {
            if (isMinute) {
                minute = (minute + by + 60) % 60;
                field.setText(shown(true));
            } else {
                // Step the 24h value so AM/PM flips at noon and midnight.
                int next = (hour + by + 24) % 24;
                field.setText(two(h24 ? next : TimeFmt.hour12(next)));
                hour = next;
                styleHalf();
                updateLabels();
            }
            Motion.tick(v);
        });
        return b;
    }

    private static String two(int v) {
        return String.format(Locale.US, "%02d", v);
    }
}
