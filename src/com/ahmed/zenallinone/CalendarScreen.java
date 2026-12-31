package com.ahmed.zenallinone;

import android.Manifest;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;

/**
 * Orbit calendar: Day / Week / Month / Year, swipe navigation, full event
 * editor with reminders, and opt-in phone-calendar sync (CalendarSync).
 *
 * Orbit events live in Store as {dateKey:[event]} with schema v2
 * {id,title,desc,startMin,endMin,allDay,reminderMin,source:"orbit"}
 * (v3 adds location, ring, sound). Legacy v1 {id,title,time:"9:30"}
 * events are migrated on read and the migrated form persisted; a "time"
 * string is kept in sync for any older reader.
 *
 * Device-calendar events are merged (violet) only when sync is on AND
 * permission is granted, and since v3 they are fully editable here:
 * tapping one opens the same editor prefilled from CalendarContract and
 * saving updates the phone/Google calendar row in place (see
 * CalendarSync). Recurring device events edit the whole series only,
 * behind an explicit warning — never a silent single-occurrence edit.
 */
public final class CalendarScreen {
    private CalendarScreen() {}

    private static final int VIEW_DAY = 0, VIEW_WEEK = 1, VIEW_MONTH = 2, VIEW_YEAR = 3;
    private static String[] viewNames() {
        return new String[]{SettingsScreen.t("Day", "يوم"), SettingsScreen.t("Week", "أسبوع"),
                SettingsScreen.t("Month", "شهر"), SettingsScreen.t("Year", "سنة")};
    }
    private static String[] dows() {
        return new String[]{SettingsScreen.t("Mon", "اثنين"), SettingsScreen.t("Tue", "ثلاثاء"),
                SettingsScreen.t("Wed", "أربعاء"), SettingsScreen.t("Thu", "خميس"),
                SettingsScreen.t("Fri", "جمعة"), SettingsScreen.t("Sat", "سبت"),
                SettingsScreen.t("Sun", "أحد")};
    }

    // Static so rerender()/tab switches keep your place.
    private static int viewMode = VIEW_MONTH;
    private static Calendar anchor;    // period currently shown
    private static Calendar selected;  // highlighted / agenda day
    private static int pendingSlide;   // -1, 0, +1: slide-in direction after shift
    private static float pendingSlideVel; // finger velocity (px/s) at swipe commit
    private static int pendingModeAnim;   // -1/+1: view-mode switch direction
    private static boolean editorEntrance; // stagger editor once per launch

    private static void ensureInit() {
        if (anchor == null) {
            anchor = startOfDay(Calendar.getInstance());
            selected = (Calendar) anchor.clone();
        }
    }

    /** One displayable occurrence: an Orbit event or a device event on a day. */
    private static final class Item {
        boolean device;
        JSONObject orbit;                 // when !device
        CalendarSync.DeviceEvent dev;     // when device
        String key;                       // dateKey this occurrence sits on
        String title = "";
        boolean allDay;
        int sortMin;                      // -2 all-day, minutes, 9999 no-time
    }

    /** Everything a render needs, loaded once per build. */
    private static final class Data {
        JSONObject orbitAll;
        final Map<String, List<Item>> byDay = new HashMap<>();
        boolean syncWanted;               // store flag
        boolean syncActive;               // flag + permission granted
        List<CalendarSync.CalInfo> calendars = new ArrayList<>();

        List<Item> on(String key) {
            List<Item> l = byDay.get(key);
            return l == null ? Collections.<Item>emptyList() : l;
        }
    }

    // ================= Main screen =================

    public static Runnable build(final MainActivity a, LinearLayout root) {
        root.setLayoutDirection(Ui.dir());
        ensureInit();
        final Data data = load(a);

        // Header: title + Today + new event
        LinearLayout head = Ui.row(a);
        TextView title = Ui.title(a, SettingsScreen.t("Calendar", "التقويم"));
        Ui.tileTitle(title, 30); // shrinks to fit beside Back and actions
        title.setLayoutParams(Ui.weight(1f));
        title.setPaddingRelative(Ui.dp(a, Ui.BACK_GAP_DP), 0, Ui.dp(a, 8), 0);
        head.setLayoutDirection(CurrencyScreen.arabic()
                ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        head.addView(Ui.backButton(a, false));
        if (!Ui.largeFont(a)) head.addView(Ui.headerWell(a, "calendar"));
        head.addView(title);
        Button today = Ui.chip(a, SettingsScreen.t("Today", "اليوم"), isToday(selected) && isCurrentPeriod());
        Ui.singleLine(today);
        today.setOnClickListener(v -> goToday(a));
        head.addView(today);
        View addBtn = iconButton(a, "plus", Ui.TEAL, true);
        addBtn.setOnClickListener(v -> openEditor(a, null, MainActivity.dateKey(selected)));
        head.addView(addBtn);
        Tour.mark(addBtn, "cal.add");
        root.addView(head);
        root.addView(Ui.subtitle(a, data.syncActive
                ? SettingsScreen.t("Orbit + phone calendars together. Tap a violet phone event to edit it.", "تقويما Orbit والهاتف معًا. اضغط حدث الهاتف البنفسجي لتعديله.")
                : SettingsScreen.t("Swipe to move through time. Tap a day, then add what matters.", "اسحب للتنقل بين الأوقات. اضغط يومًا ثم أضف ما يهمك.")));

        // Segmented Day/Week/Month/Year control. At large font scale (or
        // narrow widths) four equal-weight chips crush and wrap, so the
        // labels abbreviate and the control scrolls horizontally with
        // natural-width chips instead; normal font keeps the classic
        // equal-weight pill.
        boolean segAbbr = TabSwipeLogic.calendarSegAbbreviated(
                Ui.fontScale(a), Math.round(Ui.widthDp(a)));
        LinearLayout seg = Ui.row(a);
        seg.setBackground(Ui.glassBg(a, 999));
        int segPad = Ui.dp(a, 4);
        seg.setPadding(segPad, segPad, segPad, segPad);
        for (int i = 0; i < viewNames().length; i++) {
            final int mode = i;
            Button chip = Ui.chip(a,
                    CurrencyScreen.arabic() ? viewNames()[i]
                            : TabSwipeLogic.calendarSegLabel(i, segAbbr), viewMode == i);
            Ui.singleLine(chip);
            chip.setContentDescription(SettingsScreen.t(viewNames()[i] + " view", "عرض ال" + viewNames()[i]));
            LinearLayout.LayoutParams lp = segAbbr
                    ? new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT)
                    : new LinearLayout.LayoutParams(
                            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lp.setMargins(Ui.dp(a, 2), 0, Ui.dp(a, 2), 0);
            chip.setLayoutParams(lp);
            if (segAbbr) {
                chip.setMinWidth(Ui.dp(a, 72));
                // Replaces the platform's 88dp, which overflowed the pill.
                chip.setMinimumWidth(Ui.dp(a, 72));
            }
            chip.setOnClickListener(v -> {
                if (viewMode == mode) return;
                pendingModeAnim = mode > viewMode ? 1 : -1;
                Ui.armSelector("calView");
                viewMode = mode;
                anchor = (Calendar) selected.clone();
                a.rerender();
            });
            seg.addView(chip);
        }
        Tour.mark(seg, "cal.views");
        Ui.slideSelector(seg, "calView", seg.getChildAt(viewMode), Ui.chipIdle(a));
        LinearLayout.LayoutParams segLp = Ui.matchWrap();
        segLp.bottomMargin = Ui.dp(a, 14);
        if (segAbbr) {
            HorizontalScrollView segScroll = Ui.scrollRow(a, seg);
            segScroll.setLayoutParams(segLp);
            root.addView(segScroll);
        } else {
            seg.setLayoutParams(segLp);
            root.addView(seg);
        }

        // Period nav: arrows + label (swipe is the primary gesture)
        LinearLayout nav = Ui.row(a);
        View prev = iconButton(a, CurrencyScreen.arabic() ? "chevR" : "chevL", Ui.TEXT, false);
        prev.setOnClickListener(v -> shift(a, -1));
        nav.addView(prev);
        TextView period = Ui.text(a, periodLabel(), 19, Ui.TEXT, true);
        period.setGravity(Gravity.CENTER);
        Ui.singleLine(period);
        nav.addView(period, Ui.weight(1f));
        View next = iconButton(a, CurrencyScreen.arabic() ? "chevL" : "chevR", Ui.TEXT, false);
        next.setOnClickListener(v -> shift(a, 1));
        nav.addView(next);
        LinearLayout.LayoutParams navLp = Ui.matchWrap();
        navLp.bottomMargin = Ui.dp(a, 12);
        nav.setLayoutParams(navLp);
        root.addView(nav);

        // Swipeable calendar body
        SwipeLayout body = new SwipeLayout(a);
        body.setOrientation(LinearLayout.VERTICAL);
        body.onSwipe = dir -> shift(a, CurrencyScreen.arabic() ? -dir : dir);
        switch (viewMode) {
            case VIEW_DAY:   buildDay(a, body, data); break;
            case VIEW_WEEK:  buildWeek(a, body, data); break;
            case VIEW_YEAR:  buildYear(a, body, data); break;
            case VIEW_MONTH:
            default:         buildMonth(a, body, data); break;
        }
        root.addView(body, Ui.matchWrap());
        if (pendingSlide != 0) {
            // Period swipe settle: spring, velocity-aware. Motion.to
            // has no initial-velocity channel (and this is a fresh
            // view after rerender), so finger velocity maps to entry
            // offset + preset stiffness: a fast fling enters from
            // further out on the snappier spring, a slow drag glides
            // in gently. Transform/alpha only.
            int dir = pendingSlide;
            float velDp = Math.abs(pendingSlideVel)
                    / Math.max(1, Ui.dp(a, 1));
            pendingSlide = 0;
            pendingSlideVel = 0f;
            float offsetDp = 80f + Math.min(50f, velDp / 30f);
            body.setTranslationX(TabSwipeLogic.mirror(
                    dir * Ui.dp(a, offsetDp), CurrencyScreen.arabic()));
            body.setAlpha(0f);
            Motion.to(body, 1f, 0f, 0f, Float.NaN,
                    velDp > 700f ? MotionLogic.SNAPPY : MotionLogic.GENTLE);
        } else if (pendingModeAnim != 0) {
            // Day/Week/Month/Year switch: directional slide + fade +
            // whisper of scale on the body only (header/segmented
            // control stay put, so it never reads as a page flash).
            int dir = pendingModeAnim;
            pendingModeAnim = 0;
            body.setAlpha(0f);
            body.setTranslationX(TabSwipeLogic.mirror(
                    dir * Ui.dp(a, 28), CurrencyScreen.arabic()));
            body.setTranslationY(Ui.dp(a, 10));
            body.setScaleX(0.985f);
            body.setScaleY(0.985f);
            Motion.to(body, 1f, 0f, 0f, 1f, MotionLogic.GENTLE);
        }

        root.addView(syncCard(a, data));
        return null;
    }

    private static boolean isToday(Calendar c) {
        return MainActivity.dateKey(c).equals(MainActivity.todayKey());
    }

    private static boolean isCurrentPeriod() {
        Calendar now = Calendar.getInstance();
        switch (viewMode) {
            case VIEW_DAY:
                return sameDay(anchor, now);
            case VIEW_WEEK:
                return sameDay(mondayOf(anchor), mondayOf(now));
            case VIEW_YEAR:
                return anchor.get(Calendar.YEAR) == now.get(Calendar.YEAR);
            default:
                return anchor.get(Calendar.YEAR) == now.get(Calendar.YEAR)
                        && anchor.get(Calendar.MONTH) == now.get(Calendar.MONTH);
        }
    }

    /**
     * Subtle breathing pulse on today's numeral (month/week). Cheap:
     * one spring channel, long delays between beats. Stops by itself
     * when the view detaches (Motion drops end actions for detached
     * views, so the chain never re-arms) and honours reduced motion.
     * The numeral is not a press target, so it never fights the
     * cell/card press scale.
     */
    private static void pulseToday(final View v) {
        if (Motion.reducedMotion(v.getContext())) return;
        v.post(() -> {
            if (v.isAttachedToWindow()) pulseStep(v, true);
        });
    }

    private static void pulseStep(final View v, final boolean up) {
        Motion.to(v, Float.NaN, Float.NaN, Float.NaN, up ? 1.08f : 1f,
                MotionLogic.GENTLE, 650L, () -> {
                    if (v.isAttachedToWindow()) pulseStep(v, !up);
                });
    }

    private static void goToday(MainActivity a) {
        anchor = startOfDay(Calendar.getInstance());
        selected = (Calendar) anchor.clone();
        a.rerender();
    }

    /** Move one unit in the current view; dir +1 = forward. */
    private static void shift(MainActivity a, int dir) {
        switch (viewMode) {
            case VIEW_DAY:
                anchor.add(Calendar.DAY_OF_MONTH, dir);
                selected = (Calendar) anchor.clone();
                break;
            case VIEW_WEEK:
                anchor.add(Calendar.DAY_OF_MONTH, 7 * dir);
                selected.add(Calendar.DAY_OF_MONTH, 7 * dir);
                break;
            case VIEW_YEAR:
                anchor.add(Calendar.YEAR, dir);
                selected.add(Calendar.YEAR, dir);
                break;
            default: { // month: keep day-of-month, clamped by Calendar
                anchor.add(Calendar.MONTH, dir);
                int day = selected.get(Calendar.DAY_OF_MONTH);
                selected.set(Calendar.YEAR, anchor.get(Calendar.YEAR));
                selected.set(Calendar.MONTH, anchor.get(Calendar.MONTH));
                int max = selected.getActualMaximum(Calendar.DAY_OF_MONTH);
                selected.set(Calendar.DAY_OF_MONTH, Math.min(day, max));
                break;
            }
        }
        pendingSlide = dir;
        a.rerender();
    }

    private static String periodLabel() {
        SimpleDateFormat monthYear = new SimpleDateFormat("MMMM yyyy", Ui.dateLocale());
        switch (viewMode) {
            case VIEW_DAY:
                return new SimpleDateFormat("EEE, d MMM yyyy", Ui.dateLocale())
                        .format(anchor.getTime());
            case VIEW_WEEK: {
                Calendar mon = mondayOf(anchor);
                Calendar sun = (Calendar) mon.clone();
                sun.add(Calendar.DAY_OF_MONTH, 6);
                SimpleDateFormat d = new SimpleDateFormat("d MMM", Ui.dateLocale());
                String label = d.format(mon.getTime()) + " – " + d.format(sun.getTime());
                if (mon.get(Calendar.YEAR) != sun.get(Calendar.YEAR)) {
                    label += " " + sun.get(Calendar.YEAR);
                } else {
                    label += " " + mon.get(Calendar.YEAR);
                }
                return label;
            }
            case VIEW_YEAR:
                return String.valueOf(anchor.get(Calendar.YEAR));
            default:
                return monthYear.format(anchor.getTime());
        }
    }

    // ================= Data loading & migration =================

    private static Data load(MainActivity a) {
        Data data = new Data();
        data.orbitAll = migrate(a);
        data.syncWanted = a.store.calendarSync();
        data.syncActive = data.syncWanted && CalendarSync.hasRead(a);

        // Orbit items for every stored day (cheap; needed for dots/agenda).
        Iterator<String> keys = data.orbitAll.keys();
        while (keys.hasNext()) {
            String key = keys.next();
            JSONArray day = data.orbitAll.optJSONArray(key);
            if (day == null) continue;
            for (int i = 0; i < day.length(); i++) {
                JSONObject ev = day.optJSONObject(i);
                if (ev == null) continue;
                Item it = new Item();
                it.device = false;
                it.orbit = ev;
                it.key = key;
                it.title = ev.optString("title", SettingsScreen.t("Event", "حدث"));
                it.allDay = ev.optBoolean("allDay", false);
                int start = ev.optInt("startMin", -1);
                it.sortMin = it.allDay ? -2 : (start >= 0 ? start : 9999);
                addItem(data, it);
            }
        }

        // Device items for the visible range only.
        if (data.syncActive) {
            data.calendars = CalendarSync.listCalendars(a);
            long[] range = visibleRangeMs();
            List<CalendarSync.DeviceEvent> devs =
                    CalendarSync.eventsInRange(a, range[0], range[1]);
            for (CalendarSync.DeviceEvent ev : devs) addDeviceItems(data, ev);
        }

        for (List<Item> l : data.byDay.values()) {
            Collections.sort(l, (x, y) -> {
                if (x.sortMin != y.sortMin) return x.sortMin - y.sortMin;
                return x.title.compareToIgnoreCase(y.title);
            });
        }
        return data;
    }

    private static void addItem(Data data, Item it) {
        List<Item> l = data.byDay.get(it.key);
        if (l == null) {
            l = new ArrayList<>();
            data.byDay.put(it.key, l);
        }
        l.add(it);
    }

    /** Expand a device event onto each local day it touches (capped). */
    private static void addDeviceItems(Data data, CalendarSync.DeviceEvent ev) {
        Calendar cur = Calendar.getInstance();
        Calendar last = Calendar.getInstance();
        if (ev.allDay) {
            // All-day begin/end are UTC midnights; the UTC date IS the day.
            TimeZone utc = TimeZone.getTimeZone("UTC");
            Calendar b = Calendar.getInstance(utc);
            b.setTimeInMillis(ev.begin);
            Calendar e = Calendar.getInstance(utc);
            e.setTimeInMillis(Math.max(ev.begin, ev.end - 1));
            cur.set(b.get(Calendar.YEAR), b.get(Calendar.MONTH),
                    b.get(Calendar.DAY_OF_MONTH), 0, 0, 0);
            last.set(e.get(Calendar.YEAR), e.get(Calendar.MONTH),
                    e.get(Calendar.DAY_OF_MONTH), 0, 0, 0);
        } else {
            cur.setTimeInMillis(ev.begin);
            last.setTimeInMillis(Math.max(ev.begin, ev.end - 1));
        }
        cur = startOfDay(cur);
        last = startOfDay(last);
        for (int guard = 0; guard < 62 && !cur.after(last); guard++) {
            Item it = new Item();
            it.device = true;
            it.dev = ev;
            it.key = MainActivity.dateKey(cur);
            it.title = ev.title;
            it.allDay = ev.allDay;
            if (ev.allDay) {
                it.sortMin = -2;
            } else if (sameDay(cur, millisCal(ev.begin))) {
                Calendar b = millisCal(ev.begin);
                it.sortMin = b.get(Calendar.HOUR_OF_DAY) * 60 + b.get(Calendar.MINUTE);
            } else {
                it.sortMin = 0; // continuation of a multi-day event
            }
            addItem(data, it);
            cur.add(Calendar.DAY_OF_MONTH, 1);
        }
    }

    /** [startMs, endMs) covering the visible period, padded for all-day UTC shift. */
    private static long[] visibleRangeMs() {
        Calendar start, end;
        switch (viewMode) {
            case VIEW_DAY:
                start = startOfDay((Calendar) anchor.clone());
                end = (Calendar) start.clone();
                end.add(Calendar.DAY_OF_MONTH, 1);
                break;
            case VIEW_WEEK:
                start = mondayOf(anchor);
                end = (Calendar) start.clone();
                end.add(Calendar.DAY_OF_MONTH, 7);
                break;
            case VIEW_YEAR:
                start = startOfDay((Calendar) anchor.clone());
                start.set(Calendar.MONTH, Calendar.JANUARY);
                start.set(Calendar.DAY_OF_MONTH, 1);
                end = (Calendar) start.clone();
                end.add(Calendar.YEAR, 1);
                break;
            default:
                start = startOfDay((Calendar) anchor.clone());
                start.set(Calendar.DAY_OF_MONTH, 1);
                end = (Calendar) start.clone();
                end.add(Calendar.MONTH, 1);
                break;
        }
        start.add(Calendar.DAY_OF_MONTH, -8);
        end.add(Calendar.DAY_OF_MONTH, 8);
        return new long[]{start.getTimeInMillis(), end.getTimeInMillis()};
    }

    /**
     * Read Orbit events, upgrading any legacy v1 {id,title,time} entries to
     * schema v2 in place and persisting if anything changed. Never drops an
     * event: an unparseable legacy time is preserved in the description.
     */
    static JSONObject migrate(MainActivity a) {
        JSONObject all = a.store.events();
        boolean changed = false;
        Iterator<String> keys = all.keys();
        while (keys.hasNext()) {
            JSONArray day = all.optJSONArray(keys.next());
            if (day == null) continue;
            for (int i = 0; i < day.length(); i++) {
                JSONObject ev = day.optJSONObject(i);
                if (ev == null) continue;
                try {
                    if (!ev.has("id")) { ev.put("id", Store.newId()); changed = true; }
                    if (!ev.has("title")) { ev.put("title", "Event"); changed = true; }
                    if (!ev.has("desc")) { ev.put("desc", ""); changed = true; }
                    if (!ev.has("endMin")) { ev.put("endMin", -1); changed = true; }
                    if (!ev.has("allDay")) { ev.put("allDay", false); changed = true; }
                    if (!ev.has("reminderMin")) { ev.put("reminderMin", -1); changed = true; }
                    if (!ev.has("source")) { ev.put("source", "orbit"); changed = true; }
                    if (!ev.has("location")) { ev.put("location", ""); changed = true; }
                    if (!ev.has("ring")) { ev.put("ring", false); changed = true; }
                    if (!ev.has("startMin")) {
                        String time = ev.optString("time", "").trim();
                        int mins = parseLegacyTime(time);
                        ev.put("startMin", mins);
                        if (mins < 0 && !time.isEmpty()
                                && ev.optString("desc", "").isEmpty()) {
                            ev.put("desc", "Time: " + time);
                        }
                        changed = true;
                    }
                } catch (Exception ignored) {}
            }
        }
        if (changed) a.store.saveEvents(all);
        return all;
    }

    /** "9:30", "09:30", "14:30", "9:30 AM", "9pm" -> minutes from midnight, -1 if none. */
    static int parseLegacyTime(String s) {
        if (s == null) return -1;
        String t = s.trim().toLowerCase(Locale.US).replace(".", "");
        if (t.isEmpty()) return -1;
        boolean pm = t.endsWith("pm"), am = t.endsWith("am");
        if (pm || am) t = t.substring(0, t.length() - 2).trim();
        try {
            int h, m = 0;
            int colon = t.indexOf(':');
            if (colon >= 0) {
                h = Integer.parseInt(t.substring(0, colon).trim());
                String minPart = t.substring(colon + 1).trim();
                if (minPart.length() > 2) minPart = minPart.substring(0, 2);
                m = Integer.parseInt(minPart);
            } else {
                h = Integer.parseInt(t.trim());
            }
            if (pm && h < 12) h += 12;
            if (am && h == 12) h = 0;
            if (h < 0 || h > 23 || m < 0 || m > 59) return -1;
            return h * 60 + m;
        } catch (Exception e) {
            return -1;
        }
    }

    // ================= Month view =================

    private static void buildMonth(final MainActivity a, LinearLayout body, final Data data) {
        LinearLayout card = Ui.card(a);
        card.setPadding(Ui.dp(a, 12), Ui.dp(a, 14), Ui.dp(a, 12), Ui.dp(a, 12));

        LinearLayout dowRow = Ui.row(a);
        for (int i = 0; i < 7; i++) {
            TextView tv = Ui.text(a, dows()[i], 12, i >= 5 ? Ui.MUTED : Ui.FAINT, true);
            Ui.singleLine(tv);
            tv.setGravity(Gravity.CENTER);
            dowRow.addView(tv, Ui.weight(1f));
        }
        card.addView(dowRow);
        card.addView(Ui.spacer(a, 8));

        Calendar first = startOfDay((Calendar) anchor.clone());
        first.set(Calendar.DAY_OF_MONTH, 1);
        Calendar gridStart = mondayOf(first);
        String todayKey = MainActivity.todayKey();
        String selKey = MainActivity.dateKey(selected);
        int thisMonth = anchor.get(Calendar.MONTH);

        for (int r = 0; r < 6; r++) {
            LinearLayout row = Ui.row(a);
            for (int c = 0; c < 7; c++) {
                final Calendar dayCal = (Calendar) gridStart.clone();
                dayCal.add(Calendar.DAY_OF_MONTH, r * 7 + c);
                final String key = MainActivity.dateKey(dayCal);
                boolean inMonth = dayCal.get(Calendar.MONTH) == thisMonth;
                boolean isSel = key.equals(selKey);
                boolean isToday = key.equals(todayKey);

                LinearLayout cell = Ui.column(a);
                cell.setGravity(Gravity.CENTER);
                // Flexible height: minimum grows with font scale and the
                // cell wraps its content, so big numerals never clip.
                cell.setMinimumHeight(Ui.dp(a,
                        TabSwipeLogic.monthCellMinHeightDp(Ui.fontScale(a))));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                lp.setMargins(Ui.dp(a, 2), Ui.dp(a, 2), Ui.dp(a, 2), Ui.dp(a, 2));
                cell.setLayoutParams(lp);
                cell.setPadding(0, Ui.dp(a, 5), 0, Ui.dp(a, 4));

                int numColor;
                if (isSel) {
                    cell.setBackground(Ui.accentGradient(a, 15));
                    numColor = Ui.ON_ACCENT;
                } else if (isToday) {
                    GradientDrawable g = Ui.glassTint(a, 15, Ui.TEAL);
                    g.setStroke(Math.max(1, Ui.dp(a, 1.5f)), Ui.TEAL);
                    cell.setBackground(g);
                    numColor = Ui.TEAL;
                } else {
                    cell.setBackground(Ui.pressable(a,
                            inMonth ? Ui.CARD2 : Ui.CARD,
                            Ui.pressedFill(), 15));
                    numColor = inMonth ? (c >= 5 ? Ui.MUTED : Ui.TEXT) : Ui.FAINT;
                }

                TextView num = Ui.text(a, String.valueOf(
                        dayCal.get(Calendar.DAY_OF_MONTH)), 15, numColor,
                        isSel || isToday);
                Ui.singleLine(num);
                num.setGravity(Gravity.CENTER);
                cell.addView(num);
                if (isToday) pulseToday(num);

                // Event dots: teal = Orbit, violet = phone calendar.
                List<Item> items = data.on(key);
                boolean hasOrbit = false, hasDevice = false;
                for (Item it : items) {
                    if (it.device) hasDevice = true; else hasOrbit = true;
                }
                LinearLayout dots = Ui.row(a);
                dots.setGravity(Gravity.CENTER);
                dots.setLayoutParams(new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(a, 10)));
                if (hasOrbit) dots.addView(dot(a,
                        isSel ? Ui.ON_ACCENT : Ui.TEAL, 5));
                if (hasDevice) {
                    View d = dot(a, isSel ? Ui.ON_ACCENT : Ui.VIOLET, 5);
                    if (isSel) { // hollow ring marks phone events on accent
                        android.graphics.drawable.GradientDrawable ring =
                                Ui.shape(0, 999, a);
                        ring.setStroke(Ui.dp(a, 1), Ui.ON_ACCENT);
                        d.setBackground(ring);
                    }
                    dots.addView(d);
                }
                cell.addView(dots);

                cell.setClickable(true);
                cell.setOnClickListener(v -> {
                    selected = (Calendar) dayCal.clone();
                    if (!inMonth) anchor = (Calendar) dayCal.clone();
                    a.rerender();
                });
                Ui.pressFeedback(cell);
                row.addView(cell);
            }
            card.addView(row);
        }
        body.addView(card);

        // Agenda for the selected day
        TextView agendaLabel = Ui.sectionLabel(a, Ui.prettyDate(selected));
        Ui.singleLine(agendaLabel);
        body.addView(agendaLabel);
        List<Item> items = data.on(selKey);
        if (items.isEmpty()) {
            LinearLayout empty = Ui.card(a);
            empty.addView(Ui.emptyState(a, "calendar",
                    SettingsScreen.t("Nothing on this day yet.\nTap below to plan something.", "لا شيء في هذا اليوم بعد.\nاضغط أدناه للتخطيط.")));
            body.addView(empty);
        } else {
            for (Item it : items) body.addView(eventCard(a, data, it));
        }
        body.addView(addEventButton(a, selKey));
    }

    private static Button addEventButton(final MainActivity a, final String key) {
        Button add = Ui.button(a, SettingsScreen.t("+  Add event", "+  إضافة حدث"), true);
        Ui.singleLine(add);
        LinearLayout.LayoutParams lp = Ui.matchWrap();
        lp.topMargin = Ui.dp(a, 4);
        lp.bottomMargin = Ui.dp(a, 16);
        add.setLayoutParams(lp);
        add.setOnClickListener(v -> openEditor(a, null, key));
        return add;
    }

    // ================= Week view =================

    private static void buildWeek(final MainActivity a, LinearLayout body, final Data data) {
        Calendar monday = mondayOf(anchor);
        SimpleDateFormat dowFmt = new SimpleDateFormat("EEE", Ui.dateLocale());
        SimpleDateFormat monFmt = new SimpleDateFormat("MMM", Ui.dateLocale());
        for (int i = 0; i < 7; i++) {
            final Calendar dayCal = (Calendar) monday.clone();
            dayCal.add(Calendar.DAY_OF_MONTH, i);
            final String key = MainActivity.dateKey(dayCal);
            boolean today = isToday(dayCal);
            boolean sel = sameDay(dayCal, selected);

            LinearLayout card = Ui.card(a);
            card.setOrientation(LinearLayout.HORIZONTAL);
            card.setGravity(Gravity.CENTER_VERTICAL);
            card.setPadding(Ui.dp(a, 14), Ui.dp(a, 12), Ui.dp(a, 14), Ui.dp(a, 12));
            if (sel) card.setBackground(Ui.glassTint(a, 22, Ui.TEAL));
            LinearLayout.LayoutParams cardLp = Ui.matchWrap();
            cardLp.bottomMargin = Ui.dp(a, 10);
            card.setLayoutParams(cardLp);

            // Date block
            LinearLayout dateBlock = Ui.column(a);
            dateBlock.setGravity(Gravity.CENTER);
            dateBlock.setLayoutParams(new LinearLayout.LayoutParams(
                    Ui.dp(a, TabSwipeLogic.weekDateBlockWidthDp(Ui.fontScale(a))),
                    ViewGroup.LayoutParams.WRAP_CONTENT));
            TextView dow = Ui.text(a, dowFmt.format(dayCal.getTime()).toUpperCase(),
                    11, today ? Ui.TEAL : Ui.FAINT, true);
            Ui.singleLine(dow);
            dow.setGravity(Gravity.CENTER);
            dow.setLetterSpacing(CurrencyScreen.arabic() ? 0f : 0.12f);
            dateBlock.addView(dow);
            TextView num = Ui.text(a, String.valueOf(
                    dayCal.get(Calendar.DAY_OF_MONTH)), 24,
                    today ? Ui.TEAL : Ui.TEXT, true);
            Ui.singleLine(num);
            num.setGravity(Gravity.CENTER);
            if (today) {
                GradientDrawable ring = Ui.shape(Color.TRANSPARENT, 999, a);
                ring.setStroke(Math.max(1, Ui.dp(a, 1.5f)), Ui.TEAL);
                num.setBackground(ring);
                num.setPadding(Ui.dp(a, 10), Ui.dp(a, 1), Ui.dp(a, 10), Ui.dp(a, 1));
            }
            dateBlock.addView(num);
            if (today) pulseToday(num);
            TextView mon = Ui.text(a, monFmt.format(dayCal.getTime()), 12, Ui.FAINT, false);
            Ui.singleLine(mon);
            mon.setGravity(Gravity.CENTER);
            dateBlock.addView(mon);
            card.addView(dateBlock);

            View divider = new View(a);
            divider.setBackgroundColor(Ui.STROKE);
            LinearLayout.LayoutParams divLp = new LinearLayout.LayoutParams(
                    Math.max(1, Ui.dp(a, 1)), ViewGroup.LayoutParams.MATCH_PARENT);
            divLp.setMarginStart(Ui.dp(a, 12));
            divLp.setMarginEnd(Ui.dp(a, 12));
            card.addView(divider, divLp);

            // Events (compact lines; tapping one opens it, tapping the
            // rest of the row jumps to Day view)
            LinearLayout eventsCol = Ui.column(a);
            List<Item> items = data.on(key);
            if (items.isEmpty()) {
                TextView noEv = Ui.text(a, SettingsScreen.t("No events", "لا أحداث"), 14, Ui.FAINT, false);
                Ui.singleLine(noEv);
                eventsCol.addView(noEv);
            } else {
                int shown = Math.min(items.size(), 4);
                for (int j = 0; j < shown; j++) {
                    eventsCol.addView(compactLine(a, data, items.get(j)));
                }
                if (items.size() > shown) {
                    TextView more = Ui.text(a, SettingsScreen.t("+ " + (items.size() - shown) + " more", "+ " + (items.size() - shown) + " أخرى"),
                            12.5f, Ui.MUTED, true);
                    Ui.singleLine(more);
                    more.setPadding(Ui.dp(a, 16), Ui.dp(a, 3), 0, 0);
                    eventsCol.addView(more);
                }
            }
            card.addView(eventsCol, Ui.weight(1f));

            card.setClickable(true);
            card.setOnClickListener(v -> {
                selected = (Calendar) dayCal.clone();
                anchor = (Calendar) dayCal.clone();
                viewMode = VIEW_DAY;
                a.rerender();
            });
            Ui.pressFeedback(card);
            body.addView(card);
        }
        body.addView(addEventButton(a, MainActivity.dateKey(selected)));
    }

    private static View compactLine(final MainActivity a, final Data data, final Item it) {
        LinearLayout row = Ui.row(a);
        row.setPadding(0, Ui.dp(a, 3), 0, Ui.dp(a, 3));
        row.addView(dot(a, it.device ? Ui.VIOLET : Ui.TEAL, 7));
        TextView time = Ui.text(a, itemTimeLabel(a, it), 13, Ui.MUTED, true);
        Ui.singleLine(time);
        time.setLayoutParams(new LinearLayout.LayoutParams(
                Ui.dp(a, TabSwipeLogic.compactTimeWidthDp(Ui.fontScale(a))),
                ViewGroup.LayoutParams.WRAP_CONTENT));
        row.addView(time);
        TextView title = Ui.text(a,
                it.title + (it.device && it.dev.recurring ? "  ↻" : ""),
                14.5f, Ui.TEXT, false);
        Ui.singleLine(title);
        row.addView(title, Ui.weight(1f));
        row.setClickable(true);
        row.setOnClickListener(v -> openItem(a, it));
        Ui.pressFeedback(row);
        return row;
    }

    // ================= Day view =================

    private static void buildDay(final MainActivity a, LinearLayout body, final Data data) {
        final String key = MainActivity.dateKey(anchor);
        List<Item> items = data.on(key);
        List<Item> allDay = new ArrayList<>();
        List<Item> timed = new ArrayList<>();
        for (Item it : items) (it.allDay ? allDay : timed).add(it);

        // Date hero
        LinearLayout hero = Ui.card(a);
        hero.setBackground(Ui.glassTint(a, 22, isToday(anchor) ? Ui.TEAL : Ui.VIOLET));
        LinearLayout heroRow = Ui.row(a);
        TextView big = Ui.text(a, String.valueOf(
                anchor.get(Calendar.DAY_OF_MONTH)), 44, Ui.TEXT, true);
        Ui.singleLine(big);
        heroRow.addView(big);
        LinearLayout heroCol = Ui.column(a);
        heroCol.setPadding(Ui.dp(a, 14), 0, 0, 0);
        TextView heroDow = Ui.text(a, new SimpleDateFormat("EEEE", Ui.dateLocale())
                .format(anchor.getTime()), 18, Ui.TEXT, true);
        Ui.singleLine(heroDow);
        heroCol.addView(heroDow);
        TextView heroMon = Ui.text(a, new SimpleDateFormat("MMMM yyyy", Ui.dateLocale())
                .format(anchor.getTime()) + (isToday(anchor) ? SettingsScreen.t("  ·  Today", "  ·  اليوم") : ""),
                13.5f, Ui.MUTED, false);
        Ui.singleLine(heroMon);
        heroCol.addView(heroMon);
        TextView heroCount = Ui.text(a, items.isEmpty() ? SettingsScreen.t("A clear day", "يوم خالٍ")
                : Ui.count(items.size(), "event", "events", "حدث واحد", "حدثان", "أحداث", "حدثًا", "حدث"),
                13.5f, Ui.TEAL, true);
        Ui.singleLine(heroCount);
        heroCol.addView(heroCount);
        heroRow.addView(heroCol, Ui.weight(1f));
        hero.addView(heroRow);
        body.addView(hero);

        if (items.isEmpty()) {
            LinearLayout empty = Ui.card(a);
            empty.addView(Ui.emptyState(a, "calendar",
                    SettingsScreen.t("Nothing scheduled.\nEnjoy the breathing room — or add something below.", "لا مواعيد مجدولة.\nاستمتع بوقتك، أو أضف شيئًا أدناه.")));
            body.addView(empty);
        }
        if (!allDay.isEmpty()) {
            body.addView(Ui.sectionLabel(a, SettingsScreen.t("All day", "طوال اليوم")));
            for (Item it : allDay) body.addView(eventCard(a, data, it));
        }
        if (!timed.isEmpty()) {
            body.addView(Ui.sectionLabel(a, SettingsScreen.t("Schedule", "الجدول")));
            for (Item it : timed) body.addView(eventCard(a, data, it));
        }
        body.addView(addEventButton(a, key));
    }

    // ================= Year view =================

    private static void buildYear(final MainActivity a, LinearLayout body,
                                  final Data data) {
        // v4.1 redesign. v4 root cause: numerals WERE dp-sized
        // (10dp), but 3 columns at ~380dp left ~12dp per day cell
        // and a two-digit number at 10dp is ~11-12dp wide, so days
        // ran together ("12131415"), weekday letters centred in
        // 12dp looked misaligned against the overflowing digits,
        // and the today background filled the whole 12x17dp cell.
        // Now columns are decided from measured width (2 on phones,
        // 3 only when a cell stays >=18dp), numerals are sized to
        // fit "31" with a gap, cells are fixed equal-width with
        // centred tabular numerals, the today circle lives strictly
        // inside its cell, and events get real dots under the day.
        final int year = anchor.get(Calendar.YEAR);
        Calendar now = Calendar.getInstance();
        float widthDp = Ui.widthDp(a);
        int cols = LayoutLogic.yearColumns(widthDp);
        float cellDp = LayoutLogic.yearCellDp(widthDp, cols);
        float numeralDp = LayoutLogic.yearNumeralDp(cellDp);
        float weekdayDp = LayoutLogic.yearWeekdayDp(numeralDp);
        int rowH = Ui.dp(a, LayoutLogic.yearRowHeightDp(numeralDp));
        int circlePx = Ui.dp(a,
                LayoutLogic.yearTodayCircleDp(cellDp, numeralDp));
        SimpleDateFormat monFmt = new SimpleDateFormat("MMMM", Ui.dateLocale());
        String todayKey = MainActivity.todayKey();
        String selKey = MainActivity.dateKey(selected);
        for (int r = 0; r < 12 / cols; r++) {
            LinearLayout row = Ui.row(a);
            row.setGravity(Gravity.TOP);
            for (int c = 0; c < cols; c++) {
                final int month = r * cols + c;
                LinearLayout mini = Ui.card(a);
                // Padding/margins match LayoutLogic YEAR_* constants.
                mini.setPadding(Ui.dp(a, 12), Ui.dp(a, 12),
                        Ui.dp(a, 12), Ui.dp(a, 10));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                lp.setMargins(Ui.dp(a, 4), 0, Ui.dp(a, 4), Ui.dp(a, 12));
                mini.setLayoutParams(lp);
                boolean currentMonth = year == now.get(Calendar.YEAR)
                        && month == now.get(Calendar.MONTH);
                if (currentMonth) mini.setBackground(Ui.glassTint(a, 22, Ui.TEAL));

                Calendar mCal = Calendar.getInstance();
                mCal.set(year, month, 1);
                TextView name = Ui.text(a, monFmt.format(mCal.getTime()), 17,
                        currentMonth ? Ui.TEAL : Ui.TEXT, true);
                Ui.tileTitle(name, 17);
                LinearLayout.LayoutParams nameLp = Ui.matchWrap();
                nameLp.bottomMargin = Ui.dp(a, 8);
                name.setLayoutParams(nameLp);
                mini.addView(name);

                LinearLayout dowRow = Ui.row(a);
                for (int i = 0; i < 7; i++) {
                    TextView d = Ui.text(a, SettingsScreen.t(dows()[i].substring(0, 1),
                            "نثرخجسح".substring(i, i + 1)),
                            weekdayDp, Ui.FAINT, true);
                    // dp-sized (font-scale independent), same fixed
                    // equal-width columns as the day cells below, so
                    // letters sit exactly over their day column.
                    d.setTextSize(TypedValue.COMPLEX_UNIT_DIP, weekdayDp);
                    d.setFontFeatureSettings("tnum");
                    Ui.singleLine(d);
                    d.setGravity(Gravity.CENTER);
                    dowRow.addView(d, new LinearLayout.LayoutParams(
                            0, Ui.dp(a, weekdayDp + 8f), 1f));
                }
                mini.addView(dowRow);

                Calendar gridStart = mondayOf(startOfDay(mCal));
                for (int wr = 0; wr < 6; wr++) {
                    LinearLayout wRow = Ui.row(a);
                    boolean anyInMonth = false;
                    for (int wc = 0; wc < 7; wc++) {
                        Calendar dayCal = (Calendar) gridStart.clone();
                        dayCal.add(Calendar.DAY_OF_MONTH, wr * 7 + wc);
                        android.widget.FrameLayout cell =
                                new android.widget.FrameLayout(a);
                        cell.setLayoutParams(new LinearLayout.LayoutParams(
                                0, rowH, 1f));
                        if (dayCal.get(Calendar.MONTH) == month) {
                            anyInMonth = true;
                            String key = MainActivity.dateKey(dayCal);
                            boolean isToday = key.equals(todayKey);
                            boolean isSel = key.equals(selKey) && !isToday;
                            if (isToday || isSel) {
                                View circle = new View(a);
                                if (isToday) {
                                    circle.setBackground(
                                            Ui.shape(Ui.TEAL, 999, a));
                                } else {
                                    GradientDrawable ring = Ui.shape(
                                            Color.TRANSPARENT, 999, a);
                                    ring.setStroke(Math.max(1, Ui.dp(a, 1.5f)),
                                            Ui.TEAL);
                                    circle.setBackground(ring);
                                }
                                android.widget.FrameLayout.LayoutParams clp =
                                        new android.widget.FrameLayout.LayoutParams(
                                                circlePx, circlePx);
                                clp.gravity = Gravity.CENTER;
                                cell.addView(circle, clp);
                            }
                            List<Item> items = data.on(key);
                            boolean hasOrbit = false, hasDevice = false;
                            for (Item it : items) {
                                if (it.device) hasDevice = true;
                                else hasOrbit = true;
                            }
                            TextView num = Ui.text(a, String.valueOf(
                                    dayCal.get(Calendar.DAY_OF_MONTH)),
                                    numeralDp, Ui.MUTED, false);
                            num.setTextSize(TypedValue.COMPLEX_UNIT_DIP,
                                    numeralDp);
                            num.setFontFeatureSettings("tnum");
                            Ui.singleLine(num);
                            num.setGravity(Gravity.CENTER);
                            if (isToday) {
                                num.setTextColor(Ui.ON_ACCENT);
                                num.setTypeface(Typeface.DEFAULT_BOLD);
                            } else if (hasOrbit || hasDevice) {
                                num.setTextColor(Ui.TEXT);
                                num.setTypeface(Typeface.DEFAULT_BOLD);
                            }
                            cell.addView(num,
                                    new android.widget.FrameLayout.LayoutParams(
                                            ViewGroup.LayoutParams.MATCH_PARENT,
                                            ViewGroup.LayoutParams.MATCH_PARENT));
                            if (hasOrbit || hasDevice) {
                                LinearLayout dots = Ui.row(a);
                                dots.setGravity(Gravity.CENTER);
                                if (hasOrbit) dots.addView(yearDot(a,
                                        isToday ? Ui.ON_ACCENT : Ui.TEAL));
                                if (hasDevice) dots.addView(yearDot(a,
                                        isToday ? Ui.ON_ACCENT : Ui.VIOLET));
                                android.widget.FrameLayout.LayoutParams dlp =
                                        new android.widget.FrameLayout.LayoutParams(
                                                ViewGroup.LayoutParams.WRAP_CONTENT,
                                                ViewGroup.LayoutParams.WRAP_CONTENT);
                                dlp.gravity = Gravity.BOTTOM
                                        | Gravity.CENTER_HORIZONTAL;
                                dlp.bottomMargin = Ui.dp(a, 1.5f);
                                cell.addView(dots, dlp);
                            }
                        }
                        wRow.addView(cell);
                    }
                    if (anyInMonth) mini.addView(wRow);
                }

                mini.setClickable(true);
                mini.setOnClickListener(v -> {
                    Calendar target = Calendar.getInstance();
                    target.set(year, month, 1, 0, 0, 0);
                    target.set(Calendar.MILLISECOND, 0);
                    anchor = (Calendar) target.clone();
                    int day = Math.min(selected.get(Calendar.DAY_OF_MONTH),
                            target.getActualMaximum(Calendar.DAY_OF_MONTH));
                    selected = (Calendar) target.clone();
                    selected.set(Calendar.DAY_OF_MONTH, day);
                    viewMode = VIEW_MONTH;
                    a.rerender();
                });
                Ui.pressFeedback(mini);
                row.addView(mini);
            }
            body.addView(row);
        }
        TextView hint = Ui.text(a, SettingsScreen.t("Tap a month to open it. Dots mark days with ", "اضغط شهرًا لفتحه. النقاط تشير إلى أيام فيها ")
                + (data.syncActive
                        ? SettingsScreen.t("events (teal Orbit, violet phone calendar).", "أحداث (الفيروزي من Orbit والبنفسجي من تقويم الهاتف).")
                        : SettingsScreen.t("Orbit events.", "أحداث Orbit.")),
                12.5f, Ui.FAINT, false);
        hint.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams hintLp = Ui.matchWrap();
        hintLp.bottomMargin = Ui.dp(a, 16);
        hint.setLayoutParams(hintLp);
        body.addView(hint);
    }

    /** 4dp event dot for a Year mini-month day cell. */
    private static View yearDot(MainActivity a, int color) {
        View dot = new View(a);
        dot.setBackground(Ui.shape(color, 999, a));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                Ui.dp(a, 4), Ui.dp(a, 4));
        lp.setMarginStart(Ui.dp(a, 1));
        lp.setMarginEnd(Ui.dp(a, 1));
        dot.setLayoutParams(lp);
        return dot;
    }

    // ================= Event cards =================

    private static void openItem(MainActivity a, Item it) {
        if (it.device) openDeviceEditor(a, it);
        else openEditor(a, it.orbit, it.key);
    }

    private static View eventCard(final MainActivity a, final Data data, final Item it) {
        int accent = it.device ? Ui.VIOLET : Ui.TEAL;
        LinearLayout card = Ui.card(a);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setPadding(Ui.dp(a, 14), Ui.dp(a, 13), Ui.dp(a, 14), Ui.dp(a, 13));
        LinearLayout.LayoutParams cardLp = Ui.matchWrap();
        cardLp.bottomMargin = Ui.dp(a, 10);
        card.setLayoutParams(cardLp);

        View bar = new View(a);
        bar.setBackground(Ui.shape(accent, 999, a));
        bar.setLayoutParams(new LinearLayout.LayoutParams(
                Ui.dp(a, 4), ViewGroup.LayoutParams.MATCH_PARENT));
        card.addView(bar);

        LinearLayout col = Ui.column(a);
        col.setPadding(Ui.dp(a, 12), 0, 0, 0);

        LinearLayout titleRow = Ui.row(a);
        TextView title = Ui.text(a,
                it.title + (it.device && it.dev.recurring ? "  ↻" : ""),
                16, Ui.TEXT, true);
        title.setMaxLines(2);
        title.setEllipsize(TextUtils.TruncateAt.END);
        titleRow.addView(title, Ui.weight(1f));
        if (!it.device && it.orbit.optInt("reminderMin", -1) >= 0) {
            titleRow.addView(Icons.make(a, "bell",
                    it.orbit.optBoolean("ring", false) ? Ui.RED : Ui.AMBER, 16));
        }
        col.addView(titleRow);

        // Meta: time range + source
        String meta = itemTimeLabel(a, it);
        if (it.device) {
            meta += "  ·  " + it.dev.calendarName;
        } else if (data.syncActive) {
            meta += "  ·  Orbit";
        }
        if (!it.device) {
            int rem = it.orbit.optInt("reminderMin", -1);
            if (rem >= 0) meta += "  ·  🔔 " + reminderLabel(rem);
        }
        TextView metaTv = Ui.text(a, meta, 13, accent, true);
        LinearLayout.LayoutParams metaLp = Ui.matchWrap();
        metaLp.topMargin = Ui.dp(a, 2);
        metaTv.setLayoutParams(metaLp);
        col.addView(metaTv);

        String location = it.device ? it.dev.location
                : it.orbit.optString("location", "");
        if (location != null && !location.trim().isEmpty()) {
            TextView locTv = Ui.text(a, "📍 " + location.trim(), 13, Ui.MUTED, false);
            Ui.singleLine(locTv);
            LinearLayout.LayoutParams locLp = Ui.matchWrap();
            locLp.topMargin = Ui.dp(a, 2);
            locTv.setLayoutParams(locLp);
            col.addView(locTv);
        }

        String desc = it.device ? it.dev.desc : it.orbit.optString("desc", "");
        if (desc != null && !desc.trim().isEmpty()) {
            TextView descTv = Ui.text(a, desc.trim(), 14, Ui.MUTED, false);
            descTv.setMaxLines(2);
            descTv.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams descLp = Ui.matchWrap();
            descLp.topMargin = Ui.dp(a, 3);
            descTv.setLayoutParams(descLp);
            col.addView(descTv);
        }
        card.addView(col, Ui.weight(1f));

        card.setClickable(true);
        card.setOnClickListener(v -> openItem(a, it));
        Ui.pressFeedback(card);
        return card;
    }

    /** "All day", "9:00 – 10:00 AM", "9:00 AM", "Any time", "→ 5:00 PM" (multi-day). */
    private static String itemTimeLabel(Context ctx, Item it) {
        if (it.allDay) return SettingsScreen.t("All day", "طوال اليوم");
        if (!it.device) {
            int start = it.orbit.optInt("startMin", -1);
            int end = it.orbit.optInt("endMin", -1);
            if (start < 0) return SettingsScreen.t("Any time", "أي وقت");
            return fmtMin(ctx, start) + (end > start ? " – " + fmtMin(ctx, end) : "");
        }
        Calendar begin = millisCal(it.dev.begin);
        Calendar end = millisCal(it.dev.end);
        boolean startsToday = MainActivity.dateKey(begin).equals(it.key);
        boolean endsToday = it.dev.end > it.dev.begin
                && MainActivity.dateKey(millisCal(it.dev.end - 1)).equals(it.key);
        int startMin = begin.get(Calendar.HOUR_OF_DAY) * 60 + begin.get(Calendar.MINUTE);
        int endMin = end.get(Calendar.HOUR_OF_DAY) * 60 + end.get(Calendar.MINUTE);
        if (startsToday && endsToday && it.dev.end > it.dev.begin) {
            return fmtMin(ctx, startMin) + " – " + fmtMin(ctx, endMin);
        }
        if (startsToday) return fmtMin(ctx, startMin) + " →";
        if (endsToday) return "→ " + fmtMin(ctx, endMin);
        return SettingsScreen.t("All day", "طوال اليوم");
    }

    // ================= Sync settings card =================

    private static View syncCard(final MainActivity a, final Data data) {
        LinearLayout card = Ui.card(a);
        LinearLayout head = Ui.row(a);
        head.addView(Icons.make(a, "refresh", Ui.VIOLET, 20));
        TextView title = Ui.text(a, SettingsScreen.t("  Phone calendar sync", "  مزامنة تقويم الهاتف"), 17, Ui.TEXT, true);
        Ui.singleLine(title);
        head.addView(title, Ui.weight(1f));
        String status = data.syncActive ? SettingsScreen.t("On", "مفعّلة") : (data.syncWanted ? SettingsScreen.t("Paused", "متوقفة مؤقتًا") : SettingsScreen.t("Off", "متوقفة"));
        TextView statusTv = Ui.text(a, status, 13,
                data.syncActive ? Ui.GREEN : Ui.FAINT, true);
        Ui.singleLine(statusTv);
        head.addView(statusTv);
        card.addView(head);
        card.addView(Ui.spacer(a, 6));
        card.addView(Ui.text(a, SettingsScreen.t("Orbit works fully offline by default. Connect your "
                + "phone calendar and Google calendars synced to this phone will "
                + "appear here too — nothing is uploaded anywhere.", "يعمل Orbit بالكامل دون إنترنت افتراضيًا. اربط تقويم هاتفك لتظهر هنا أيضًا تقاويم Google المتزامنة معه، دون رفع أي شيء إلى أي مكان."),
                13.5f, Ui.MUTED, false));
        card.addView(Ui.spacer(a, 12));

        card.addView(syncOption(a, SettingsScreen.t("Offline only", "دون اتصال فقط"),
                SettingsScreen.t("Events stay in Orbit on this phone only.", "تبقى الأحداث في Orbit على هذا الهاتف فقط."),
                !data.syncWanted, Ui.TEAL, v -> {
                    if (!data.syncWanted) return;
                    a.store.setCalendarSync(false);
                    a.toast(SettingsScreen.t("Phone calendar disconnected — Orbit events untouched", "تم فصل تقويم الهاتف، وأحداث Orbit كما هي"));
                    a.rerender();
                }));
        card.addView(Ui.spacer(a, 8));
        card.addView(syncOption(a, SettingsScreen.t("Connect phone calendar", "ربط تقويم الهاتف"),
                SettingsScreen.t("Google calendars synced to this phone will appear here. "
                        + "Phone events show in violet — tap one to edit it "
                        + "right here, and changes sync back.", "ستظهر هنا تقاويم Google المتزامنة مع هذا الهاتف. تظهر أحداث الهاتف باللون البنفسجي؛ اضغط أحدها لتعديله هنا وستُزامَن التغييرات."),
                data.syncWanted, Ui.VIOLET, v -> {
                    if (data.syncActive) return;
                    // The ONLY place calendar permission is ever requested:
                    // this explicit opt-in tap.
                    a.requestPerms(new String[]{
                            Manifest.permission.READ_CALENDAR,
                            Manifest.permission.WRITE_CALENDAR}, granted -> {
                        if (granted) {
                            a.store.setCalendarSync(true);
                            a.toast(SettingsScreen.t("Phone calendar connected", "تم ربط تقويم الهاتف"));
                        } else {
                            a.store.setCalendarSync(false);
                            a.toast(SettingsScreen.t("No problem — staying offline. Orbit needs "
                                    + "calendar permission to show phone events.", "لا بأس، سنبقى دون اتصال. يحتاج Orbit إلى إذن التقويم لعرض أحداث الهاتف."));
                        }
                        a.rerender();
                    });
                }));

        if (data.syncWanted && !data.syncActive) {
            card.addView(Ui.spacer(a, 10));
            TextView note = Ui.text(a, SettingsScreen.t("⚠️ Calendar permission is currently off "
                    + "(it may have been revoked in Android settings), so Orbit "
                    + "is showing its own events only. Tap \"Connect phone "
                    + "calendar\" to allow it again.", "⚠️ إذن التقويم متوقف حاليًا (ربما أُلغي من إعدادات Android)، لذا يعرض Orbit أحداثه فقط. اضغط «ربط تقويم الهاتف» للسماح به مجددًا."), 13, Ui.AMBER, false);
            card.addView(note);
        }

        if (data.syncActive) {
            card.addView(Ui.divider(a));
            if (data.calendars.isEmpty()) {
                card.addView(Ui.text(a, SettingsScreen.t("Connected, but no calendars were found "
                        + "on this phone yet. Add an account in Android Settings "
                        + "and its calendars will show up here.", "تم الربط، لكن لم يُعثر على تقاويم في هذا الهاتف بعد. أضف حسابًا من إعدادات Android وستظهر تقاويمه هنا."),
                        13.5f, Ui.MUTED, false));
            } else {
                card.addView(Ui.text(a, SettingsScreen.t(data.calendars.size()
                        + (data.calendars.size() == 1 ? " calendar" : " calendars")
                        + " on this phone:", "التقاويم على هذا الهاتف: " + data.calendars.size()), 14, Ui.MUTED, true));
                card.addView(Ui.spacer(a, 6));
                int shown = Math.min(data.calendars.size(), 6);
                for (int i = 0; i < shown; i++) {
                    CalendarSync.CalInfo cal = data.calendars.get(i);
                    LinearLayout row = Ui.row(a);
                    row.setPadding(0, Ui.dp(a, 2), 0, Ui.dp(a, 2));
                    row.addView(dot(a, cal.color != 0 ? cal.color : Ui.VIOLET, 8));
                    String label = cal.name;
                    if (!cal.account.isEmpty()
                            && !cal.account.equalsIgnoreCase(cal.name)) {
                        label += "  ·  " + cal.account;
                    }
                    if (!cal.writable) label += SettingsScreen.t("  (read-only)", "  (للقراءة فقط)");
                    TextView tv = Ui.text(a, label, 13, Ui.MUTED, false);
                    Ui.singleLine(tv);
                    row.addView(tv, Ui.weight(1f));
                    card.addView(row);
                }
                if (data.calendars.size() > shown) {
                    card.addView(Ui.text(a, "+ " + (data.calendars.size() - shown)
                            + SettingsScreen.t(" more", " أخرى"), 13, Ui.FAINT, false));
                }
            }
            card.addView(Ui.spacer(a, 10));
            LinearLayout legend = Ui.wrapRow(a);
            legend.addView(dot(a, Ui.TEAL, 8));
            legend.addView(Ui.text(a, SettingsScreen.t("Orbit events    ", "أحداث Orbit    "), 13, Ui.MUTED, false));
            legend.addView(dot(a, Ui.VIOLET, 8));
            legend.addView(Ui.text(a, SettingsScreen.t("Phone events (tap to edit)", "أحداث الهاتف (اضغط للتعديل)"), 13, Ui.MUTED, false));
            card.addView(legend);
        }
        return card;
    }

    private static View syncOption(MainActivity a, String title, String desc,
                                   boolean selectedOpt, int accent,
                                   View.OnClickListener onClick) {
        LinearLayout row = Ui.row(a);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(selectedOpt
                ? Ui.selectedBg(a, 16, accent) : Ui.glassBg(a, 16));
        int p = Ui.dp(a, 14);
        row.setPadding(p, p, p, p);
        row.setLayoutParams(Ui.matchWrap());
        row.addView(radioDot(a, selectedOpt, accent));
        LinearLayout col = Ui.column(a);
        col.setPadding(Ui.dp(a, 12), 0, 0, 0);
        TextView optTitle = Ui.text(a, title, 16, Ui.TEXT, true);
        Ui.singleLine(optTitle);
        col.addView(optTitle);
        col.addView(Ui.text(a, desc, 13, Ui.MUTED, false));
        row.addView(col, Ui.weight(1f));
        if (selectedOpt) row.addView(Icons.make(a, "check", accent, 18));
        row.setClickable(true);
        row.setOnClickListener(onClick);
        Ui.pressFeedback(row);
        return row;
    }

    private static View radioDot(Context c, boolean selectedOpt, int accent) {
        FrameLayout wrap = new FrameLayout(c);
        int size = Ui.dp(c, 22);
        wrap.setLayoutParams(new LinearLayout.LayoutParams(size, size));
        View ring = new View(c);
        GradientDrawable g = Ui.shape(Color.TRANSPARENT, 999, c);
        g.setStroke(Math.max(1, Ui.dp(c, 2)), selectedOpt ? accent : Ui.FAINT);
        ring.setBackground(g);
        wrap.addView(ring, new FrameLayout.LayoutParams(size, size));
        if (selectedOpt) {
            View inner = new View(c);
            inner.setBackground(Ui.shape(accent, 999, c));
            int innerSize = Ui.dp(c, 11);
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(innerSize, innerSize);
            lp.gravity = Gravity.CENTER;
            wrap.addView(inner, lp);
        }
        return wrap;
    }

    // ================= Small helpers =================

    private static View dot(Context c, int color, int sizeDp) {
        View v = new View(c);
        v.setBackground(Ui.shape(color, 999, c));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                Ui.dp(c, sizeDp), Ui.dp(c, sizeDp));
        lp.setMarginStart(Ui.dp(c, 2));
        lp.setMarginEnd(Ui.dp(c, 4));
        v.setLayoutParams(lp);
        return v;
    }

    /** Round glass icon button; accent=true gives the teal-tinted primary look. */
    private static View iconButton(MainActivity a, String kind, int color, boolean accent) {
        LinearLayout btn = Ui.column(a);
        btn.setGravity(Gravity.CENTER);
        btn.setBackground(accent ? Ui.glassTint(a, Ui.R_CONTROL, Ui.TEAL)
                : Ui.glassBg(a, Ui.R_CONTROL));
        int size = Ui.dp(a, 48);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(size, size);
        lp.setMarginStart(Ui.dp(a, 6));
        btn.setLayoutParams(lp);
        btn.addView(Icons.make(a, kind, color, 20));
        String label = "plus".equals(kind) ? SettingsScreen.t("New event", "حدث جديد")
                : "chevR".equals(kind) != CurrencyScreen.arabic()
                ? SettingsScreen.t("Next", "التالي")
                : SettingsScreen.t("Previous or back", "السابق أو رجوع");
        btn.setContentDescription(label);
        btn.setClickable(true);
        Ui.pressFeedback(btn);
        return btn;
    }

    /** Restyle a Ui.chip in place (editor selections without losing input). */
    private static void restyleChip(MainActivity a, Button chip, boolean selectedChip) {
        chip.setTextColor(selectedChip ? Ui.ON_ACCENT : Ui.MUTED);
        chip.setBackground(selectedChip ? Ui.accentGradient(a, 999)
                : Ui.pressable(a, Ui.CARD, Ui.pressedFill(), 999));
    }

    static String fmtMin(Context ctx, int mins) {
        return Ui.ampm(TimeFmt.minutes(ctx, mins));
    }

    private static String reminderLabel(int mins) {
        switch (mins) {
            case 0: return SettingsScreen.t("At time", "في وقته");
            case 10: return SettingsScreen.t("10 min before", "قبل 10 دقائق");
            case 60: return SettingsScreen.t("1 hour before", "قبل ساعة");
            case 1440: return SettingsScreen.t("1 day before", "قبل يوم");
            default: return SettingsScreen.t(mins + " min before", "قبل " + Ui.arDuration(mins));
        }
    }

    static Calendar parseKey(String key) {
        Calendar c = startOfDay(Calendar.getInstance());
        try {
            String[] p = key.split("-");
            c.set(Integer.parseInt(p[0]), Integer.parseInt(p[1]) - 1,
                    Integer.parseInt(p[2]));
        } catch (Exception ignored) {}
        return c;
    }

    private static Calendar startOfDay(Calendar c) {
        Calendar out = (Calendar) c.clone();
        out.set(Calendar.HOUR_OF_DAY, 0);
        out.set(Calendar.MINUTE, 0);
        out.set(Calendar.SECOND, 0);
        out.set(Calendar.MILLISECOND, 0);
        return out;
    }

    private static Calendar mondayOf(Calendar c) {
        Calendar out = startOfDay(c);
        int offset = (out.get(Calendar.DAY_OF_WEEK) + 5) % 7; // Mon = 0
        out.add(Calendar.DAY_OF_MONTH, -offset);
        return out;
    }

    private static boolean sameDay(Calendar x, Calendar y) {
        return x.get(Calendar.YEAR) == y.get(Calendar.YEAR)
                && x.get(Calendar.DAY_OF_YEAR) == y.get(Calendar.DAY_OF_YEAR);
    }

    private static Calendar millisCal(long ms) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(ms);
        return c;
    }

    // ================= Event editor =================

    /**
     * Mutable editor state, so pickers/chips update without a rerender.
     * One editor serves three kinds of event: Orbit-only, a new event that
     * may be saved into a phone calendar, and an existing phone-calendar
     * event (device=true) whose save updates CalendarContract in place.
     */
    private static final class EditorState {
        Calendar date;                    // start date (series start if recurring)
        Calendar endDate;                 // device events: end / inclusive last day
        boolean allDay;
        int startMin = -1;
        int endMin = -1;
        int reminderMin = -1;
        boolean ring;                     // Orbit reminder rings like an alarm
        String sound = "";                // preserved ring sound id, if any
        String initTitle = "";
        String initDesc = "";
        String initLocation = "";
        long targetCalendarId = -1;       // new event: -1 = Orbit only
        String targetName = "";
        // Device (phone-calendar) editing:
        boolean device;
        boolean readOnly;                 // calendar access level forbids writes
        boolean recurring;                // editing the whole series
        long deviceEventId = -1;
        long deviceCalendarId = -1;
        String deviceCalendarName = "";
        String deviceAccount = "";
        String deviceTimezone = "";       // preserved on save
        String deviceEndTimezone = "";
        boolean deviceWritable;
        boolean committed;                // blocks a second tap's duplicate
        final EditText[] inputs = new EditText[3]; // title, desc, location
    }

    private static final class ValueRow {
        LinearLayout row;
        TextView value;
        View clear;
    }

    private static void openEditor(final MainActivity a, final JSONObject existing,
                                   final String dateKey) {
        migrate(a); // make sure a legacy event opens with v2/v3 fields
        final EditorState st = new EditorState();
        st.date = parseKey(dateKey);
        st.endDate = (Calendar) st.date.clone();
        if (existing != null) {
            st.allDay = existing.optBoolean("allDay", false);
            st.startMin = existing.optInt("startMin", -1);
            st.endMin = existing.optInt("endMin", -1);
            st.reminderMin = existing.optInt("reminderMin", -1);
            st.ring = existing.optBoolean("ring", false);
            st.sound = existing.optString("sound", "");
            st.initTitle = existing.optString("title", "");
            st.initDesc = existing.optString("desc", "");
            st.initLocation = existing.optString("location", "");
        } else {
            // Sensible default: next hour today, otherwise 9 AM, one hour long.
            if (dateKey.equals(MainActivity.todayKey())) {
                int h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY) + 1;
                st.startMin = Math.min(h, 23) * 60;
            } else {
                st.startMin = 9 * 60;
            }
            st.endMin = st.startMin + 60 <= 1439 ? st.startMin + 60 : -1;
        }
        launchEditor(a, existing, st);
    }

    /**
     * Open the editor for a phone-calendar event, prefilled from the master
     * row in CalendarContract (not just the tapped occurrence).
     *
     * Recurring choice (documented in CalendarSync too): whole-series
     * editing only, behind an explicit "Edit series" confirmation, with the
     * editor showing the series-start dates. Single-occurrence exception
     * editing is deliberately not attempted — a bookkeeping mistake there
     * would silently corrupt the series in the owner's real calendar.
     */
    private static void openDeviceEditor(final MainActivity a, final Item it) {
        final CalendarSync.DeviceEvent inst = it.dev;
        if (inst.eventId < 0) {
            infoDialog(a, SettingsScreen.t("Can't edit this event", "لا يمكن تعديل هذا الحدث"),
                    SettingsScreen.t("Orbit couldn't identify this phone-calendar event, so it "
                            + "can't edit it safely. It may have just been "
                            + "changed or deleted in your calendar app.", "تعذّر على Orbit التعرّف على حدث تقويم الهاتف هذا، لذا لا يمكنه تعديله بأمان. ربما تغيّر أو حُذف للتو في تطبيق التقويم."));
            return;
        }
        CalendarSync.DeviceEvent master = CalendarSync.loadEvent(a, inst.eventId);
        boolean masterLoaded = master != null;
        final CalendarSync.DeviceEvent ev = masterLoaded ? master : inst;
        boolean recurring = ev.recurring || inst.recurring;
        boolean writable = ev.writable;
        if (ev.accessLevel < 0) {
            // Master load fell back to a minimal projection (or failed):
            // trust the instance's access level, else ask the provider.
            writable = inst.accessLevel >= 0 ? inst.writable
                    : CalendarSync.isCalendarWritable(a, ev.calendarId);
        }
        int decision = CalendarSync.Pure.decideEdit(recurring, writable, masterLoaded);
        if (decision == CalendarSync.Pure.EDIT_BLOCKED_NO_MASTER) {
            infoDialog(a, SettingsScreen.t("Repeating event", "حدث متكرر"),
                    SettingsScreen.t("This is a repeating event, but Orbit couldn't load the "
                            + "series from your phone calendar, so editing it "
                            + "here could corrupt the series. Nothing was "
                            + "changed — try again, or edit it in your "
                            + "calendar app.", "هذا حدث متكرر، لكن تعذّر على Orbit تحميل السلسلة من تقويم الهاتف، وقد يؤدي تعديلها هنا إلى إتلافها. لم يتغير شيء. حاول مجددًا أو عدّله في تطبيق التقويم."));
            return;
        }

        final EditorState st = new EditorState();
        st.device = true;
        st.readOnly = decision == CalendarSync.Pure.EDIT_READ_ONLY;
        st.recurring = recurring;
        st.deviceEventId = ev.eventId;
        st.deviceCalendarId = ev.calendarId;
        st.deviceCalendarName = ev.calendarName.isEmpty()
                || "Phone calendar".equals(ev.calendarName)
                ? inst.calendarName : ev.calendarName;
        st.deviceAccount = ev.account;
        st.deviceTimezone = ev.timezone;
        st.deviceEndTimezone = ev.endTimezone;
        st.deviceWritable = writable;
        st.allDay = ev.allDay;
        st.initTitle = ev.title;
        st.initDesc = ev.desc;
        st.initLocation = ev.location;
        if (ev.allDay) {
            int[] b = CalendarSync.Pure.allDayYmd(ev.begin);
            int[] e = CalendarSync.Pure.allDayInclusiveEndYmd(ev.begin, ev.end);
            st.date = ymdCal(b);
            st.endDate = ymdCal(e);
            st.startMin = -1;
            st.endMin = -1;
        } else {
            Calendar begin = millisCal(ev.begin);
            Calendar end = millisCal(ev.end > ev.begin
                    ? ev.end : ev.begin + 3600000L);
            st.date = startOfDay(begin);
            st.endDate = startOfDay(end);
            st.startMin = begin.get(Calendar.HOUR_OF_DAY) * 60
                    + begin.get(Calendar.MINUTE);
            st.endMin = end.get(Calendar.HOUR_OF_DAY) * 60
                    + end.get(Calendar.MINUTE);
        }

        if (decision == CalendarSync.Pure.EDIT_SERIES_CONFIRM) {
            GlassDialog.confirm(a, SettingsScreen.t("Repeating event", "حدث متكرر"),
                    SettingsScreen.t("\"" + ev.title + "\" repeats. Orbit edits the whole "
                            + "series — every occurrence will change, and the "
                            + "editor shows the series start date, not just "
                            + "the day you tapped.\n\nTo change only one "
                            + "occurrence, use your phone calendar app.",
                        "«" + ev.title + "» حدث متكرر. يعدّل Orbit السلسلة كاملة، فتتغير كل التكرارات، ويعرض المحرر تاريخ بداية السلسلة لا اليوم الذي ضغطته فقط.\n\nلتغيير تكرار واحد استخدم تطبيق تقويم الهاتف."),
                    SettingsScreen.t("Edit series", "تعديل السلسلة"), false, () -> launchEditor(a, null, st));
        } else {
            launchEditor(a, null, st);
        }
    }

    private static Calendar ymdCal(int[] ymd) {
        Calendar c = startOfDay(Calendar.getInstance());
        c.set(ymd[0], ymd[1], ymd[2]);
        return c;
    }

    private static void launchEditor(final MainActivity a, final JSONObject existing,
                                     final EditorState st) {
        final boolean syncActive = a.store.calendarSync() && CalendarSync.hasRead(a);
        final List<CalendarSync.CalInfo> writable = new ArrayList<>();
        if (syncActive && existing == null && !st.device) {
            for (CalendarSync.CalInfo cal : CalendarSync.listCalendars(a)) {
                if (cal.writable) writable.add(cal);
            }
        }
        final String draftKey = st.device ? "dev:" + st.deviceEventId
                : existing != null ? "ev:" + existing.optLong("id", -1)
                : "new:" + MainActivity.dateKey(st.date);
        final String base = draftJson(st, st.initTitle, st.initDesc,
                st.initLocation).toString();
        JSONObject d = Drafts.take(a, draftKey);
        // Ignored if the event changed since the draft was written.
        // New events skip the check: their default time follows the clock.
        if (d != null && !st.readOnly && ((existing == null && !st.device)
                || base.equals(d.optString("base")))) {
            applyDraft(st, d);
            a.toast(SettingsScreen.t("Unsaved edits restored", "تمت استعادة التعديلات غير المحفوظة"));
        }
        editorEntrance = true;
        a.openSub("calendar", (act, root) -> {
            buildEditor(act, root, existing, st, syncActive, writable);
            EditText[] in = st.inputs;
            if (!st.readOnly) act.draftSaver = () -> {
                if (st.committed) return;
                JSONObject now = draftJson(st, in[0].getText().toString(),
                        in[1].getText().toString(), in[2].getText().toString());
                if (base.equals(now.toString())) return; // nothing typed
                try { now.put("base", base); } catch (Exception ignored) {}
                act.putDraft(draftKey, now);
            };
            // Entrance stagger once per launch; a rerender of the
            // sub-screen re-invokes this lambda but the flag is spent.
            if (editorEntrance) {
                editorEntrance = false;
                Motion.stagger(root);
            }
            return null;
        });
    }

    private static JSONObject draftJson(EditorState st, String title,
                                        String desc, String location) {
        JSONObject o = new JSONObject();
        try {
            o.put("title", title).put("desc", desc).put("location", location)
                    .put("date", st.date.getTimeInMillis())
                    .put("endDate", st.endDate.getTimeInMillis())
                    .put("allDay", st.allDay).put("startMin", st.startMin)
                    .put("endMin", st.endMin).put("reminderMin", st.reminderMin)
                    .put("ring", st.ring);
        } catch (Exception ignored) {}
        return o;
    }

    private static void applyDraft(EditorState st, JSONObject d) {
        st.initTitle = d.optString("title", st.initTitle);
        st.initDesc = d.optString("desc", st.initDesc);
        st.initLocation = d.optString("location", st.initLocation);
        st.date.setTimeInMillis(d.optLong("date", st.date.getTimeInMillis()));
        st.endDate.setTimeInMillis(d.optLong("endDate",
                st.endDate.getTimeInMillis()));
        st.allDay = d.optBoolean("allDay", st.allDay);
        st.startMin = d.optInt("startMin", st.startMin);
        st.endMin = d.optInt("endMin", st.endMin);
        st.reminderMin = d.optInt("reminderMin", st.reminderMin);
        st.ring = d.optBoolean("ring", st.ring);
    }

    private static void infoDialog(MainActivity a, String title, String msg) {
        GlassDialog.confirm(a, title, msg, SettingsScreen.t("OK", "موافق"), false, () -> {});
    }

    /** WRITE_CALENDAR was revoked: explain, offer re-request, then retry. */
    private static void offerCalendarPermission(final MainActivity a, String action,
                                                final Runnable retry) {
        GlassDialog.confirm(a, SettingsScreen.t("Calendar permission needed", "يلزم إذن التقويم"),
                SettingsScreen.t("Orbit needs calendar permission to " + action + " in your "
                        + "phone calendar. Permission is currently off — it "
                        + "may have been revoked in Android settings.\n\n"
                        + "Allow it again? Nothing is changed until you do.",
                        "يحتاج Orbit إلى إذن التقويم لإتمام هذا الإجراء في تقويم هاتفك. الإذن متوقف حاليًا، وربما أُلغي من إعدادات Android.\n\nهل تسمح به مجددًا؟ لن يتغير شيء قبل ذلك."),
                SettingsScreen.t("Allow access", "السماح"), false, () -> a.requestPerms(new String[]{
                        Manifest.permission.READ_CALENDAR,
                        Manifest.permission.WRITE_CALENDAR}, granted -> {
                    if (granted) retry.run();
                    else a.toast(SettingsScreen.t("Calendar permission is still off — "
                            + "nothing was changed", "إذن التقويم لا يزال متوقفًا، ولم يتغير شيء"));
                }));
    }

    private static Switch makeSwitch(MainActivity a, boolean checked) {
        Switch sw = new Switch(a);
        sw.setChecked(checked);
        sw.setThumbTintList(new android.content.res.ColorStateList(
                new int[][]{{android.R.attr.state_checked}, {}},
                new int[]{Ui.TEAL, Ui.FAINT}));
        sw.setTrackTintList(new android.content.res.ColorStateList(
                new int[][]{{android.R.attr.state_checked}, {}},
                new int[]{Color.argb(110, Color.red(Ui.TEAL),
                        Color.green(Ui.TEAL), Color.blue(Ui.TEAL)), Ui.STROKE}));
        return sw;
    }

    /** Prominent source banner: violet phone event vs teal Orbit-only. */
    private static LinearLayout sourceBanner(MainActivity a, boolean phone,
                                             String calendarName, String account,
                                             TextView[] outTexts) {
        LinearLayout banner = Ui.row(a);
        banner.setGravity(Gravity.CENTER_VERTICAL);
        banner.setBackground(Ui.glassTint(a, 16, phone ? Ui.VIOLET : Ui.TEAL));
        Ui.tile(banner);
        int p = Ui.dp(a, 14);
        banner.setPadding(p, p, p, p);
        LinearLayout.LayoutParams lp = Ui.matchWrap();
        lp.bottomMargin = Ui.dp(a, 14);
        banner.setLayoutParams(lp);
        banner.addView(Icons.make(a, phone ? "calendar" : "orbit",
                phone ? Ui.VIOLET : Ui.TEAL, 22));
        LinearLayout col = Ui.column(a);
        col.setPadding(Ui.dp(a, 12), 0, 0, 0);
        TextView title = Ui.text(a, "", 15, phone ? Ui.VIOLET : Ui.TEAL, true);
        TextView sub = Ui.text(a, "", 13, Ui.MUTED, false);
        col.addView(title);
        col.addView(sub);
        banner.addView(col, Ui.weight(1f));
        if (outTexts != null) {
            outTexts[0] = title;
            outTexts[1] = sub;
        }
        fillBanner(title, sub, phone, calendarName, account);
        return banner;
    }

    private static void fillBanner(TextView title, TextView sub, boolean phone,
                                   String calendarName, String account) {
        if (phone) {
            title.setText(SettingsScreen.t("Phone calendar event — edits sync to ", "حدث من تقويم الهاتف — تُزامَن التعديلات مع ")
                    + (calendarName == null || calendarName.isEmpty()
                            ? SettingsScreen.t("your phone calendar", "تقويم هاتفك") : calendarName));
            title.setTextColor(Ui.VIOLET);
            sub.setText(account != null && !account.isEmpty()
                    && !account.equalsIgnoreCase(calendarName)
                    ? account + SettingsScreen.t(" · changes save to that calendar, not just Orbit", " · تُحفظ التغييرات في ذلك التقويم، لا في Orbit فقط")
                    : SettingsScreen.t("Changes save to that calendar, not just Orbit", "تُحفظ التغييرات في ذلك التقويم، لا في Orbit فقط"));
        } else {
            title.setText(SettingsScreen.t("Orbit only — stored in this app", "في Orbit فقط — محفوظ في هذا التطبيق"));
            title.setTextColor(Ui.TEAL);
            sub.setText(SettingsScreen.t("This event lives only in Orbit on this phone", "هذا الحدث محفوظ في Orbit على هذا الهاتف فقط"));
        }
    }

    private static LinearLayout warningBanner(MainActivity a, String icon,
                                              int accent, String title, String sub) {
        LinearLayout banner = Ui.row(a);
        banner.setGravity(Gravity.CENTER_VERTICAL);
        banner.setBackground(Ui.glassTint(a, 16, accent));
        Ui.tile(banner);
        int p = Ui.dp(a, 14);
        banner.setPadding(p, p, p, p);
        LinearLayout.LayoutParams lp = Ui.matchWrap();
        lp.bottomMargin = Ui.dp(a, 14);
        banner.setLayoutParams(lp);
        banner.addView(Icons.make(a, icon, accent, 22));
        LinearLayout col = Ui.column(a);
        col.setPadding(Ui.dp(a, 12), 0, 0, 0);
        col.addView(Ui.text(a, title, 15, accent, true));
        col.addView(Ui.text(a, sub, 13, Ui.MUTED, false));
        banner.addView(col, Ui.weight(1f));
        return banner;
    }

    private static void buildEditor(final MainActivity a, LinearLayout root,
                                    final JSONObject existing, final EditorState st,
                                    boolean syncActive,
                                    final List<CalendarSync.CalInfo> writable) {
        root.setLayoutDirection(Ui.dir());
        final boolean isNew = existing == null && !st.device;
        // Header
        LinearLayout head = Ui.row(a);
        View back = iconButton(a, CurrencyScreen.arabic() ? "chevR" : "chevL", Ui.TEXT, false);
        back.setOnClickListener(v -> a.goTab("calendar"));
        head.addView(back);
        TextView title = Ui.title(a, st.device
                ? (st.readOnly ? SettingsScreen.t("Phone event", "حدث الهاتف") : SettingsScreen.t("Edit phone event", "تعديل حدث الهاتف"))
                : existing == null ? SettingsScreen.t("New event", "حدث جديد") : SettingsScreen.t("Edit event", "تعديل الحدث"));
        Ui.singleLine(title);
        title.setLayoutParams(Ui.weight(1f));
        title.setPadding(Ui.dp(a, 10), 0, 0, 0);
        head.addView(title);
        if (st.device && !st.readOnly) {
            head.addView(Icons.make(a, "edit", Ui.VIOLET, 20));
        }
        root.addView(head);
        root.addView(Ui.spacer(a, 14));

        // Source banner — always clear where this event lives.
        final TextView[] bannerTexts = new TextView[2];
        root.addView(sourceBanner(a, st.device, st.deviceCalendarName,
                st.deviceAccount, bannerTexts));
        if (st.device && st.recurring) {
            root.addView(warningBanner(a, "refresh", Ui.AMBER,
                    SettingsScreen.t("This is a repeating event", "هذا حدث متكرر"),
                    st.readOnly
                            ? SettingsScreen.t("This series lives in a read-only calendar.", "هذه السلسلة في تقويم للقراءة فقط.")
                            : SettingsScreen.t("You're editing the whole series — every "
                                    + "occurrence will change. Dates below are "
                                    + "the series start.", "أنت تعدّل السلسلة كاملة، وستتغير كل التكرارات. التواريخ أدناه لبداية السلسلة.")));
        }
        if (st.readOnly) {
            root.addView(warningBanner(a, "x", Ui.RED,
                    SettingsScreen.t("Read-only calendar", "تقويم للقراءة فقط"),
                    SettingsScreen.t("This calendar doesn't allow edits (for example holidays "
                            + "or a shared calendar you can only view), so "
                            + "this event can't be changed here.", "لا يسمح هذا التقويم بالتعديل (مثل العطلات أو تقويم مشترك للعرض فقط)، لذا لا يمكن تغيير الحدث هنا.")));
        }

        final EditText titleIn = Ui.input(a, SettingsScreen.t("Event title", "عنوان الحدث"), false);
        titleIn.setText(st.initTitle);
        titleIn.setEnabled(!st.readOnly);
        root.addView(titleIn, Ui.matchWrap());
        root.addView(Ui.spacer(a, 10));
        final EditText descIn = Ui.input(a, SettingsScreen.t("Description (optional)", "الوصف (اختياري)"), true);
        descIn.setMinLines(4);
        descIn.setText(st.initDesc);
        descIn.setEnabled(!st.readOnly);
        root.addView(descIn, Ui.matchWrap());
        root.addView(Ui.spacer(a, 10));
        final EditText locationIn = Ui.input(a, SettingsScreen.t("Location (optional)", "الموقع (اختياري)"), false);
        locationIn.setText(st.initLocation);
        locationIn.setEnabled(!st.readOnly);
        root.addView(locationIn, Ui.matchWrap());
        root.addView(Ui.spacer(a, 16));
        st.inputs[0] = titleIn;
        st.inputs[1] = descIn;
        st.inputs[2] = locationIn;

        // When card: date(s), all-day, start, end
        LinearLayout when = Ui.card(a);
        final ValueRow dateRow = valueRow(a, "calendar",
                st.device ? SettingsScreen.t("Start date", "تاريخ البداية") : SettingsScreen.t("Date", "التاريخ"),
                Ui.prettyDate(st.date), false);
        when.addView(dateRow.row);
        final ValueRow endDateRow = st.device
                ? valueRow(a, "calendar", SettingsScreen.t("End date", "تاريخ النهاية"),
                        Ui.prettyDate(st.endDate), false)
                : null;
        if (endDateRow != null) {
            when.addView(Ui.divider(a));
            when.addView(endDateRow.row);
        }
        when.addView(Ui.divider(a));

        LinearLayout allDayRow = Ui.row(a);
        allDayRow.addView(Icons.make(a, "star", Ui.AMBER, 19));
        TextView allDayLabel = Ui.text(a, SettingsScreen.t("  All day", "  طوال اليوم"), 16, Ui.TEXT, false);
        Ui.singleLine(allDayLabel);
        allDayRow.addView(allDayLabel, Ui.weight(1f));
        final Switch allDaySwitch = makeSwitch(a, st.allDay);
        allDaySwitch.setEnabled(!st.readOnly);
        allDayRow.addView(allDaySwitch);
        when.addView(allDayRow);

        final LinearLayout timeRows = Ui.column(a);
        timeRows.addView(Ui.divider(a));
        final ValueRow startRow = valueRow(a, "clock", SettingsScreen.t("Starts", "البداية"), "",
                !st.device && !st.readOnly);
        final ValueRow endRow = valueRow(a, "clock", SettingsScreen.t("Ends", "النهاية"), "",
                !st.device && !st.readOnly);
        timeRows.addView(startRow.row);
        timeRows.addView(Ui.divider(a));
        timeRows.addView(endRow.row);
        when.addView(timeRows);
        root.addView(when);

        final Runnable refreshWhen = () -> {
            dateRow.value.setText(Ui.prettyDate(st.date));
            if (endDateRow != null) {
                endDateRow.value.setText(Ui.prettyDate(st.endDate));
            }
            startRow.value.setText(st.startMin >= 0
                    ? fmtMin(a, st.startMin) : SettingsScreen.t("No time set", "لم يُحدد وقت"));
            startRow.value.setTextColor(st.startMin >= 0 ? Ui.TEAL : Ui.FAINT);
            if (startRow.clear != null) {
                startRow.clear.setVisibility(
                        st.startMin >= 0 ? View.VISIBLE : View.GONE);
            }
            endRow.value.setText(st.endMin >= 0
                    ? fmtMin(a, st.endMin) : SettingsScreen.t("Not set", "غير محدد"));
            endRow.value.setTextColor(st.endMin >= 0 ? Ui.TEAL : Ui.FAINT);
            if (endRow.clear != null) {
                endRow.clear.setVisibility(
                        st.endMin >= 0 ? View.VISIBLE : View.GONE);
            }
            timeRows.setVisibility(st.allDay ? View.GONE : View.VISIBLE);
        };
        refreshWhen.run();

        dateRow.row.setOnClickListener(v -> {
            if (st.readOnly) return;
            DateTimePicker.showDate(a, st.date,
                    (y, m, d) -> {
                        st.date.set(y, m, d);
                        if (st.device && st.endDate.before(st.date)) {
                            st.endDate = (Calendar) st.date.clone();
                        }
                        refreshWhen.run();
                    });
        });
        if (endDateRow != null) {
            endDateRow.row.setOnClickListener(v -> {
                if (st.readOnly) return;
                DateTimePicker.showDate(a, st.endDate,
                        (y, m, d) -> {
                            Calendar picked = startOfDay(Calendar.getInstance());
                            picked.set(y, m, d);
                            if (picked.before(st.date)) {
                                a.toast(SettingsScreen.t("End date can't be before the start date", "لا يمكن أن يسبق تاريخ النهاية تاريخ البداية"));
                                return;
                            }
                            st.endDate = picked;
                            refreshWhen.run();
                        });
            });
        }
        allDaySwitch.setOnCheckedChangeListener((btn, checked) -> {
            if (checked && !st.allDay && st.device
                    && st.endMin == 0 && st.endDate.after(st.date)) {
                // Timed end at midnight = inclusive last day is the day before.
                st.endDate.add(Calendar.DAY_OF_MONTH, -1);
            }
            st.allDay = checked;
            if (!checked && st.startMin < 0) {
                st.startMin = 9 * 60;
                st.endMin = st.device && st.endDate.after(st.date)
                        ? 17 * 60 : 10 * 60;
            }
            refreshWhen.run();
        });
        startRow.row.setOnClickListener(v -> {
            if (st.readOnly) return;
            int init = st.startMin >= 0 ? st.startMin : 9 * 60;
            DateTimePicker.showTime(a, init,
                    picked -> {
                        st.startMin = picked;
                        boolean sameDay = !st.device
                                || sameDay(st.date, st.endDate);
                        if (sameDay && st.endMin >= 0
                                && st.endMin <= st.startMin) {
                            st.endMin = st.startMin + 60 <= 1439
                                    ? st.startMin + 60 : -1;
                        }
                        refreshWhen.run();
                    });
        });
        if (startRow.clear != null) {
            startRow.clear.setOnClickListener(v -> {
                st.startMin = -1;
                st.endMin = -1;
                refreshWhen.run();
            });
        }
        endRow.row.setOnClickListener(v -> {
            if (st.readOnly) return;
            if (st.startMin < 0) {
                a.toast(SettingsScreen.t("Set a start time first", "حدّد وقت البداية أولًا"));
                return;
            }
            int init = st.endMin >= 0 ? st.endMin
                    : Math.min(st.startMin + 60, 1439);
            DateTimePicker.showTime(a, init,
                    picked -> {
                        boolean sameDay = !st.device
                                || sameDay(st.date, st.endDate);
                        if (sameDay && picked <= st.startMin) {
                            a.toast(SettingsScreen.t("End time must be after the start", "يجب أن يكون وقت النهاية بعد البداية"));
                            return;
                        }
                        st.endMin = picked;
                        refreshWhen.run();
                    });
        });
        if (endRow.clear != null) {
            endRow.clear.setOnClickListener(v -> {
                st.endMin = -1;
                refreshWhen.run();
            });
        }

        // Reminder: Orbit events only. Phone events keep the reminders
        // already set in the phone calendar; Orbit doesn't duplicate them.
        root.addView(Ui.sectionLabel(a, SettingsScreen.t("Reminder", "التذكير")));
        if (st.device) {
            TextView note = Ui.text(a, SettingsScreen.t("Reminders for phone-calendar events "
                    + "are handled by your phone calendar, so they stay as "
                    + "they are when you edit here.", "يتولى تقويم هاتفك تذكيرات أحداثه، لذا تبقى كما هي عند التعديل هنا."), 14, Ui.MUTED, false);
            LinearLayout.LayoutParams noteLp = Ui.matchWrap();
            noteLp.bottomMargin = Ui.dp(a, 8);
            note.setLayoutParams(noteLp);
            root.addView(note);
        } else {
            final int[] remValues = {-1, 0, 10, 60, 1440};
            final String[] remLabels = {
                    SettingsScreen.t("None", "بلا"), SettingsScreen.t("At time", "في وقته"),
                    SettingsScreen.t("10 min", "10 دقائق"), SettingsScreen.t("1 hour", "ساعة"),
                    SettingsScreen.t("1 day", "يوم")};
            final List<Button> remChips = new ArrayList<>();
            LinearLayout remRow = Ui.wrapRow(a);

            // Ring toggle: reminder rings like an alarm instead of a
            // quiet notification. Only meaningful with a reminder set.
            final LinearLayout ringRow = Ui.row(a);
            ringRow.setGravity(Gravity.CENTER_VERTICAL);
            ringRow.setBackground(Ui.glassBg(a, 16));
            Ui.tile(ringRow);
            int rp = Ui.dp(a, 14);
            ringRow.setPadding(rp, rp, rp, rp);
            LinearLayout.LayoutParams ringLp = Ui.matchWrap();
            ringLp.topMargin = Ui.dp(a, 10);
            ringRow.setLayoutParams(ringLp);
            final View ringIcon = Icons.make(a, "bell",
                    st.ring ? Ui.RED : Ui.FAINT, 20);
            ringRow.addView(ringIcon);
            LinearLayout ringCol = Ui.column(a);
            ringCol.setPadding(Ui.dp(a, 12), 0, 0, 0);
            TextView ringTitle = Ui.text(a, SettingsScreen.t("Ring like an alarm", "الرنين مثل المنبّه"), 16, Ui.TEXT, true);
            Ui.singleLine(ringTitle);
            ringCol.addView(ringTitle);
            ringCol.addView(Ui.text(a, SettingsScreen.t("The reminder rings out loud until "
                    + "you dismiss it, instead of a silent notification.", "يرنّ التذكير بصوت عالٍ حتى توقفه، بدلًا من إشعار صامت."),
                    13, Ui.MUTED, false));
            ringRow.addView(ringCol, Ui.weight(1f));
            final Switch ringSwitch = makeSwitch(a, st.ring);
            ringRow.addView(ringSwitch);
            final Runnable refreshRing = () -> {
                boolean enabled = st.reminderMin >= 0;
                ringSwitch.setEnabled(enabled);
                ringRow.setAlpha(enabled ? 1f : 0.45f);
                if (ringIcon instanceof Icons.IconView) {
                    ((Icons.IconView) ringIcon).setColor(
                            st.ring && enabled ? Ui.RED : Ui.FAINT);
                }
            };
            ringSwitch.setOnCheckedChangeListener((btn, checked) -> {
                st.ring = checked;
                refreshRing.run();
            });

            for (int i = 0; i < remValues.length; i++) {
                final int value = remValues[i];
                Button chip = Ui.chip(a, remLabels[i], st.reminderMin == value);
                chip.setOnClickListener(v -> {
                    st.reminderMin = value;
                    for (int j = 0; j < remChips.size(); j++) {
                        restyleChip(a, remChips.get(j), remValues[j] == value);
                    }
                    refreshRing.run();
                });
                Ui.singleLine(chip);
                remChips.add(chip);
                remRow.addView(chip);
            }
            root.addView(remRow);
            root.addView(ringRow);
            root.addView(Ui.spacer(a, 8));
            refreshRing.run();
        }

        // Save target (only for new events while sync is on)
        final TextView targetNote = Ui.text(a, "", 13, Ui.AMBER, false);
        if (isNew && syncActive) {
            root.addView(Ui.sectionLabel(a, SettingsScreen.t("Save to", "الحفظ في")));
            final List<Button> targetBtns = new ArrayList<>();
            final List<Long> targetIds = new ArrayList<>();
            Button orbitBtn = targetButton(a, SettingsScreen.t("●  Orbit only (this phone)", "●  Orbit فقط (هذا الهاتف)"), true);
            targetBtns.add(orbitBtn);
            targetIds.add(-1L);
            root.addView(orbitBtn);
            for (CalendarSync.CalInfo cal : writable) {
                String label = "●  " + cal.name;
                if (!cal.account.isEmpty()
                        && !cal.account.equalsIgnoreCase(cal.name)) {
                    label += "  ·  " + cal.account;
                }
                Button b = targetButton(a, label, false);
                targetBtns.add(b);
                targetIds.add(cal.id);
                root.addView(b);
            }
            if (writable.isEmpty()) {
                root.addView(Ui.text(a, SettingsScreen.t("No writable phone calendars found, so "
                        + "this event will stay in Orbit.", "لا يوجد تقويم هاتف قابل للكتابة، لذا سيبقى الحدث في Orbit."), 13, Ui.MUTED, false));
            }
            for (int i = 0; i < targetBtns.size(); i++) {
                final int idx = i;
                targetBtns.get(i).setOnClickListener(v -> {
                    st.targetCalendarId = targetIds.get(idx);
                    st.targetName = idx == 0 ? "" : writable.get(idx - 1).name;
                    for (int j = 0; j < targetBtns.size(); j++) {
                        restyleChip(a, targetBtns.get(j), j == idx);
                    }
                    boolean phone = st.targetCalendarId >= 0;
                    fillBanner(bannerTexts[0], bannerTexts[1], phone,
                            st.targetName,
                            phone ? writable.get(idx - 1).account : "");
                    targetNote.setText(!phone ? ""
                            : SettingsScreen.t("This event will live in your phone calendar (not "
                            + "duplicated in Orbit). Reminders for it are handled "
                            + "by your system calendar app", "سيُحفظ هذا الحدث في تقويم هاتفك دون نسخة في Orbit، ويتولى تطبيق تقويم النظام تذكيراته")
                            + (st.reminderMin >= 0
                                    ? SettingsScreen.t(", so the reminder and ring settings above "
                                            + "won't be set by Orbit.", "، لذا لن يضبط Orbit إعدادَي التذكير والرنين أعلاه.")
                                    : "."));
                });
            }
            LinearLayout.LayoutParams noteLp = Ui.matchWrap();
            noteLp.topMargin = Ui.dp(a, 4);
            noteLp.bottomMargin = Ui.dp(a, 8);
            targetNote.setLayoutParams(noteLp);
            root.addView(targetNote);
        }

        // Save / share / delete
        if (!st.readOnly) {
            Button save = Ui.button(a, st.device
                    ? (st.recurring ? SettingsScreen.t("Save series", "حفظ السلسلة") : SettingsScreen.t("Save to phone calendar", "حفظ في تقويم الهاتف"))
                    : existing == null ? SettingsScreen.t("Add event", "إضافة الحدث") : SettingsScreen.t("Save changes", "حفظ التغييرات"), true);
            Ui.singleLine(save);
            LinearLayout.LayoutParams saveLp = Ui.matchWrap();
            saveLp.topMargin = Ui.dp(a, 10);
            save.setLayoutParams(saveLp);
            save.setOnClickListener(v -> saveEvent(a, existing, st,
                    titleIn.getText().toString(), descIn.getText().toString(),
                    locationIn.getText().toString()));
            root.addView(save);
        }

        if (existing != null || st.device) {
            Button share = Ui.button(a, SettingsScreen.t("Share event", "مشاركة الحدث"), false);
            Ui.singleLine(share);
            LinearLayout.LayoutParams shareLp = Ui.matchWrap();
            shareLp.topMargin = Ui.dp(a, 10);
            share.setLayoutParams(shareLp);
            share.setOnClickListener(v -> {
                StringBuilder sb = new StringBuilder();
                sb.append(titleIn.getText().toString().trim());
                sb.append("\n").append(Ui.prettyDate(st.date));
                if (st.device && !sameDay(st.date, st.endDate)) {
                    sb.append(" – ").append(Ui.prettyDate(st.endDate));
                }
                if (st.allDay) sb.append(SettingsScreen.t(" · All day", " · طوال اليوم"));
                else if (st.startMin >= 0) {
                    sb.append(" · ").append(fmtMin(a, st.startMin));
                    if (st.endMin >= 0
                            && (st.endMin > st.startMin || st.device)) {
                        sb.append(" – ").append(fmtMin(a, st.endMin));
                    }
                }
                String loc = locationIn.getText().toString().trim();
                if (!loc.isEmpty()) sb.append("\n📍 ").append(loc);
                String desc = descIn.getText().toString().trim();
                if (!desc.isEmpty()) sb.append("\n").append(desc);
                a.shareText(sb.toString());
            });
            root.addView(share);
        }

        if ((existing != null || st.device) && !st.readOnly) {
            Button delete = Ui.button(a, st.device && st.recurring
                    ? SettingsScreen.t("Delete series", "حذف السلسلة") : SettingsScreen.t("Delete event", "حذف الحدث"), false);
            Ui.singleLine(delete);
            delete.setTextColor(Ui.RED);
            delete.setBackground(Ui.glassTint(a, 16, Ui.RED));
            LinearLayout.LayoutParams delLp = Ui.matchWrap();
            delLp.topMargin = Ui.dp(a, 10);
            delLp.bottomMargin = Ui.dp(a, 20);
            delete.setLayoutParams(delLp);
            final String shownTitle = titleIn.getText().toString().trim();
            delete.setOnClickListener(v -> confirmDelete(a, existing, st,
                    titleIn.getText().toString().trim().isEmpty()
                            ? shownTitle : titleIn.getText().toString().trim()));
            root.addView(delete);
        }
    }

    private static void confirmDelete(final MainActivity a, final JSONObject existing,
                                      final EditorState st, String shownTitle) {
        String name = shownTitle == null || shownTitle.isEmpty()
                ? SettingsScreen.t("This event", "هذا الحدث") : SettingsScreen.t("\"", "«") + shownTitle + SettingsScreen.t("\"", "»");
        if (st.device) {
            String msg = st.recurring
                    ? SettingsScreen.t(name + " is a repeating event. Deleting removes the "
                            + "whole series — every occurrence — from "
                            + st.deviceCalendarName + ", and that deletion "
                            + "syncs to your account. This can't be undone here.",
                            name + " حدث متكرر. سيؤدي الحذف إلى إزالة السلسلة كاملة بكل تكراراتها من " + st.deviceCalendarName + "، ويُزامَن الحذف مع حسابك. لا يمكن التراجع من هنا.")
                    : SettingsScreen.t(name + " will be deleted from " + st.deviceCalendarName
                            + ", and that deletion syncs to your account. "
                            + "This can't be undone here.",
                            "سيُحذف " + name + " من " + st.deviceCalendarName + "، ويُزامَن الحذف مع حسابك. لا يمكن التراجع من هنا.");
            GlassDialog.confirm(a,
                    st.recurring ? SettingsScreen.t("Delete whole series?", "حذف السلسلة كاملة؟") : SettingsScreen.t("Delete event?", "حذف الحدث؟"),
                    msg, st.recurring ? SettingsScreen.t("Delete series", "حذف السلسلة") : SettingsScreen.t("Delete", "حذف"), true,
                    () -> attemptDeleteDevice(a, st));
        } else {
            GlassDialog.confirm(a, SettingsScreen.t("Delete event?", "حذف الحدث؟"),
                    SettingsScreen.t(name + " will be removed from Orbit.", "سيُزال " + name + " من Orbit."),
                    SettingsScreen.t("Delete", "حذف"), true, () -> {
                        long id = existing.optLong("id", -1);
                        JSONObject all = removeEventById(a, id);
                        a.store.saveEvents(all);
                        Reminders.cancelEvent(a, id);
                        a.toast(SettingsScreen.t("Event deleted", "تم حذف الحدث"));
                        a.goTab("calendar");
                    });
        }
    }

    private static void attemptDeleteDevice(final MainActivity a,
                                            final EditorState st) {
        if (!CalendarSync.hasWrite(a)) {
            offerCalendarPermission(a, "delete this event",
                    () -> attemptDeleteDevice(a, st));
            return;
        }
        if (CalendarSync.deleteEvent(a, st.deviceEventId)) {
            a.toast(st.recurring
                    ? SettingsScreen.t("Series deleted from ", "حُذفت السلسلة من ") + st.deviceCalendarName
                    : SettingsScreen.t("Deleted from ", "تم الحذف من ") + st.deviceCalendarName);
            a.goTab("calendar");
        } else {
            infoDialog(a, SettingsScreen.t("Couldn't delete", "تعذّر الحذف"),
                    SettingsScreen.t("Your phone calendar didn't accept the deletion. The "
                            + "event may already be gone, or this calendar "
                            + "may be read-only. Nothing was changed in Orbit.", "لم يقبل تقويم هاتفك الحذف. ربما حُذف الحدث مسبقًا أو أن التقويم للقراءة فقط. لم يتغير شيء في Orbit."));
        }
    }

    private static Button targetButton(MainActivity a, String label, boolean selectedBtn) {
        Button b = Ui.chip(a, label, selectedBtn);
        b.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        b.setPadding(Ui.dp(a, 16), Ui.dp(a, 10), Ui.dp(a, 16), Ui.dp(a, 10));
        Ui.singleLine(b);
        LinearLayout.LayoutParams lp = Ui.matchWrap();
        lp.bottomMargin = Ui.dp(a, 8);
        b.setLayoutParams(lp);
        return b;
    }

    private static ValueRow valueRow(MainActivity a, String icon, String label,
                                     String value, boolean clearable) {
        ValueRow vr = new ValueRow();
        // At large font a long value ("Wednesday, 24 December 2026")
        // crushes the label inline, so the value stacks under it.
        boolean stack = Ui.largeFont(a);
        vr.row = stack ? Ui.column(a) : Ui.row(a);
        vr.row.setPadding(0, Ui.dp(a, 4), 0, Ui.dp(a, 4));
        vr.row.setMinimumHeight(Ui.dp(a, 48));
        LinearLayout labelRow = stack ? Ui.row(a) : vr.row;
        labelRow.addView(Icons.make(a, icon, Ui.TEAL, 19));
        TextView labelTv = Ui.text(a, "  " + label, 16, Ui.TEXT, false);
        Ui.singleLine(labelTv);
        labelRow.addView(labelTv, Ui.weight(1f));
        vr.value = Ui.text(a, value, 15, Ui.TEAL, true);
        Ui.singleLine(vr.value);
        if (stack) {
            vr.row.addView(labelRow);
            vr.value.setPadding(Ui.dp(a, 27), Ui.dp(a, 2), 0, 0);
            vr.row.addView(vr.value);
        } else {
            vr.row.addView(vr.value);
        }
        if (clearable) {
            LinearLayout clear = Ui.column(a);
            clear.setGravity(Gravity.CENTER);
            int size = Ui.dp(a, 44);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(size, size);
            lp.setMarginStart(Ui.dp(a, 6));
            clear.setLayoutParams(lp);
            clear.addView(Icons.make(a, "x", Ui.FAINT, 15));
            clear.setClickable(true);
            clear.setContentDescription(SettingsScreen.t("Clear ", "مسح ") + label);
            Ui.pressFeedback(clear);
            vr.clear = clear;
            labelRow.addView(clear);
        }
        vr.row.setClickable(true);
        Ui.pressFeedback(vr.row);
        return vr;
    }

    private static void saveEvent(final MainActivity a, JSONObject existing,
                                  final EditorState st, final String rawTitle,
                                  final String rawDesc, final String rawLocation) {
        if (st.committed) return;
        String title = rawTitle.trim();
        if (title.isEmpty()) {
            a.toast(SettingsScreen.t("Give the event a title first", "أدخل عنوانًا للحدث أولًا"));
            return;
        }
        String desc = rawDesc.trim();
        String location = rawLocation.trim();

        if (st.device) {
            saveDeviceEvent(a, st, title, desc, location);
            return;
        }
        String key = MainActivity.dateKey(st.date);

        // Saving into a phone calendar: insert there, no Orbit duplicate.
        if (existing == null && st.targetCalendarId >= 0) {
            if (!CalendarSync.hasWrite(a)) {
                offerCalendarPermission(a, "save this event",
                        () -> saveEvent(a, existing, st, rawTitle, rawDesc,
                                rawLocation));
                return;
            }
            long begin, end;
            if (st.allDay) {
                begin = CalendarSync.Pure.allDayUtcMillis(
                        st.date.get(Calendar.YEAR), st.date.get(Calendar.MONTH),
                        st.date.get(Calendar.DAY_OF_MONTH));
                end = begin + CalendarSync.Pure.DAY_MS;
            } else {
                int start = st.startMin >= 0 ? st.startMin : 9 * 60;
                int endMin = st.endMin > start ? st.endMin : start + 60;
                String tz = TimeZone.getDefault().getID();
                begin = CalendarSync.Pure.wallMillis(
                        st.date.get(Calendar.YEAR), st.date.get(Calendar.MONTH),
                        st.date.get(Calendar.DAY_OF_MONTH), start, tz);
                end = CalendarSync.Pure.wallMillis(
                        st.date.get(Calendar.YEAR), st.date.get(Calendar.MONTH),
                        st.date.get(Calendar.DAY_OF_MONTH), endMin, tz);
            }
            boolean ok = CalendarSync.insertEvent(a, st.targetCalendarId,
                    title, desc, location, begin, end, st.allDay);
            if (!ok) {
                infoDialog(a, SettingsScreen.t("Couldn't save", "تعذّر الحفظ"),
                        SettingsScreen.t("Your phone calendar didn't accept this event. It "
                                + "may be read-only. Nothing was saved — your "
                                + "text is still here if you want to save it "
                                + "to Orbit instead.", "لم يقبل تقويم هاتفك هذا الحدث، فقد يكون للقراءة فقط. لم يُحفظ شيء، ونصّك لا يزال هنا إن أردت حفظه في Orbit."));
                return;
            }
            st.committed = true;
            selected = (Calendar) st.date.clone();
            anchor = (Calendar) st.date.clone();
            a.toast(SettingsScreen.t("Added to ", "تمت الإضافة إلى ") + st.targetName);
            a.goTab("calendar");
            return;
        }

        // Orbit event (new or edited; date may have moved).
        long id = existing != null ? existing.optLong("id", Store.newId())
                : Store.newId();
        JSONObject ev = new JSONObject();
        try {
            ev.put("id", id);
            ev.put("title", title);
            ev.put("desc", desc);
            ev.put("location", location);
            ev.put("startMin", st.allDay ? -1 : st.startMin);
            ev.put("endMin", st.allDay ? -1 : st.endMin);
            ev.put("allDay", st.allDay);
            ev.put("reminderMin", st.reminderMin);
            ev.put("ring", st.ring);
            if (st.sound != null && !st.sound.isEmpty()) {
                ev.put("sound", st.sound);
            }
            ev.put("source", "orbit");
            // Kept for any legacy reader still looking at "time".
            ev.put("time", !st.allDay && st.startMin >= 0
                    ? String.format(Locale.US, "%02d:%02d",
                            st.startMin / 60, st.startMin % 60) : "");
        } catch (Exception ignored) {}

        JSONObject all = existing != null ? removeEventById(a, id) : a.store.events();
        JSONArray day = all.optJSONArray(key);
        if (day == null) day = new JSONArray();
        day.put(ev);
        try { all.put(key, day); } catch (Exception ignored) {}
        a.store.saveEvents(all);
        st.committed = true;

        Reminders.scheduleEvent(a, ev, key); // also cancels when reminder is off
        selected = (Calendar) st.date.clone();
        anchor = (Calendar) st.date.clone();
        a.toast(existing == null ? SettingsScreen.t("Event added", "تمت إضافة الحدث") : SettingsScreen.t("Event saved", "تم حفظ الحدث"));
        a.goTab("calendar");
        if (st.reminderMin >= 0) Reminders.maybeRequestNotificationPermission(a);
    }

    /**
     * Save an edited phone-calendar event back to CalendarContract.
     * Wall-clock times are picked in the device timezone and written as
     * absolute millis; the event's own EVENT_TIMEZONE label is preserved
     * by CalendarSync (all-day events are UTC-midnight based, end
     * exclusive, with the editor showing the inclusive last day).
     */
    private static void saveDeviceEvent(final MainActivity a, final EditorState st,
                                        final String title, final String desc,
                                        final String location) {
        long begin, end;
        if (st.allDay) {
            begin = CalendarSync.Pure.allDayUtcMillis(
                    st.date.get(Calendar.YEAR), st.date.get(Calendar.MONTH),
                    st.date.get(Calendar.DAY_OF_MONTH));
            end = CalendarSync.Pure.allDayEndExclusiveUtcMillis(
                    st.endDate.get(Calendar.YEAR), st.endDate.get(Calendar.MONTH),
                    st.endDate.get(Calendar.DAY_OF_MONTH));
        } else {
            int start = st.startMin >= 0 ? st.startMin : 9 * 60;
            int endMin = st.endMin >= 0 ? st.endMin : start + 60;
            String tz = TimeZone.getDefault().getID();
            begin = CalendarSync.Pure.wallMillis(
                    st.date.get(Calendar.YEAR), st.date.get(Calendar.MONTH),
                    st.date.get(Calendar.DAY_OF_MONTH), start, tz);
            end = CalendarSync.Pure.wallMillis(
                    st.endDate.get(Calendar.YEAR), st.endDate.get(Calendar.MONTH),
                    st.endDate.get(Calendar.DAY_OF_MONTH), endMin, tz);
        }
        String error = CalendarSync.Pure.validate(title, begin, end, st.allDay);
        if (error != null) {
            a.toast(error);
            return;
        }
        if (!st.deviceWritable) {
            infoDialog(a, SettingsScreen.t("Read-only calendar", "تقويم للقراءة فقط"),
                    SettingsScreen.t("This calendar doesn't allow edits, so the event can't "
                            + "be changed here. Nothing was saved.", "لا يسمح هذا التقويم بالتعديل، لذا لا يمكن تغيير الحدث هنا. لم يُحفظ شيء."));
            return;
        }
        if (!CalendarSync.hasWrite(a)) {
            offerCalendarPermission(a, "save your changes",
                    () -> saveDeviceEvent(a, st, title, desc, location));
            return;
        }
        boolean ok = CalendarSync.updateEvent(a, st.deviceEventId, title, desc,
                location, begin, end, st.allDay, st.recurring,
                st.deviceTimezone, st.deviceEndTimezone);
        if (!ok) {
            infoDialog(a, SettingsScreen.t("Couldn't save", "تعذّر الحفظ"),
                    SettingsScreen.t("Your phone calendar didn't accept the change. The event "
                            + "may have been deleted elsewhere, or this "
                            + "calendar may be read-only. Your edits are "
                            + "still on screen — nothing was changed.", "لم يقبل تقويم هاتفك التغيير. ربما حُذف الحدث من مكان آخر أو أن التقويم للقراءة فقط. تعديلاتك لا تزال على الشاشة ولم يتغير شيء."));
            return;
        }
        st.committed = true;
        if (!st.recurring) {
            // Jump to the (possibly moved) event. For a series, stay on the
            // day the owner was looking at instead of the series start.
            selected = (Calendar) st.date.clone();
            anchor = (Calendar) st.date.clone();
        }
        a.toast(st.recurring
                ? SettingsScreen.t("Series saved to ", "حُفظت السلسلة في ") + st.deviceCalendarName
                : SettingsScreen.t("Saved to ", "تم الحفظ في ") + st.deviceCalendarName);
        a.goTab("calendar");
    }

    /** All events with the given id removed (unsaved; caller persists). */
    private static JSONObject removeEventById(MainActivity a, long id) {
        JSONObject all = a.store.events();
        List<String> keys = new ArrayList<>();
        Iterator<String> it = all.keys();
        while (it.hasNext()) keys.add(it.next());
        for (String key : keys) {
            JSONArray day = all.optJSONArray(key);
            if (day == null) continue;
            JSONArray kept = Store.removeById(day, id);
            try {
                if (kept.length() == 0) all.remove(key);
                else all.put(key, kept);
            } catch (Exception ignored) {}
        }
        return all;
    }

    // ================= Swipe container =================

    /**
     * Vertical column that claims clearly-horizontal drags from the
     * surrounding ScrollView and reports them as period swipes.
     * dir +1 = swipe left = next period; -1 = swipe right = previous.
     * The content follows the finger a little, then either commits
     * (past ~60dp) or springs back. Taps and vertical scrolls pass through.
     */
    private static final class SwipeLayout extends LinearLayout {
        interface OnSwipe { void onSwipe(int dir); }

        OnSwipe onSwipe;
        private float downX, downY;
        private boolean dragging;
        private float lastX, velX;   // smoothed finger velocity, px/s
        private long lastT;

        /**
         * Grabbing mid-entrance/settle: spring home instead of
         * freezing faded/offset (plain tap) — if the touch becomes
         * a drag, MOVE cancels this and the finger takes over.
         */
        private void grabSettle() {
            if (getTranslationX() != 0f || getAlpha() != 1f) {
                Motion.to(this, 1f, 0f, 0f, Float.NaN,
                        MotionLogic.SNAPPY);
            }
        }

        SwipeLayout(Context c) {
            super(c);
            // Must consume DOWN on empty areas or MOVE never arrives here.
            setClickable(true);
        }

        @Override
        public boolean onInterceptTouchEvent(MotionEvent ev) {
            switch (ev.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX = ev.getX();
                    downY = ev.getY();
                    dragging = false;
                    lastX = downX;
                    lastT = ev.getEventTime();
                    velX = 0f;
                    grabSettle();
                    break;
                case MotionEvent.ACTION_MOVE: {
                    float dx = ev.getX() - downX;
                    float dy = ev.getY() - downY;
                    float slop = Ui.dp(getContext(), 14);
                    if (!dragging && Math.abs(dx) > slop
                            && Math.abs(dx) > Math.abs(dy) * 1.6f) {
                        dragging = true;
                        if (getParent() != null) {
                            getParent().requestDisallowInterceptTouchEvent(true);
                        }
                        return true;
                    }
                    break;
                }
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    dragging = false;
                    break;
            }
            return false;
        }

        @Override
        public boolean onTouchEvent(MotionEvent ev) {
            switch (ev.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX = ev.getX();
                    downY = ev.getY();
                    dragging = false;
                    lastX = downX;
                    lastT = ev.getEventTime();
                    velX = 0f;
                    grabSettle();
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (!dragging) {
                        float dx0 = ev.getX() - downX;
                        float dy0 = ev.getY() - downY;
                        if (Math.abs(dx0) > Ui.dp(getContext(), 14)
                                && Math.abs(dx0) > Math.abs(dy0) * 1.6f) {
                            dragging = true;
                            if (getParent() != null) {
                                getParent().requestDisallowInterceptTouchEvent(true);
                            }
                        }
                    }
                    if (dragging) {
                        float dx = ev.getX() - downX;
                        long dt = ev.getEventTime() - lastT;
                        if (dt > 0) {
                            float inst = (ev.getX() - lastX) * 1000f / dt;
                            velX = velX * 0.65f + inst * 0.35f;
                        }
                        lastX = ev.getX();
                        lastT = ev.getEventTime();
                        Motion.cancel(this); // finger owns the transform
                        setTranslationX(dx * 0.35f);
                        setAlpha(Math.max(0.55f,
                                1f - Math.abs(dx) / (Ui.dp(getContext(), 320) * 1f)));
                        return true;
                    }
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL: {
                    if (!dragging) break;
                    dragging = false;
                    float dx = ev.getX() - downX;
                    float threshold = Ui.dp(getContext(), 60);
                    if (ev.getActionMasked() == MotionEvent.ACTION_UP
                            && Math.abs(dx) >= threshold && onSwipe != null) {
                        // Reset before the rerender replaces this view.
                        // Hand finger velocity to the incoming body's
                        // spring settle (see pendingSlideVel).
                        pendingSlideVel = velX;
                        setTranslationX(0f);
                        setAlpha(1f);
                        onSwipe.onSwipe(dx < 0 ? 1 : -1);
                    } else {
                        // Spring back; a fast return fling gets a
                        // whisper of overshoot, a slow release settles
                        // clean. Retargetable: grabbing mid-settle
                        // cancels in ACTION_DOWN, never sticks.
                        boolean fastReturn = Math.abs(velX) > 900f
                                && Math.signum(velX) != Math.signum(dx);
                        Motion.to(this, 1f, 0f, 0f, Float.NaN,
                                fastReturn ? MotionLogic.BOUNCY
                                        : MotionLogic.SNAPPY);
                    }
                    return true;
                }
            }
            return super.onTouchEvent(ev);
        }
    }
}
