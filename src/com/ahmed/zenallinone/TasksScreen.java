package com.ahmed.zenallinone;

import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * Tasks v2: glass cards, priority strip, due date+time with overdue
 * highlighting, per-task reminders, and a full editor sub-screen.
 * Task JSON: {id,title,done,priority,created,dueMillis,reminderMin}
 * (dueMillis 0 = none, reminderMin -1 = none; v1 tasks lack both).
 */
public final class TasksScreen {
    private TasksScreen() {}

    private static String filter = "all";       // all | open | done
    private static int newPriority = 1;         // 0 Low, 1 Normal, 2 High
    private static String draft = "";
    private static long newDue = 0;
    private static int newReminder = -1;

    // Editor draft state (survives rerenders inside the editor).
    private static long editId = -1;
    private static String editTitle = "";
    private static int editPriority = 1;
    private static long editDue = 0;
    private static int editReminder = -1;
    private static boolean editDone = false;
    private static boolean editBaseDone;
    private static String editBase = "";

    private static String prio(int p) {
        return p == 0 ? SettingsScreen.t("Low", "منخفضة")
                : p == 2 ? SettingsScreen.t("High", "عالية")
                : SettingsScreen.t("Normal", "عادية");
    }

    // ---- V4.2 motion state ----
    /** Filter switch: fade/rise the rebuilt cards in (no page flash). */
    private static boolean fadeListNext = false;
    /** Just-added task to pop on the rebuild after adding. */
    private static long pendingNewId = -1;
    private static long pendingNewAtMs = 0L;

    /**
     * Run {@code action} exactly once when the view's exit spring
     * settles — or via a Handler fallback if the view detaches first
     * (Motion drops end actions for detached views, which must never
     * swallow a confirmed delete/toggle).
     */
    private static void afterOut(View v, final Runnable action) {
        final boolean[] fired = {false};
        final Handler handler = new Handler(Looper.getMainLooper());
        final Runnable fire = () -> {
            if (fired[0]) return;
            fired[0] = true;
            // Post out of Motion's ticker: as a spring end action
            // this runs inside the ticker loop, and the action
            // (store delete + rerender) starts/cancels springs —
            // mutating the running list mid-iteration is the
            // V4.3.2 menu-crash class. One loop beat later is
            // invisible (the card is already faded out).
            handler.post(() -> {
                try { action.run(); } catch (Exception ignored) {}
            });
        };
        Motion.out(v, fire);
        handler.postDelayed(fire, 550L);
    }

    /** Read at use time so light/dark theme switches apply.
     *  V4.3 ramp matches the priority icons: muted -> amber -> red. */
    private static int prioColor(int p) {
        return p == 2 ? Ui.RED : p == 1 ? Ui.AMBER : Ui.FAINT;
    }

    /** How each priority is delivered when its reminder fires (v3 alarms). */
    static String priorityCaption(int p) {
        if (p == 2) return SettingsScreen.t("High rings like an alarm — full screen, looping sound.", "الأولوية العالية ترنّ مثل المنبّه: ملء الشاشة وصوت متكرر.");
        if (p == 0) return SettingsScreen.t("Low shows a silent notification. No sound, no buzz.", "الأولوية المنخفضة تعرض إشعارًا صامتًا، دون صوت أو اهتزاز.");
        return SettingsScreen.t("Normal notifies with sound and vibration.", "الأولوية العادية تنبّهك بصوت واهتزاز.");
    }
    private static final int[] REM_MIN = {-1, 0, 10, 60, 1440};
    private static String[] remLabels() {
        return new String[]
            {
            SettingsScreen.t("None", "بلا"), SettingsScreen.t("At due time", "عند الموعد"),
            SettingsScreen.t("10m before", "قبل 10 د"), SettingsScreen.t("1h before", "قبل ساعة"),
            SettingsScreen.t("1d before", "قبل يوم")};
    }

    // ---- Sorting / counts (also used by TodayScreen) ----

    static List<JSONObject> sortedTasks(MainActivity a) {
        List<JSONObject> list = new ArrayList<>();
        JSONArray arr = a.store.tasks();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o != null) list.add(o);
        }
        final long now = System.currentTimeMillis();
        Collections.sort(list, (x, y) -> {
            boolean xd = x.optBoolean("done"), yd = y.optBoolean("done");
            if (xd != yd) return xd ? 1 : -1;                    // done sink
            if (!xd) {
                long xDue = x.optLong("dueMillis", 0);
                long yDue = y.optLong("dueMillis", 0);
                boolean xOver = xDue > 0 && xDue < now;
                boolean yOver = yDue > 0 && yDue < now;
                if (xOver != yOver) return xOver ? -1 : 1;       // overdue first
                if ((xDue > 0) != (yDue > 0)) return xDue > 0 ? -1 : 1; // no-due last
                if (xDue > 0 && xDue != yDue) return Long.compare(xDue, yDue);
            }
            int xp = x.optInt("priority", 1), yp = y.optInt("priority", 1);
            if (xp != yp) return Integer.compare(yp, xp);        // priority desc
            return Long.compare(x.optLong("created"), y.optLong("created"));
        });
        return list;
    }

    static int openCount(MainActivity a) {
        int n = 0;
        JSONArray arr = a.store.tasks();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o != null && !o.optBoolean("done")) n++;
        }
        return n;
    }

    private static int overdueCount(MainActivity a) {
        int n = 0;
        long now = System.currentTimeMillis();
        JSONArray arr = a.store.tasks();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o != null && !o.optBoolean("done")) {
                long due = o.optLong("dueMillis", 0);
                if (due > 0 && due < now) n++;
            }
        }
        return n;
    }

    // ---- Due-date labels ----

    /** "Today 18:00" / "Tomorrow 09:00" / "12 Jan 09:00" (year if not this year). */
    static String dueLabel(android.content.Context c, long dueMillis) {
        boolean h24 = TimeFmt.is24(c);
        Calendar due = Calendar.getInstance();
        due.setTimeInMillis(dueMillis);
        Calendar today = Calendar.getInstance();
        int dayDiff = dayDiff(today, due);
        String time = Ui.ampm(TimeFmt.time(h24, dueMillis));
        if (dayDiff == 0) return SettingsScreen.t("Today ", "اليوم ") + time;
        if (dayDiff == 1) return SettingsScreen.t("Tomorrow ", "غدًا ") + time;
        if (dayDiff == -1) return SettingsScreen.t("Yesterday ", "أمس ") + time;
        String pattern = due.get(Calendar.YEAR) == today.get(Calendar.YEAR)
                ? "d MMM" : "d MMM yyyy";
        return new SimpleDateFormat(pattern, Ui.dateLocale()).format(due.getTime())
                + " " + time;
    }

    private static int dayDiff(Calendar from, Calendar to) {
        Calendar a = (Calendar) from.clone();
        Calendar b = (Calendar) to.clone();
        for (Calendar c : new Calendar[]{a, b}) {
            c.set(Calendar.HOUR_OF_DAY, 0);
            c.set(Calendar.MINUTE, 0);
            c.set(Calendar.SECOND, 0);
            c.set(Calendar.MILLISECOND, 0);
        }
        return (int) Math.round((b.getTimeInMillis() - a.getTimeInMillis()) / 86400000.0);
    }

    private static String reminderLabel(int reminderMin) {
        for (int i = 0; i < REM_MIN.length; i++) {
            if (REM_MIN[i] == reminderMin) return remLabels()[i];
        }
        if (reminderMin < 0) return SettingsScreen.t("None", "بلا");
        return SettingsScreen.t(Reminders.humanMinutes(reminderMin) + " before",
                "قبل " + Ui.arDuration(reminderMin));
    }

    /** Themed date + time picker (24h). Cancelling keeps the old value. */
    static void pickDateTime(final MainActivity a, long initial,
                                     final Consumer<Long> onPicked) {
        DateTimePicker.show(a, initial, onPicked);
    }

    // ---- Small shared widgets ----

    /** 42dp glass square with a centered canvas icon. */
    private static FrameLayout iconButton(android.content.Context a, String kind, int color,
                                          String desc) {
        FrameLayout f = new FrameLayout(a);
        f.setBackground(Ui.glassBg(a, Ui.R_CONTROL));
        f.setClickable(true);
        f.setFocusable(true);
        f.setContentDescription(desc);
        int size = Ui.dp(a, 44);
        f.setLayoutParams(new LinearLayout.LayoutParams(size, size));
        View icon = Icons.make(a, kind, color, 20);
        FrameLayout.LayoutParams ilp = new FrameLayout.LayoutParams(
                Ui.dp(a, 20), Ui.dp(a, 20), Gravity.CENTER);
        f.addView(icon, ilp);
        Ui.pressFeedback(f);
        return f;
    }

    /**
     * Priority picker (V4.3): icon-only buttons — chevron-down /
     * equals / double chevron-up in muted -> amber -> red — with a
     * tinted fill + 2dp ring on the selected one. Fixed 48dp
     * targets, so large font can never crush them (the v4 "High"
     * wrap class is gone with the text); the caption under the
     * selector still spells out what the chosen level does.
     * Long-press shows the level name as a tooltip.
     */
    static View prioritySelector(final android.content.Context a, String label,
                                         int selected,
                                         final Consumer<Integer> onPick) {
        LinearLayout buttons = Ui.row(a);
        buttons.setClipChildren(false);
        for (int i = 0; i < 3; i++) {
            final int p = i;
            boolean sel = selected == i;
            FrameLayout btn = new FrameLayout(a);
            GradientDrawable bg = sel
                    ? Ui.selectedBg(a, 16, prioColor(p)) : Ui.glassBg(a, 16);
            if (sel) bg.setStroke(Ui.dp(a, 2), prioColor(p));
            btn.setBackground(bg);
            btn.setClickable(true);
            btn.setFocusable(true);
            btn.setSelected(sel);
            btn.setContentDescription(SettingsScreen.t(prio(p) + " priority", "أولوية " + prio(p))
                    + (sel ? SettingsScreen.t(", selected", "، محدّدة") : ""));
            btn.setTooltipText(SettingsScreen.t(prio(p) + " priority", "أولوية " + prio(p)));
            int size = Ui.dp(a, 48);
            LinearLayout.LayoutParams blp =
                    new LinearLayout.LayoutParams(size, size);
            if (i > 0) blp.setMarginStart(Ui.dp(a, 10));
            btn.setLayoutParams(blp);
            // Colour ramp always visible; unselected sits at
            // reduced alpha so the ringed one clearly wins.
            int iconColor = prioColor(p);
            if (!sel) {
                iconColor = Color.argb(150, Color.red(iconColor),
                        Color.green(iconColor), Color.blue(iconColor));
            }
            View icon = Icons.make(a, Icons.priorityKind(p), iconColor, 24);
            btn.addView(icon, new FrameLayout.LayoutParams(
                    Ui.dp(a, 24), Ui.dp(a, 24), Gravity.CENTER));
            Ui.pressFeedback(btn);
            btn.setOnClickListener(v -> {
                Motion.tick(v);
                Ui.armSelector("prio" + label);
                onPick.accept(p);
            });
            buttons.addView(btn);
            if (sel) {
                Ui.slideSelector(buttons, "prio" + label, btn, Ui.glassBg(a, 16));
            }
        }
        if (label == null) return buttons;
        TextView labelTv = Ui.text(a, label, 13, Ui.MUTED, true);
        Ui.singleLine(labelTv);
        if (Ui.largeFont(a)) {
            LinearLayout col = Ui.column(a);
            labelTv.setPadding(0, 0, 0, Ui.dp(a, 8));
            col.addView(labelTv);
            col.addView(buttons);
            return col;
        }
        LinearLayout row = Ui.row(a);
        labelTv.setPadding(0, 0, Ui.dp(a, 10), 0);
        row.addView(labelTv);
        row.addView(buttons);
        return row;
    }

    /**
     * Due-date control: icon + date + Set/Change (+ clear). At large
     * font the actions drop to their own wrapping row under the date
     * instead of crushing it; the date itself ellipsizes last-resort.
     */
    static View dueControl(final android.content.Context a, long due,
                                   boolean overdue, boolean pickSelected,
                                   final Runnable onPick, final Runnable onClear) {
        LinearLayout head = Ui.row(a);
        head.addView(Icons.make(a, "calendar", due > 0 ? Ui.TEAL : Ui.FAINT, 20));
        TextView dueTv = Ui.text(a, due > 0
                ? "  " + (overdue ? SettingsScreen.t("Overdue · ", "متأخرة · ") : SettingsScreen.t("Due ", "الموعد ")) + dueLabel(a, due)
                : SettingsScreen.t("  No due date", "  بلا موعد"), 14,
                overdue ? Ui.RED : due > 0 ? Ui.TEXT : Ui.MUTED, due > 0);
        Ui.singleLine(dueTv);
        head.addView(dueTv, Ui.weight(1f));

        LinearLayout actions = Ui.wrapRow(a);
        Button pick = Ui.noMargins(Ui.chip(a, due > 0 ? SettingsScreen.t("Change", "تغيير") : SettingsScreen.t("Set due", "تحديد الموعد"),
                pickSelected));
        pick.setOnClickListener(v -> onPick.run());
        actions.addView(pick);
        if (due > 0 && onClear != null) {
            FrameLayout clear = iconButton(a, "x", Ui.FAINT, SettingsScreen.t("Clear due date", "مسح الموعد"));
            clear.setOnClickListener(v -> onClear.run());
            actions.addView(clear);
        }
        if (Ui.largeFont(a)) {
            LinearLayout col = Ui.column(a);
            col.addView(head);
            actions.setPadding(0, Ui.dp(a, 8), 0, 0);
            col.addView(actions);
            return col;
        }
        head.addView(actions, Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        return head;
    }

    /**
     * Reminder picker: chips keep their horizontal scroll row (v3,
     * confirmed good), but the label stacks above it at large font so
     * it can't scroll away or squeeze the first chip.
     */
    private static View reminderControl(final MainActivity a, String label,
                                        int selected,
                                        final Consumer<Integer> onPick) {
        LinearLayout row = Ui.row(a);
        row.addView(Icons.make(a, "bell", selected >= 0 ? Ui.AMBER : Ui.FAINT, 18));
        if (label != null && !Ui.largeFont(a)) {
            TextView labelTv = Ui.text(a, "  " + label + "  ", 13, Ui.MUTED, true);
            Ui.singleLine(labelTv);
            row.addView(labelTv);
        } else {
            row.addView(Ui.text(a, "  ", 13, Ui.MUTED, true));
        }
        for (int i = 0; i < REM_MIN.length; i++) {
            final int mins = REM_MIN[i];
            Button chip = Ui.chip(a, remLabels()[i], selected == mins);
            chip.setOnClickListener(v -> onPick.accept(mins));
            row.addView(chip);
        }
        View scroll = Ui.scrollRow(a, row);
        if (label == null || !Ui.largeFont(a)) return scroll;
        LinearLayout col = Ui.column(a);
        TextView labelTv = Ui.text(a, label, 13, Ui.MUTED, true);
        Ui.singleLine(labelTv);
        labelTv.setPadding(0, 0, 0, Ui.dp(a, 8));
        col.addView(labelTv);
        col.addView(scroll);
        return col;
    }

    private static TextWatcher draftWatcher(final Consumer<String> sink) {
        return new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int st, int c, int af) {}
            public void onTextChanged(CharSequence s, int st, int b, int c) {
                sink.accept(s.toString());
            }
            public void afterTextChanged(Editable s) {}
        };
    }

    static void saveAddDraft(MainActivity a) {
        if (draft.trim().isEmpty() && newDue == 0) return;
        try {
            a.putDraft("taskAdd", new JSONObject().put("title", draft)
                    .put("priority", newPriority).put("due", newDue)
                    .put("reminder", newReminder));
        } catch (JSONException ignored) {}
    }

    private static void restoreAddDraft(MainActivity a) {
        if (!draft.isEmpty() || newDue != 0) return;
        JSONObject d = Drafts.take(a, "taskAdd");
        if (d == null) return;
        draft = d.optString("title", "");
        newPriority = Math.max(0, Math.min(2, d.optInt("priority", 1)));
        newDue = d.optLong("due", 0);
        newReminder = d.optInt("reminder", -1);
    }

    // ---- Main list screen ----

    public static Runnable build(final MainActivity a, LinearLayout root) {
        root.setLayoutDirection(Ui.dir());
        root.addView(Ui.toolHeader(a, "tasks", Ui.title(a, SettingsScreen.t("Tasks", "المهام"))));
        int open = openCount(a);
        int overdue = overdueCount(a);
        String sub = open == 0
                ? SettingsScreen.t("All clear. Nothing hanging over you.", "انتهى كل شيء. لا شيء ينتظرك.")
                : Ui.count(open, "open task", "open tasks", "مهمة مفتوحة واحدة", "مهمتان مفتوحتان", "مهام مفتوحة", "مهمة مفتوحة", "مهمة مفتوحة")
                        + (overdue > 0 ? SettingsScreen.t(" · " + overdue + " overdue", " · المتأخرة: " + overdue) : "")
                        + SettingsScreen.t(" — let's knock them out.", " — لننجزها.");
        root.addView(Ui.subtitle(a, sub));

        restoreAddDraft(a);
        buildAddForm(a, root);

        // Filters (wrapping row: never crushes at large font)
        LinearLayout filterRow = Ui.wrapRow(a);
        String[][] filters = {{"all", SettingsScreen.t("All", "الكل")},
                {"open", SettingsScreen.t("Open", "المفتوحة")},
                {"done", SettingsScreen.t("Done", "المنجزة")}};
        for (String[] f : filters) {
            final String id = f[0];
            Button chip = Ui.noMargins(Ui.chip(a, f[1], filter.equals(id)));
            chip.setOnClickListener(v -> {
                if (filter.equals(id)) return;
                filter = id;
                Ui.armSelector("taskFilter");
                Motion.tick(v);
                fadeListNext = true;   // cards crossfade-rise in
                a.rerender();
            });
            filterRow.addView(chip);
            if (filter.equals(id)) {
                Ui.slideSelector(filterRow, "taskFilter", chip, Ui.chipIdle(a));
            }
        }
        root.addView(filterRow);
        root.addView(Ui.spacer(a, 16));

        buildList(a, root);
        return null;
    }

    private static void buildAddForm(final MainActivity a, LinearLayout root) {
        LinearLayout card = Ui.card(a);
        card.setBackground(Ui.glassTint(a, 22, Ui.TEAL));

        LinearLayout addRow = Ui.row(a);
        final EditText input = Ui.input(a, SettingsScreen.t("Add a task…", "أضف مهمة…"), false);
        input.setText(draft);
        input.setSelection(draft.length());
        input.addTextChangedListener(draftWatcher(s -> draft = s));
        input.setImeOptions(EditorInfo.IME_ACTION_DONE);
        LinearLayout.LayoutParams ilp = Ui.weight(1f);
        ilp.setMarginEnd(Ui.dp(a, 10));
        addRow.addView(input, ilp);
        Button add = Ui.button(a, SettingsScreen.t("Add", "إضافة"), true);
        addRow.addView(add);
        card.addView(addRow);
        Tour.mark(addRow, "task.add");
        card.addView(Ui.spacer(a, 12));

        // Priority picker (wraps / stacks label at large font)
        View priority = prioritySelector(a, SettingsScreen.t("Priority:", "الأولوية:"), newPriority,
                p -> { newPriority = p; a.rerender(); });
        card.addView(priority);
        Tour.mark(priority, "task.priority");
        card.addView(Ui.spacer(a, 6));
        card.addView(Ui.text(a, priorityCaption(newPriority), 13, Ui.FAINT, false));
        card.addView(Ui.spacer(a, 10));

        // Due date (actions stack under the date at large font)
        View dueRow = dueControl(a, newDue, false, false,
                () -> pickDateTime(a, newDue, ms -> {
                    newDue = ms;
                    a.rerender();
                }),
                () -> {
                    newDue = 0;
                    newReminder = -1;
                    a.rerender();
                });
        card.addView(dueRow);
        Tour.mark(dueRow, "task.due");

        // Reminder picker (only meaningful once a due date exists;
        // chips scroll, label stacks above at large font)
        if (newDue > 0) {
            card.addView(Ui.spacer(a, 10));
            card.addView(reminderControl(a, SettingsScreen.t("Remind:", "التذكير:"), newReminder,
                    mins -> { newReminder = mins; a.rerender(); }));
        }

        Runnable doAdd = () -> {
            String title = input.getText().toString().trim();
            if (title.isEmpty()) { a.toast(SettingsScreen.t("Type a task first", "اكتب مهمة أولًا")); return; }
            JSONArray arr = a.store.tasks();
            JSONObject t = new JSONObject();
            long newId = Store.newId();
            try {
                t.put("id", newId);
                t.put("title", title);
                t.put("done", false);
                t.put("priority", newPriority);
                t.put("created", System.currentTimeMillis());
                t.put("dueMillis", newDue);
                t.put("reminderMin", newDue > 0 ? newReminder : -1);
                arr.put(t);
            } catch (JSONException ignored) {}
            a.store.saveTasks(arr);
            if (newDue > 0 && newReminder >= 0) {
                Reminders.scheduleTask(a, t);
                Reminders.maybeRequestNotificationPermission(a);
            }
            draft = "";
            newDue = 0;
            newReminder = -1;
            pendingNewId = newId;
            pendingNewAtMs = System.currentTimeMillis();
            a.rerender();
        };
        add.setOnClickListener(v -> doAdd.run());
        input.setOnEditorActionListener((v, actionId, ev) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE) { doAdd.run(); return true; }
            return false;
        });

        root.addView(card);
    }

    private static void buildList(final MainActivity a, LinearLayout root) {
        final int shown;
        boolean anyDone = false;
        long now = System.currentTimeMillis();
        // Entry entrance comes from MainActivity's root stagger
        // (cards are direct children); manual motion here is only
        // for filter switches and the just-added card.
        final boolean fadeIn = fadeListNext;
        fadeListNext = false;
        final long freshId = pendingNewId;
        final boolean freshValid = freshId != -1
                && now - pendingNewAtMs < 5000L;
        pendingNewId = -1;
        final List<View> doneCards = new ArrayList<>();
        final List<JSONObject> rows = new ArrayList<>();
        for (final JSONObject t : sortedTasks(a)) {
            boolean done = t.optBoolean("done");
            if (done) anyDone = true;
            if ("open".equals(filter) && done) continue;
            if ("done".equals(filter) && !done) continue;
            rows.add(t);
        }
        shown = rows.size();
        final View end = new View(a); // late rows go above this
        root.addView(end, new LinearLayout.LayoutParams(0, 0));
        Ui.inChunks(root, rows.size(), a.buildAllRows, i -> {
            JSONObject t = rows.get(i);
            boolean done = t.optBoolean("done");
            LinearLayout card = taskCard(a, t, now);
            int childIndex = root.indexOfChild(end);
            root.addView(card, childIndex);
            if (done) doneCards.add(card);
            boolean isFresh = freshValid && t.optLong("id", -2) == freshId;
            if (!Motion.reducedMotion(a) && (fadeIn || isFresh)) {
                // Crossfade-rise (filter) / pop (just added), landing
                // on the card's resting alpha (done cards sit at .72).
                card.setAlpha(0f);
                card.setTranslationY(Ui.dp(a, 14));
                if (isFresh) {
                    card.setScaleX(0.96f);
                    card.setScaleY(0.96f);
                }
                Motion.to(card, done ? 0.72f : 1f, Float.NaN, 0f,
                        isFresh ? 1f : Float.NaN,
                        isFresh ? MotionLogic.BOUNCY : MotionLogic.GENTLE,
                        fadeIn ? MotionLogic.staggerDelayMs(i) : 0L,
                        null);
            } else if (done && childIndex < 12) {
                // Root stagger enters alpha 0->1, which would erase a
                // done card's resting .72; retarget it back (posted,
                // so it lands after the stagger is set up).
                final View doneCard = card;
                final long delay = MotionLogic.staggerDelayMs(childIndex);
                card.post(() -> Motion.to(doneCard, 0.72f, Float.NaN,
                        Float.NaN, Float.NaN, MotionLogic.GENTLE, delay,
                        null));
            }
        });
        if (shown == 0) {
            View empty = Ui.emptyState(a, "tasks",
                    "done".equals(filter) ? SettingsScreen.t("Nothing completed yet.", "لا توجد مهام منجزة بعد.")
                            : "open".equals(filter) ? SettingsScreen.t("No open tasks. Enjoy the calm.", "لا توجد مهام مفتوحة. استمتع بالهدوء.")
                            : SettingsScreen.t("No tasks yet.\nAdd your first one above.", "لا توجد مهام بعد.\nأضف أولى مهامك أعلاه."));
            root.addView(empty);
            if (fadeIn) Motion.enter(empty, 0L);
        }
        if (anyDone) {
            root.addView(Ui.spacer(a, 6));
            Button clear = Ui.button(a, SettingsScreen.t("Clear completed", "مسح المهام المنجزة"), false);
            clear.setLayoutParams(Ui.matchWrap());
            clear.setOnClickListener(v -> {
                // Done cards spring out together, then rebuild once.
                final boolean[] fired = {false};
                final Runnable fire = () -> {
                    if (fired[0]) return;
                    fired[0] = true;
                    JSONArray arr = a.store.tasks();
                    JSONArray out = new JSONArray();
                    for (int i = 0; i < arr.length(); i++) {
                        JSONObject o = arr.optJSONObject(i);
                        if (o == null) continue;
                        if (o.optBoolean("done")) {
                            Reminders.cancelTask(a, o.optLong("id", -1));
                        } else {
                            out.put(o);
                        }
                    }
                    a.store.saveTasks(out);
                    if ("tasks".equals(a.currentTab())) a.rerender();
                };
                if (doneCards.isEmpty() || Motion.reducedMotion(a)) {
                    fire.run();
                } else {
                    for (View c : doneCards) Motion.out(c, null);
                    new Handler(Looper.getMainLooper())
                            .postDelayed(fire, 220L);
                }
            });
            root.addView(clear);
        }
    }

    private static LinearLayout taskCard(final MainActivity a, final JSONObject t,
                                         long now) {
        final boolean done = t.optBoolean("done");
        final long id = t.optLong("id", -1);
        int prio = Math.max(0, Math.min(2, t.optInt("priority", 1)));
        long due = t.optLong("dueMillis", 0);
        int reminder = t.optInt("reminderMin", -1);
        boolean overdue = !done && due > 0 && due < now;

        LinearLayout card = Ui.card(a);
        card.setPadding(Ui.dp(a, 14), Ui.dp(a, 12), Ui.dp(a, 12), Ui.dp(a, 12));
        if (overdue) {
            card.setBackground(Ui.glassTint(a, 22, Ui.RED));
        } else if (!done && prio == 2) {
            card.setBackground(Ui.glassTint(a, 22, Ui.VIOLET));
        }
        if (done) card.setAlpha(0.72f);
        card.setClickable(true);
        card.setLongClickable(true);
        card.setFocusable(true);
        card.setContentDescription(SettingsScreen.t("Edit task ", "تعديل المهمة ") + t.optString("title", "")
                + SettingsScreen.t(". Long press for actions.", ". اضغط مطولًا لعرض الإجراءات."));
        // Remember the finger position so the long-press menu can
        // grow out of the touch point (same as Notes).
        final float[] touch = {-1f, -1f};
        Ui.pressFeedback(card, ev -> {
            if (ev.getActionMasked() == MotionEvent.ACTION_DOWN
                    || ev.getActionMasked() == MotionEvent.ACTION_MOVE) {
                touch[0] = ev.getRawX();
                touch[1] = ev.getRawY();
            }
        });
        // Guards the complete/delete exit springs against re-entry.
        final boolean[] busy = {false};
        card.setOnClickListener(v -> {
            if (!busy[0]) openEditor(a, t);
        });

        LinearLayout row = Ui.row(a);

        // Priority strip
        View strip = new View(a);
        strip.setBackground(Ui.shape(done ? Ui.FAINT
                : overdue ? Ui.RED : prioColor(prio), 999, a));
        LinearLayout.LayoutParams stripLp = new LinearLayout.LayoutParams(
                Ui.dp(a, 4), ViewGroup.LayoutParams.MATCH_PARENT);
        stripLp.setMarginEnd(Ui.dp(a, 12));
        row.addView(strip, stripLp);

        // Check circle
        final FrameLayout check = new FrameLayout(a);
        check.setBackground(done ? Ui.selectedBg(a, 999, Ui.TEAL) : Ui.controlBg(a, 999));
        check.setClickable(true);
        check.setFocusable(true);
        check.setContentDescription(done ? SettingsScreen.t("Mark as open", "تحديد كمفتوحة") : SettingsScreen.t("Mark as done", "تحديد كمنجزة"));
        int checkSize = Ui.dp(a, 44);
        LinearLayout.LayoutParams checkLp =
                new LinearLayout.LayoutParams(checkSize, checkSize);
        checkLp.setMarginEnd(Ui.dp(a, 12));
        final View checkIcon = Icons.make(a, "check", done ? Ui.TEAL : Ui.FAINT, 20);
        if (!done) checkIcon.setAlpha(0.35f);
        check.addView(checkIcon, new FrameLayout.LayoutParams(
                Ui.dp(a, 20), Ui.dp(a, 20), Gravity.CENTER));
        Ui.pressFeedback(check);
        row.addView(check, checkLp);

        // Title + meta
        LinearLayout mid = Ui.column(a);
        final TextView titleTv = Ui.text(a, t.optString("title", ""), 16,
                done ? Ui.FAINT : Ui.TEXT, false);
        if (done) {
            titleTv.setPaintFlags(titleTv.getPaintFlags() | Paint.STRIKE_THRU_TEXT_FLAG);
        }
        mid.addView(titleTv);
        mid.addView(Ui.spacer(a, 5));

        // Meta wraps as whole units (priority / due / reminder) at
        // large font instead of crushing into the card width.
        LinearLayout meta = Ui.wrapRow(a);
        if (meta instanceof Ui.FlowRow) {
            ((Ui.FlowRow) meta).setGapsDp(10, 6);
        }
        // Priority icon chip (V4.3) as one unbreakable unit; the
        // level name lives in the tooltip / content description.
        LinearLayout prioChip = Ui.row(a);
        prioChip.setBackground(done ? Ui.glassBg(a, 999)
                : Ui.selectedBg(a, 999, prioColor(prio)));
        prioChip.setPadding(Ui.dp(a, 8), Ui.dp(a, 3),
                Ui.dp(a, 8), Ui.dp(a, 3));
        prioChip.setContentDescription(SettingsScreen.t(prio(prio) + " priority", "أولوية " + prio(prio)));
        prioChip.setTooltipText(SettingsScreen.t(prio(prio) + " priority", "أولوية " + prio(prio)));
        prioChip.addView(Icons.make(a, Icons.priorityKind(prio),
                done ? Ui.FAINT : prioColor(prio), 16));
        meta.addView(prioChip);

        if (due > 0) {
            TextView dueChip = Ui.text(a,
                    (overdue ? SettingsScreen.t("Overdue · ", "متأخرة · ") : "") + dueLabel(a, due), 12,
                    overdue ? Ui.RED : done ? Ui.FAINT : Ui.AMBER, true);
            Ui.singleLine(dueChip);
            dueChip.setBackground(overdue ? Ui.glassTint(a, 999, Ui.RED)
                    : Ui.glassBg(a, 999));
            dueChip.setPadding(Ui.dp(a, 9), Ui.dp(a, 3), Ui.dp(a, 9), Ui.dp(a, 3));
            meta.addView(dueChip);
        }
        if (reminder >= 0 && due > 0 && !done) {
            LinearLayout rem = Ui.row(a);
            rem.addView(Icons.make(a, "bell", Ui.AMBER, 14));
            TextView remTv = Ui.text(a, " " + reminderLabel(reminder), 12,
                    Ui.AMBER, false);
            Ui.singleLine(remTv);
            rem.addView(remTv);
            meta.addView(rem);
        }
        mid.addView(meta);
        row.addView(mid, Ui.weight(1f));

        FrameLayout del = iconButton(a, "trash", Ui.FAINT, SettingsScreen.t("Delete task", "حذف المهمة"));
        final Runnable deleteAction = () -> {
            if (busy[0]) return;
            GlassDialog.confirm(a, SettingsScreen.t("Delete task?", "حذف المهمة؟"),
                    SettingsScreen.t("\"" + t.optString("title", "") + "\" will be removed.",
                            "ستُحذف «" + t.optString("title", "") + "»."),
                    () -> {
                        if (busy[0]) return;
                        busy[0] = true;
                        // Card springs out, then the list rebuilds.
                        afterOut(card, () -> {
                            if (a.store == null) return;
                            Reminders.cancelTask(a, id);
                            a.store.saveTasks(Store.removeById(
                                    a.store.tasks(), id));
                            if ("tasks".equals(a.currentTab())) {
                                a.rerender();
                            }
                        });
                    });
        };
        del.setOnClickListener(v -> deleteAction.run());
        row.addView(del);

        // Complete/uncomplete: checkbox pops, strikethrough and
        // title settle, card alpha springs to its resting value,
        // then the data flips and the list rebuilds (spring end
        // action, not a fixed delay; guarded against double-toggle).
        final Runnable toggleAction = () -> {
            if (busy[0]) return;
            busy[0] = true;
            check.setEnabled(false);
            Motion.tick(check);
            boolean nowDone = !done;
            if (nowDone) SoundFx.play(SoundLogic.DONE);
            check.setBackground(nowDone
                    ? Ui.selectedBg(a, 999, Ui.TEAL) : Ui.controlBg(a, 999));
            if (checkIcon instanceof Icons.IconView) {
                ((Icons.IconView) checkIcon).setColor(
                        nowDone ? Ui.TEAL : Ui.FAINT);
            }
            checkIcon.setAlpha(nowDone ? 1f : 0.35f);
            Motion.playIcons(check);
            titleTv.setTextColor(nowDone ? Ui.FAINT : Ui.TEXT);
            if (nowDone) {
                titleTv.setPaintFlags(titleTv.getPaintFlags()
                        | Paint.STRIKE_THRU_TEXT_FLAG);
            } else {
                titleTv.setPaintFlags(titleTv.getPaintFlags()
                        & ~Paint.STRIKE_THRU_TEXT_FLAG);
            }
            if (!Motion.reducedMotion(a)) {
                titleTv.setTranslationY(Ui.dp(a, 3));
                Motion.to(titleTv, Float.NaN, Float.NaN, 0f, Float.NaN,
                        MotionLogic.GENTLE);
            }
            final boolean[] fired = {false};
            final Handler handler = new Handler(Looper.getMainLooper());
            final Runnable fire = () -> {
                if (fired[0]) return;
                fired[0] = true;
                // Defer out of Motion's ticker (spring end action
                // context): toggleDone rerenders, which
                // starts/cancels springs — never mutate Motion's
                // running list from inside its frame loop
                // (V4.3.2 menu-crash class). The card may also be
                // detached by then; toggleDone works by id, so
                // the data flip is still exact.
                handler.post(() -> {
                    try { toggleDone(a, id); }
                    catch (Exception ignored) {}
                });
            };
            Motion.to(card, nowDone ? 0.72f : 1f, Float.NaN, Float.NaN,
                    Float.NaN, MotionLogic.SNAPPY, 0L, fire);
            new Handler(Looper.getMainLooper()).postDelayed(fire, 600L);
        };
        SoundFx.quiet(check);
        check.setOnClickListener(v -> toggleAction.run());

        // V4.3.1: same premium context menu as Notes (Tasks had
        // no long-press before). Actions reuse the exact busy-
        // guarded toggle/delete paths above — one fire per tap.
        card.setOnLongClickListener(v -> {
            if (!busy[0]) {
                showTaskMenu(a, v, t, done, prio, due, reminder,
                        overdue, touch[0], touch[1],
                        toggleAction, deleteAction);
            }
            return true;   // consumed: don't also open the editor
        });

        card.addView(row);
        return card;
    }

    /**
     * Long-press menu (V4.3.1): lifted preview of this task over
     * the shared glass context menu (GlassDialog.contextMenu,
     * same component as Notes). Toggle/delete reuse taskCard's
     * busy-guarded actions, so menu and buttons share one path.
     */
    private static void showTaskMenu(final MainActivity a, View anchor,
                                     final JSONObject t, boolean done,
                                     int prio, long due, int reminder,
                                     boolean overdue,
                                     float rawX, float rawY,
                                     Runnable toggleAction,
                                     Runnable deleteAction) {
        if (a == null || anchor == null || t == null) return;
        prio = Math.max(0, Math.min(2, prio));
        int accent = done ? Ui.FAINT
                : overdue ? Ui.RED : prioColor(prio);
        StringBuilder meta = new StringBuilder(
                SettingsScreen.t(prio(prio) + " priority", "أولوية " + prio(prio)));
        if (done) meta.append(SettingsScreen.t(" · Done", " · منجزة"));
        else if (due > 0) {
            meta.append(" · ")
                    .append(overdue ? SettingsScreen.t("Overdue · ", "متأخرة · ") : SettingsScreen.t("Due ", "الموعد "))
                    .append(dueLabel(a, due));
            if (reminder > 0) {
                meta.append(" · ").append(reminderLabel(reminder))
                        .append(SettingsScreen.t(" before", ""));
            } else if (reminder == 0) {
                meta.append(SettingsScreen.t(" · Reminds at due time", " · تذكير عند الموعد"));
            }
        }
        GlassDialog.MenuPreview preview = new GlassDialog.MenuPreview(
                t.optString("title", ""), null, meta.toString(),
                accent, overdue && !done ? Ui.RED : Ui.FAINT);
        GlassDialog.contextMenu(a, anchor, rawX, rawY, preview,
                Arrays.asList(
                new GlassDialog.MenuItem("edit", SettingsScreen.t("Edit", "تعديل"), Ui.TEAL,
                        () -> openEditor(a, t)),
                new GlassDialog.MenuItem("check",
                        done ? SettingsScreen.t("Mark as open", "تحديد كمفتوحة") : SettingsScreen.t("Mark as done", "تحديد كمنجزة"),
                        Ui.TEAL, false, done, toggleAction),
                new GlassDialog.MenuItem("trash", SettingsScreen.t("Delete", "حذف"), Ui.RED,
                        true, false, deleteAction)));
    }

    /** Flip done state, keeping the reminder in sync, then rebuild. */
    private static void toggleDone(MainActivity a, long id) {
        if (a == null || a.store == null || id == -1) return;
        JSONArray arr = a.store.tasks();
        if (arr == null) return;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o != null && o.optLong("id", -1) == id) {
                boolean nowDone = !o.optBoolean("done");
                try { o.put("done", nowDone); } catch (JSONException ignored) {}
                if (nowDone) {
                    Reminders.cancelTask(a, id);
                } else {
                    Reminders.scheduleTask(a, o);
                }
                break;
            }
        }
        a.store.saveTasks(arr);
        // Data flips even if the user navigated away mid-spring;
        // only rebuild when still on Tasks.
        if ("tasks".equals(a.currentTab())) a.rerender();
    }

    // ---- Editor sub-screen ----

    private static void openEditor(MainActivity a, JSONObject t) {
        if (!GlassDialog.live(a) || t == null) return;
        editId = t.optLong("id", -1);
        editTitle = t.optString("title", "");
        editPriority = Math.max(0, Math.min(2, t.optInt("priority", 1)));
        editDue = t.optLong("dueMillis", 0);
        editReminder = t.optInt("reminderMin", -1);
        editDone = t.optBoolean("done");
        editBaseDone = editDone;
        editBase = t.toString();
        JSONObject d = Drafts.take(a, "task:" + editId);
        // Ignored if the task changed since the draft was written.
        if (d != null && editBase.equals(d.optString("base"))) {
            editTitle = d.optString("title", editTitle);
            editPriority = d.optInt("priority", editPriority);
            editDue = d.optLong("due", editDue);
            editReminder = d.optInt("reminder", editReminder);
            editDone = d.optBoolean("done", editDone);
            a.toast(SettingsScreen.t("Unsaved edits restored", "تمت استعادة التعديلات غير المحفوظة"));
        }
        a.openSub("tasks", TasksScreen::buildEditor);
    }

    private static Runnable buildEditor(final MainActivity a, LinearLayout root) {
        root.setLayoutDirection(Ui.dir());
        LinearLayout header = Ui.row(a);
        header.setLayoutDirection(CurrencyScreen.arabic()
                ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        header.addView(Ui.backButton(a, false));
        // flexSpacer, NOT new View + weight: a bare View measures
        // to full AT_MOST height and blew this header up to the
        // whole viewport, pushing the editor body off-screen
        // (V4.4.3, the owner's screenshot). See Ui.flexSpacer.
        header.addView(Ui.flexSpacer(a));
        Button doneChip = Ui.chip(a, editDone ? SettingsScreen.t("Completed", "منجزة") : SettingsScreen.t("Mark done", "تحديد كمنجزة"), editDone);
        doneChip.setOnClickListener(v -> {
            editDone = !editDone;
            Motion.tick(v);
            a.rerender();
        });
        header.addView(doneChip);
        root.addView(header);
        root.addView(Ui.spacer(a, 14));
        root.addView(Ui.title(a, SettingsScreen.t("Edit task", "تعديل المهمة")));
        root.addView(Ui.subtitle(a, SettingsScreen.t("Due date, priority and a nudge before it's due.", "الموعد والأولوية وتذكير قبل حلوله.")));

        LinearLayout card = Ui.card(a);
        if (editDue > 0 && !editDone && editDue < System.currentTimeMillis()) {
            card.setBackground(Ui.glassTint(a, 22, Ui.RED));
        }

        final EditText titleIn = Ui.input(a, SettingsScreen.t("Task title", "عنوان المهمة"), false);
        titleIn.setText(editTitle);
        titleIn.setSelection(editTitle.length());
        titleIn.addTextChangedListener(draftWatcher(s -> editTitle = s));
        card.addView(titleIn, Ui.matchWrap());
        card.addView(Ui.spacer(a, 14));

        card.addView(Ui.sectionLabel(a, SettingsScreen.t("Priority", "الأولوية")));
        card.addView(prioritySelector(a, null, editPriority,
                p -> { editPriority = p; a.rerender(); }));
        card.addView(Ui.spacer(a, 6));
        card.addView(Ui.text(a,
                SettingsScreen.t("High rings like an alarm · Normal notifies with sound · "
                        + "Low stays silent. ", "العالية ترنّ مثل المنبّه · العادية تنبّه بصوت · المنخفضة صامتة. ") + priorityCaption(editPriority),
                12.5f, Ui.FAINT, false));

        card.addView(Ui.sectionLabel(a, SettingsScreen.t("Due date & time", "الموعد والوقت")));
        boolean overdue = editDue > 0 && !editDone
                && editDue < System.currentTimeMillis();
        card.addView(dueControl(a, editDue, overdue, editDue > 0,
                () -> pickDateTime(a, editDue, ms -> {
                    editDue = ms;
                    a.rerender();
                }),
                () -> {
                    editDue = 0;
                    editReminder = -1;
                    a.rerender();
                }));

        card.addView(Ui.sectionLabel(a, SettingsScreen.t("Reminder", "التذكير")));
        card.addView(reminderControl(a, null, editReminder, mins -> {
            editReminder = mins;
            if (mins >= 0 && editDue <= 0) {
                a.toast(SettingsScreen.t("Set a due date first — reminders count back from it", "حدّد الموعد أولًا، فالتذكير يُحسب قبله"));
                pickDateTime(a, 0, ms -> {
                    editDue = ms;
                    a.rerender();
                });
            } else {
                a.rerender();
            }
        }));
        if (editReminder >= 0 && editDue > 0) {
            card.addView(Ui.spacer(a, 8));
            long trigger = editDue - editReminder * 60000L;
            card.addView(Ui.text(a, trigger > System.currentTimeMillis()
                    ? SettingsScreen.t("You'll be reminded ", "سنذكّرك: ") + dueLabel(a, trigger) + "."
                    : SettingsScreen.t("That reminder time has already passed — pick a later due date "
                            + "or a shorter heads-up.", "وقت التذكير هذا قد مضى. اختر موعدًا لاحقًا أو مهلة أقصر."), 13, Ui.MUTED, false));
        }
        root.addView(card);

        Button save = Ui.button(a, SettingsScreen.t("Save changes", "حفظ التغييرات"), true);
        save.setLayoutParams(Ui.matchWrap());
        save.setOnClickListener(v -> saveEditor(a));
        root.addView(save);
        root.addView(Ui.spacer(a, 10));

        Button delete = Ui.button(a, SettingsScreen.t("Delete task", "حذف المهمة"), false);
        delete.setTextColor(Ui.RED);
        delete.setLayoutParams(Ui.matchWrap());
        delete.setOnClickListener(v -> GlassDialog.confirm(a, SettingsScreen.t("Delete task?", "حذف المهمة؟"),
                SettingsScreen.t("\"" + editTitle.trim() + "\" will be removed.",
                        "ستُحذف «" + editTitle.trim() + "»."), () -> {
                    Reminders.cancelTask(a, editId);
                    a.store.saveTasks(Store.removeById(a.store.tasks(), editId));
                    a.goTab("tasks");
                }));
        root.addView(delete);
        a.draftSaver = () -> {
            JSONObject t = Store.findById(a.store.tasks(), editId);
            if (t != null && editTitle.equals(t.optString("title", ""))
                    && editPriority == t.optInt("priority", 1)
                    && editDue == t.optLong("dueMillis", 0)
                    && editReminder == t.optInt("reminderMin", -1)
                    && editDone == t.optBoolean("done")) return; // untouched
            try {
                a.putDraft("task:" + editId, new JSONObject()
                        .put("base", editBase).put("title", editTitle)
                        .put("priority", editPriority).put("due", editDue)
                        .put("reminder", editReminder).put("done", editDone));
            } catch (JSONException ignored) {}
        };
        return null;
    }

    private static void saveEditor(MainActivity a) {
        String title = editTitle.trim();
        if (title.isEmpty()) { a.toast(SettingsScreen.t("Title can't be empty", "لا يمكن ترك العنوان فارغًا")); return; }
        JSONArray arr = a.store.tasks();
        JSONObject saved = null;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o != null && o.optLong("id", -1) == editId) {
                try {
                    o.put("title", title);
                    o.put("priority", editPriority);
                    boolean wasDone = o.optBoolean("done");
                    // Untouched here: keep a widget's newer toggle.
                    if (editDone == editBaseDone) editDone = o.optBoolean("done");
                    o.put("done", editDone);
                    if (editDone && !wasDone) SoundFx.play(SoundLogic.DONE);
                    o.put("dueMillis", editDue);
                    o.put("reminderMin", editDue > 0 ? editReminder : -1);
                } catch (JSONException ignored) {}
                saved = o;
                break;
            }
        }
        if (saved == null) {           // deleted elsewhere; just go back
            a.goTab("tasks");
            return;
        }
        a.store.saveTasks(arr);
        if (editDone || editDue <= 0 || editReminder < 0) {
            Reminders.cancelTask(a, editId);
        } else {
            Reminders.scheduleTask(a, saved);
            Reminders.maybeRequestNotificationPermission(a);
        }
        a.goTab("tasks");
    }
}
