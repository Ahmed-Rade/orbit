package com.ahmed.zenallinone;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Paint;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.TextPaint;
import android.text.StaticLayout;
import android.text.Layout;
import android.util.SizeF;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.RemoteViews;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Orbit v4 home-screen widgets: Notes, Tasks, Today.
 *
 * Design choices (robustness first):
 *  - Fixed RemoteViews rows (max 8), no RemoteViewsService/collection:
 *    nothing to bind, nothing to leak, updates are one cheap broadcast.
 *    v4.3 free resize (110-560dp): row count, secondary lines, pills,
 *    padding and type adapt to the placed size bucket
 *    (WidgetStyleLogic.bucketFor) via onAppWidgetOptionsChanged;
 *    refreshAll rebuilds each widget from its own options, so a
 *    refresh never resets a widget's size adaptation. Medium bucket
 *    is exactly the shipped v4/v4.1 look; background styles apply in
 *    every bucket. v4.3.1: the Notes/Tasks add button stays visible
 *    at the smallest size as an icon-only "+" (44x40dp touch target)
 *    instead of hiding below 180dp width.
 *  - Theming follows the SYSTEM night mode through res/values(-night)/
 *    widget_colors.xml + drawables, because the launcher host inflates
 *    widget layouts, not Orbit. Orbit's in-app Light/Dark override cannot
 *    reach a widget; "Follow phone" users see a perfect match either way.
 *  - Deep links use the module-B MainActivity contract:
 *      extras "tab" (today|notes|calendar|tasks|tools),
 *             "note_id" (long), "action" (new_note|new_task).
 *    Intents carry NEW_TASK|CLEAR_TOP|SINGLE_TOP so a tap reuses the
 *    running MainActivity (onNewIntent) instead of stacking instances.
 *  - Completing a task from the widget is silent (no toast, no undo):
 *    flip done in Store, cancel its reminder, refresh all widgets.
 *
 * Refresh: call {@link #refreshAll(Context)} after any note/task/event
 * mutation. It is cheap and a no-op when no widget is placed. A modest
 * 30-minute updatePeriodMillis (the platform minimum) covers date/due
 * label rollover even if a call site is missed.
 *
 * v4.1 background style (Opaque / Translucent / Glass, default Glass):
 * persisted via Store's generic string prefs under "widget_bg_style"
 * (same "zen_store" file + getString/putString convention as Theme's
 * "theme_mode" — no Store change needed). Applied per RemoteViews build
 * with setInt(viewId, "setBackgroundResource", drawableId) on the root,
 * every row and every pill, so a style change + refreshAll restyles all
 * three widgets immediately. Pure mapping/spec: WidgetStyleLogic.
 * Settings UI: {@link #buildWidgetStyleCard(MainActivity)}.
 */
public final class Widgets {
    private Widgets() {}

    /** Broadcast action for the Tasks widget checkbox (explicit intent). */
    public static final String ACTION_COMPLETE_TASK =
            "com.ahmed.zenallinone.WIDGET_COMPLETE_TASK";
    public static final String EXTRA_TASK_ID = "task_id";

    static final int MAX_ROWS = WidgetStyleLogic.MAX_ROWS;

    // ---- Language (saved choice, same CurrencyScreen.arabic() logic) ----

    private static String t(String en, String ar) {
        return SettingsScreen.t(en, ar);
    }

    /** Shrinks a placed dp size by the font scale, so large text drops
     *  optional content instead of clipping. 0 (unknown) stays 0. */
    private static int fit(Context c, int dp) {
        float scale = c.getResources().getConfiguration().fontScale;
        return scale > 1f ? Math.round(dp / scale) : dp;
    }

    private static String due(long dueMillis, long now, boolean h24) {
        if (!CurrencyScreen.arabic() || dueMillis <= 0) {
            return Pure.dueLabel(dueMillis, now, h24);
        }
        Calendar d = Calendar.getInstance();
        d.setTimeInMillis(dueMillis);
        Calendar n = Calendar.getInstance();
        n.setTimeInMillis(now);
        String day = null;
        String[] names = {"أمس", "اليوم", "غدًا"};
        n.add(Calendar.DAY_OF_YEAR, -1);
        for (int i = 0; i < 3; i++) {
            if (d.get(Calendar.YEAR) == n.get(Calendar.YEAR)
                    && d.get(Calendar.DAY_OF_YEAR) == n.get(Calendar.DAY_OF_YEAR)) {
                day = names[i];
            }
            n.add(Calendar.DAY_OF_YEAR, 1);
        }
        if (day == null) {
            boolean sameYear = d.get(Calendar.YEAR)
                    == Calendar.getInstance().get(Calendar.YEAR);
            day = new SimpleDateFormat(sameYear ? "d MMM" : "d MMM yyyy",
                    Ui.dateLocale()).format(d.getTime());
        }
        String out = day + " " + Ui.ampm(TimeFmt.time(h24, dueMillis));
        return Pure.isOverdue(dueMillis, now) ? "متأخرة · " + out : out;
    }

    // ------------------------------------------------------------------
    // Public API
    // ------------------------------------------------------------------

    /** Rebuild every placed Orbit widget. Safe to call from anywhere. */
    public static void refreshAll(Context c) {
        if (c == null) return;
        try {
            Context app = c.getApplicationContext();
            AppWidgetManager mgr = AppWidgetManager.getInstance(app);
            refresh(mgr, app, NotesProvider.class);
            refresh(mgr, app, TasksProvider.class);
            refresh(mgr, app, TodayProvider.class);
        } catch (Exception ignored) {
            // Widgets must never crash the app that hosts their data.
        }
    }

    private static void refresh(AppWidgetManager mgr, Context app,
                                Class<? extends AppWidgetProvider> cls) {
        int[] ids = mgr.getAppWidgetIds(new ComponentName(app, cls));
        for (int id : ids) mgr.updateAppWidget(id, build(app, cls, id));
    }

    private static RemoteViews build(Context c,
                                     Class<? extends AppWidgetProvider> cls,
                                     int appWidgetId) {
        if (cls == NotesProvider.class) return buildNotes(c, appWidgetId);
        if (cls == TasksProvider.class) return buildTasks(c, appWidgetId);
        return buildToday(c, appWidgetId);
    }

    // ------------------------------------------------------------------
    // Background style (v4.1): Opaque / Translucent / Glass
    // ------------------------------------------------------------------

    /** Store key for the persisted style (WidgetStyleLogic.keyFor value). */
    public static final String KEY_WIDGET_STYLE = "widget_bg_style";

    /** Current persisted style; default Glass, corrupt values -> Glass. */
    public static int widgetStyle(Context c) {
        try {
            return WidgetStyleLogic.fromKey(new Store(c).getString(
                    KEY_WIDGET_STYLE,
                    WidgetStyleLogic.keyFor(WidgetStyleLogic.DEFAULT_STYLE)));
        } catch (Exception e) {
            return WidgetStyleLogic.DEFAULT_STYLE;
        }
    }

    /** Persist a style and restyle every placed widget immediately. */
    public static void setWidgetStyle(Context c, int style) {
        try {
            new Store(c).putString(KEY_WIDGET_STYLE,
                    WidgetStyleLogic.keyFor(style));
        } catch (Exception ignored) {
            // Persisting must never crash Tools; refresh below still runs
            // so the preview/widgets at least match for this session.
        }
        refreshAll(c);
    }

    /** R drawable for a style/part; mirrors WidgetStyleLogic.drawableName. */
    private static int styleDrawableRes(int style, int part) {
        switch (WidgetStyleLogic.normalize(style)) {
            case WidgetStyleLogic.STYLE_OPAQUE:
                return part == WidgetStyleLogic.PART_ROW
                        ? R.drawable.widget_row_bg_opaque
                        : part == WidgetStyleLogic.PART_PILL
                                ? R.drawable.widget_pill_opaque
                                : part == WidgetStyleLogic.PART_PANEL
                                        ? R.drawable.widget_panel_opaque
                                        : R.drawable.widget_bg_opaque;
            case WidgetStyleLogic.STYLE_TRANSLUCENT:
                return part == WidgetStyleLogic.PART_ROW
                        ? R.drawable.widget_row_bg_translucent
                        : part == WidgetStyleLogic.PART_PILL
                                ? R.drawable.widget_pill_translucent
                                : part == WidgetStyleLogic.PART_PANEL
                                        ? R.drawable.widget_panel_translucent
                                        : R.drawable.widget_bg_translucent;
            default: // Glass: the unsuffixed drawables layouts reference.
                return part == WidgetStyleLogic.PART_ROW
                        ? R.drawable.widget_row_bg
                        : part == WidgetStyleLogic.PART_PILL
                                ? R.drawable.widget_pill
                                : part == WidgetStyleLogic.PART_PANEL
                                        ? R.drawable.widget_panel
                                        : R.drawable.widget_bg;
        }
    }

    /**
     * Restyle one widget's RemoteViews: root background + row fills +
     * pill fills + Today panel fills (v4.3.2: the quote/next panels
     * use the lighter PART_PANEL spec so Today matches Notes/Tasks
     * transparency; the root PART_BG is the same drawable on all
     * three widgets in every style and size bucket).
     * setBackgroundResource via setInt is RemoteViews-safe
     * (public View method, int arg) and the drawable's @color refs still
     * resolve against the launcher host's light/dark configuration.
     */
    private static void applyStyle(Context c, RemoteViews rv, int rootId,
                                   int[] rowIds, int[] pillIds,
                                   int[] panelIds) {
        int style = widgetStyle(c); // builds a Store: loads the language
        rv.setInt(rootId, "setLayoutDirection", Ui.dir());
        rv.setInt(rootId, "setBackgroundResource",
                styleDrawableRes(style, WidgetStyleLogic.PART_BG));
        if (rowIds != null) {
            int row = styleDrawableRes(style, WidgetStyleLogic.PART_ROW);
            for (int id : rowIds) rv.setInt(id, "setBackgroundResource", row);
        }
        if (pillIds != null) {
            int pill = styleDrawableRes(style, WidgetStyleLogic.PART_PILL);
            for (int id : pillIds) rv.setInt(id, "setBackgroundResource", pill);
        }
        if (panelIds != null) {
            int panel = styleDrawableRes(style, WidgetStyleLogic.PART_PANEL);
            for (int id : panelIds) {
                rv.setInt(id, "setBackgroundResource", panel);
            }
        }
    }

    // ------------------------------------------------------------------
    // Providers (manifest receivers; see report for exact entries)
    // ------------------------------------------------------------------

    public static class NotesProvider extends Base {}
    public static class TasksProvider extends Base {}
    public static class TodayProvider extends Base {}

    public abstract static class Base extends AppWidgetProvider {
        @Override
        public void onUpdate(Context c, AppWidgetManager mgr, int[] ids) {
            for (int id : ids) {
                mgr.updateAppWidget(id, build(c, getClass(), id));
            }
        }

        @Override
        public void onAppWidgetOptionsChanged(Context c, AppWidgetManager mgr,
                                              int appWidgetId, Bundle options) {
            mgr.updateAppWidget(appWidgetId, build(c, getClass(), appWidgetId));
        }
    }

    /** Checkbox tap on the Tasks widget: complete silently, then refresh. */
    public static class CompleteTaskReceiver extends BroadcastReceiver {
        @Override
        public void onReceive(Context c, Intent intent) {
            if (intent == null || !ACTION_COMPLETE_TASK.equals(intent.getAction())) return;
            long taskId = intent.getLongExtra(EXTRA_TASK_ID, -1);
            if (taskId < 0) return;
            try {
                Store store = new Store(c);
                JSONArray arr = store.tasks();
                boolean changed = false;
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject o = arr.optJSONObject(i);
                    if (o != null && o.optLong("id", -1) == taskId
                            && !o.optBoolean("done")) {
                        o.put("done", true);
                        changed = true;
                        break;
                    }
                }
                if (changed) {
                    store.saveTasks(arr);
                    Reminders.cancelTask(c, taskId);
                }
            } catch (Exception ignored) {
                // Never crash on a widget tap; refresh below still runs.
            }
            refreshAll(c);
        }
    }

    // ------------------------------------------------------------------
    // Notes widget
    // ------------------------------------------------------------------

    private static final int[] NOTE_ROWS = {
            R.id.widget_note_row0, R.id.widget_note_row1, R.id.widget_note_row2,
            R.id.widget_note_row3, R.id.widget_note_row4, R.id.widget_note_row5,
            R.id.widget_note_row6, R.id.widget_note_row7};
    private static final int[] NOTE_TITLES = {
            R.id.widget_note_title0, R.id.widget_note_title1, R.id.widget_note_title2,
            R.id.widget_note_title3, R.id.widget_note_title4,
            R.id.widget_note_title5, R.id.widget_note_title6,
            R.id.widget_note_title7};
    private static final int[] NOTE_SNIPPETS = {
            R.id.widget_note_snippet0, R.id.widget_note_snippet1,
            R.id.widget_note_snippet2, R.id.widget_note_snippet3,
            R.id.widget_note_snippet4, R.id.widget_note_snippet5,
            R.id.widget_note_snippet6, R.id.widget_note_snippet7};

    static RemoteViews buildNotes(Context c, int appWidgetId) {
        RemoteViews rv = new RemoteViews(c.getPackageName(), R.layout.widget_notes);
        applyStyle(c, rv, R.id.widget_notes_root, NOTE_ROWS,
                new int[]{R.id.widget_notes_new}, null);
        rv.setOnClickPendingIntent(R.id.widget_notes_header,
                openIntent(c, "notes", -1, null, 100));
        rv.setOnClickPendingIntent(R.id.widget_notes_new,
                openIntent(c, "notes", -1, "new_note", 101));

        List<JSONObject> notes = sortedNotes(new Store(c));
        int[] size = sizeDp(c, appWidgetId);
        int bucket = WidgetStyleLogic.bucketFor(size[0], size[1]);
        applyBucket(c, rv, R.id.widget_notes_root, bucket, 0);
        applyHeaderPadding(c, rv, R.id.widget_notes_header, bucket);
        rv.setTextViewText(R.id.widget_notes_title,
                WidgetStyleLogic.headerLabel(t("NOTES", "الملاحظات"),
                        notes.size(), bucket, fit(c, size[0])));
        rv.setTextViewTextSize(R.id.widget_notes_title,
                TypedValue.COMPLEX_UNIT_SP,
                WidgetStyleLogic.headerTextSp(bucket));
        // v4.3.1: add button never hides; narrow = icon-only "+".
        applyAddButton(rv, R.id.widget_notes_new, t("+ New", "+ جديد"),
                t("New note", "ملاحظة جديدة"), fit(c, size[0]), size[1]);
        int rows = Math.min(Pure.rowsForHeight(fit(c, size[1])), notes.size());
        rv.setViewVisibility(R.id.widget_notes_empty,
                notes.isEmpty() ? View.VISIBLE : View.GONE);
        if (notes.isEmpty()) {
            rv.setTextViewText(R.id.widget_notes_empty,
                    WidgetStyleLogic.addButtonIconOnly(fit(c, size[0]))
                            ? t("No notes yet — tap + to write one.",
                                    "لا ملاحظات بعد — اضغط + للكتابة.")
                            : t("No notes yet — tap + New to write one.",
                                    "لا ملاحظات بعد — اضغط «+ جديد» للكتابة."));
            rv.setOnClickPendingIntent(R.id.widget_notes_empty,
                    openIntent(c, "notes", -1, "new_note", 102));
        }
        for (int i = 0; i < MAX_ROWS; i++) {
            if (i >= rows) {
                rv.setViewVisibility(NOTE_ROWS[i], View.GONE);
                continue;
            }
            JSONObject n = notes.get(i);
            long id = n.optLong("id", -1);
            String title = n.optString("title", "").trim();
            String body = n.optString("body", "");
            boolean titleFromBody = title.isEmpty();
            if (titleFromBody) title = Pure.truncate(body, 48);
            if (title.isEmpty()) title = t("Untitled", "بدون عنوان");
            if (n.optBoolean("pinned")) title = "★ " + title;
            // Don't repeat the title as its own snippet.
            String snippet = titleFromBody ? "" : Pure.truncate(body, 90);
            rv.setViewVisibility(NOTE_ROWS[i], View.VISIBLE);
            rv.setTextViewText(NOTE_TITLES[i], Pure.truncate(title, 60));
            rv.setTextViewTextSize(NOTE_TITLES[i],
                    TypedValue.COMPLEX_UNIT_SP,
                    WidgetStyleLogic.titleTextSp(bucket));
            rv.setTextViewText(NOTE_SNIPPETS[i], snippet);
            rv.setTextViewTextSize(NOTE_SNIPPETS[i],
                    TypedValue.COMPLEX_UNIT_SP,
                    WidgetStyleLogic.secondaryTextSp(bucket));
            rv.setViewVisibility(NOTE_SNIPPETS[i],
                    snippet.isEmpty() || !WidgetStyleLogic.showSecondary(bucket)
                            ? View.GONE : View.VISIBLE);
            rv.setContentDescription(NOTE_ROWS[i], t("Open note ", "فتح الملاحظة ") + title);
            rv.setOnClickPendingIntent(NOTE_ROWS[i],
                    openIntent(c, "notes", id, null, 110 + i));
        }
        int more = notes.size() - rows;
        rv.setViewVisibility(R.id.widget_notes_more,
                more > 0 ? View.VISIBLE : View.GONE);
        if (more > 0) {
            rv.setTextViewText(R.id.widget_notes_more, "+" + more + t(" more", " أخرى"));
            rv.setOnClickPendingIntent(R.id.widget_notes_more,
                    openIntent(c, "notes", -1, null, 103));
        }
        return rv;
    }

    private static List<JSONObject> sortedNotes(Store store) {
        List<JSONObject> list = new ArrayList<>();
        JSONArray arr = store.notes();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o != null) list.add(o);
        }
        Collections.sort(list, (x, y) -> Pure.noteCompare(
                x.optBoolean("pinned"), x.optLong("edited"),
                y.optBoolean("pinned"), y.optLong("edited")));
        return list;
    }

    // ------------------------------------------------------------------
    // Tasks widget
    // ------------------------------------------------------------------

    private static final int[] TASK_ROWS = {
            R.id.widget_task_row0, R.id.widget_task_row1, R.id.widget_task_row2,
            R.id.widget_task_row3, R.id.widget_task_row4, R.id.widget_task_row5,
            R.id.widget_task_row6, R.id.widget_task_row7};
    private static final int[] TASK_CHECKS = {
            R.id.widget_task_check0, R.id.widget_task_check1, R.id.widget_task_check2,
            R.id.widget_task_check3, R.id.widget_task_check4, R.id.widget_task_check5,
            R.id.widget_task_check6, R.id.widget_task_check7};
    private static final int[] TASK_DOTS = {
            R.id.widget_task_dot0, R.id.widget_task_dot1, R.id.widget_task_dot2,
            R.id.widget_task_dot3, R.id.widget_task_dot4, R.id.widget_task_dot5,
            R.id.widget_task_dot6, R.id.widget_task_dot7};
    private static final int[] TASK_TITLES = {
            R.id.widget_task_title0, R.id.widget_task_title1, R.id.widget_task_title2,
            R.id.widget_task_title3, R.id.widget_task_title4, R.id.widget_task_title5,
            R.id.widget_task_title6, R.id.widget_task_title7};
    private static final int[] TASK_DUES = {
            R.id.widget_task_due0, R.id.widget_task_due1, R.id.widget_task_due2,
            R.id.widget_task_due3, R.id.widget_task_due4, R.id.widget_task_due5,
            R.id.widget_task_due6, R.id.widget_task_due7};

    static RemoteViews buildTasks(Context c, int appWidgetId) {
        RemoteViews rv = new RemoteViews(c.getPackageName(), R.layout.widget_tasks);
        applyStyle(c, rv, R.id.widget_tasks_root, TASK_ROWS,
                new int[]{R.id.widget_tasks_add}, null);
        rv.setOnClickPendingIntent(R.id.widget_tasks_header,
                openIntent(c, "tasks", -1, null, 200));
        rv.setOnClickPendingIntent(R.id.widget_tasks_add,
                openIntent(c, "tasks", -1, "new_task", 201));

        long now = System.currentTimeMillis();
        List<JSONObject> open = sortedOpenTasks(new Store(c), now);
        int[] size = sizeDp(c, appWidgetId);
        int bucket = WidgetStyleLogic.bucketFor(size[0], size[1]);
        applyBucket(c, rv, R.id.widget_tasks_root, bucket, 0);
        applyHeaderPadding(c, rv, R.id.widget_tasks_header, bucket);
        rv.setTextViewText(R.id.widget_tasks_title,
                WidgetStyleLogic.headerLabel(t("TASKS", "المهام"),
                        open.size(), bucket, fit(c, size[0])));
        rv.setTextViewTextSize(R.id.widget_tasks_title,
                TypedValue.COMPLEX_UNIT_SP,
                WidgetStyleLogic.headerTextSp(bucket));
        // v4.3.1: add button never hides; narrow = icon-only "+".
        applyAddButton(rv, R.id.widget_tasks_add, t("+ Add", "+ إضافة"),
                t("Add task", "إضافة مهمة"), fit(c, size[0]), size[1]);
        int rows = Math.min(Pure.rowsForHeight(fit(c, size[1])), open.size());
        rv.setViewVisibility(R.id.widget_tasks_empty,
                open.isEmpty() ? View.VISIBLE : View.GONE);
        if (open.isEmpty()) {
            rv.setTextViewText(R.id.widget_tasks_empty,
                    WidgetStyleLogic.addButtonIconOnly(fit(c, size[0]))
                            ? t("All clear. No open tasks — tap + to add one.",
                                    "لا مهام مفتوحة — اضغط + للإضافة.")
                            : t("All clear. No open tasks — tap + Add for a new one.",
                                    "لا مهام مفتوحة — اضغط «+ إضافة» لمهمة جديدة."));
            rv.setOnClickPendingIntent(R.id.widget_tasks_empty,
                    openIntent(c, "tasks", -1, "new_task", 202));
        }
        for (int i = 0; i < MAX_ROWS; i++) {
            if (i >= rows) {
                rv.setViewVisibility(TASK_ROWS[i], View.GONE);
                continue;
            }
            JSONObject t = open.get(i);
            long id = t.optLong("id", -1);
            int priority = Pure.clampPriority(t.optInt("priority", 1));
            long due = t.optLong("dueMillis", 0);
            String title = t.optString("title", "").trim();
            if (title.isEmpty()) title = t("Untitled task", "مهمة بدون عنوان");
            rv.setViewVisibility(TASK_ROWS[i], View.VISIBLE);
            rv.setTextViewText(TASK_TITLES[i], Pure.truncate(title, 60));
            rv.setTextViewTextSize(TASK_TITLES[i],
                    TypedValue.COMPLEX_UNIT_SP,
                    WidgetStyleLogic.titleTextSp(bucket));
            rv.setTextViewTextSize(TASK_CHECKS[i],
                    TypedValue.COMPLEX_UNIT_SP,
                    WidgetStyleLogic.checkTextSp(bucket));
            rv.setTextColor(TASK_DOTS[i], Pure.priorityColorArgb(priority));
            String dueText = due(due, now, TimeFmt.is24(c));
            if (dueText.isEmpty() && priority != 1) {
                // V4.3: priority is an icon glyph, not text (matches
                // the in-app chevron language); name stays accessible.
                dueText = Pure.priorityGlyph(priority);
                rv.setTextColor(TASK_DUES[i],
                        Pure.priorityColorArgb(priority));
                rv.setContentDescription(TASK_DUES[i],
                        priority == 2 ? t("High priority", "أولوية عالية")
                                : t("Low priority", "أولوية منخفضة"));
            }
            rv.setTextViewText(TASK_DUES[i], dueText);
            rv.setTextViewTextSize(TASK_DUES[i],
                    TypedValue.COMPLEX_UNIT_SP,
                    WidgetStyleLogic.secondaryTextSp(bucket));
            // Compact drops the due line, except overdue stays visible:
            // that is the one due state worth scarce space.
            rv.setViewVisibility(TASK_DUES[i],
                    dueText.isEmpty()
                            || (!WidgetStyleLogic.showSecondary(bucket)
                                    && !Pure.isOverdue(due, now))
                            ? View.GONE : View.VISIBLE);
            if (Pure.isOverdue(due, now)) {
                rv.setTextColor(TASK_DUES[i], Pure.OVERDUE_ARGB);
            }
            rv.setContentDescription(TASK_CHECKS[i], t("Complete task ", "إكمال المهمة ") + title);
            rv.setOnClickPendingIntent(TASK_CHECKS[i], completeIntent(c, id, 220 + i));
            rv.setContentDescription(TASK_ROWS[i], t("Open task ", "فتح المهمة ") + title);
            rv.setOnClickPendingIntent(TASK_ROWS[i],
                    openIntent(c, "tasks", -1, null, 210 + i));
        }
        int more = open.size() - rows;
        rv.setViewVisibility(R.id.widget_tasks_more,
                more > 0 ? View.VISIBLE : View.GONE);
        if (more > 0) {
            rv.setTextViewText(R.id.widget_tasks_more, "+" + more + t(" more open", " مهام أخرى"));
            rv.setOnClickPendingIntent(R.id.widget_tasks_more,
                    openIntent(c, "tasks", -1, null, 203));
        }
        return rv;
    }

    private static List<JSONObject> sortedOpenTasks(Store store, long now) {
        List<JSONObject> list = new ArrayList<>();
        JSONArray arr = store.tasks();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o != null && !o.optBoolean("done")) list.add(o);
        }
        Collections.sort(list, (x, y) -> Pure.taskCompare(
                x.optInt("priority", 1), x.optLong("dueMillis", 0),
                x.optLong("created"),
                y.optInt("priority", 1), y.optLong("dueMillis", 0),
                y.optLong("created"), now));
        return list;
    }

    // ------------------------------------------------------------------
    // Today widget
    // ------------------------------------------------------------------

    static RemoteViews buildToday(Context c, int appWidgetId) {
        RemoteViews rv = new RemoteViews(c.getPackageName(), R.layout.widget_today);
        // v4.3.2: quote/next are PART_PANEL (light fill), not PART_ROW.
        // At row density they covered most of the card and composited
        // with the gradient to near-opaque, so Today read as less
        // transparent than Notes/Tasks despite the identical root.
        applyStyle(c, rv, R.id.widget_today_root, null,
                new int[]{R.id.widget_today_new_note,
                        R.id.widget_today_new_task},
                new int[]{R.id.widget_today_quote_box,
                        R.id.widget_today_next});
        rv.setOnClickPendingIntent(R.id.widget_today_root,
                openIntent(c, "today", -1, null, 300));
        rv.setOnClickPendingIntent(R.id.widget_today_new_note,
                openIntent(c, "notes", -1, "new_note", 301));
        rv.setOnClickPendingIntent(R.id.widget_today_new_task,
                openIntent(c, "tasks", -1, "new_task", 302));

        rv.setTextViewText(R.id.widget_today_new_note, t("+ Note", "+ ملاحظة"));
        rv.setTextViewText(R.id.widget_today_new_task, t("+ Task", "+ مهمة"));

        int[] size = sizeDp(c, appWidgetId);
        int bucket = WidgetStyleLogic.bucketFor(size[0], size[1]);
        // Compact drops Today's +2 root padding (v4.3.1 min-size sanity:
        // date + quote must fit the 110dp minimum height unclipped).
        applyBucket(c, rv, R.id.widget_today_root, bucket,
                bucket == WidgetStyleLogic.BUCKET_COMPACT ? 0 : 2);
        if (bucket == WidgetStyleLogic.BUCKET_COMPACT) {
            rv.setViewPadding(R.id.widget_today_quote_box,
                    dpPx(c, 10), dpPx(c, 8), dpPx(c, 10), dpPx(c, 8));
        }
        rv.setTextViewTextSize(R.id.widget_today_date,
                TypedValue.COMPLEX_UNIT_SP,
                WidgetStyleLogic.headerTextSp(bucket));
        rv.setTextViewTextSize(R.id.widget_today_quote,
                TypedValue.COMPLEX_UNIT_SP,
                WidgetStyleLogic.quoteTextSp(bucket));
        rv.setInt(R.id.widget_today_quote, "setMaxLines",
                c.getResources().getConfiguration().fontScale > 1.15f
                        ? Math.max(2, WidgetStyleLogic.quoteMaxLines(bucket) - 1)
                        : WidgetStyleLogic.quoteMaxLines(bucket));
        rv.setTextViewTextSize(R.id.widget_today_author,
                TypedValue.COMPLEX_UNIT_SP,
                WidgetStyleLogic.secondaryTextSp(bucket));
        rv.setTextViewTextSize(R.id.widget_today_next,
                TypedValue.COMPLEX_UNIT_SP,
                WidgetStyleLogic.titleTextSp(bucket) - 1.5f);
        rv.setInt(R.id.widget_today_next, "setMaxLines",
                bucket == WidgetStyleLogic.BUCKET_LARGE ? 3 : 2);
        // Short compact: date + quote only; root tap still opens Today.
        // Author hides too when short — it clipped at the 110dp minimum
        // height (v4.3.1); next line and pills already hid there.
        rv.setViewVisibility(R.id.widget_today_author,
                WidgetStyleLogic.showQuoteAuthor(fit(c, size[1]))
                        ? View.VISIBLE : View.GONE);
        rv.setViewVisibility(R.id.widget_today_next,
                WidgetStyleLogic.showNextLine(fit(c, size[1]))
                        ? View.VISIBLE : View.GONE);
        int pillVis = WidgetStyleLogic.showPill(fit(c, size[0]))
                && WidgetStyleLogic.showNextLine(fit(c, size[1]))
                ? View.VISIBLE : View.GONE;
        rv.setViewVisibility(R.id.widget_today_new_note, pillVis);
        rv.setViewVisibility(R.id.widget_today_new_task, pillVis);

        long now = System.currentTimeMillis();
        String dateKey = new SimpleDateFormat("yyyy-MM-dd", Locale.ENGLISH)
                .format(new Date(now));
        int q = Quotes.ofTheDay(dateKey);
        rv.setTextViewText(R.id.widget_today_date, CurrencyScreen.arabic()
                ? new SimpleDateFormat("EEEE، d MMM", Ui.dateLocale())
                        .format(new Date(now))
                : Pure.dateLabel(now));
        bindQuote(c, rv, q, bucket, size);
        rv.setTextViewText(R.id.widget_today_next, nextLine(new Store(c), dateKey, now, TimeFmt.is24(c)));
        return rv;
    }

    /** Today quote in the app language, measured so it is never cut off:
     *  English translation drops first, then next line/pills, then date. */
    private static void bindQuote(Context c, RemoteViews rv, int q,
                                  int bucket, int[] size) {
        boolean ar = CurrencyScreen.arabic();
        String main = "\u201C" + Quotes.primary(q, ar) + "\u201D";
        String second = Quotes.secondary(q, ar);
        boolean scripture = !Quotes.OTHER.equals(Quotes.ALL[q][Quotes.TYPE]);
        String author = "\u2014 " + Quotes.author(q, ar) + " \u00B7 "
                + Quotes.categoryLabel(Quotes.category(q), ar);
        // Unknown size (0): assume the smallest common placement.
        int w = size[0] > 0 ? size[0] : 250;
        int h = size[1] > 0 ? size[1] : 110;
        boolean compact = bucket == WidgetStyleLogic.BUCKET_COMPACT;
        int root = WidgetStyleLogic.rootPaddingDp(bucket) + (compact ? 0 : 2);
        // widget_today.xml paddings/heights are estimates.
        int textW = dpPx(c, Math.max(80, w - 2 * root - (compact ? 20 : 28) - 8));
        int free = dpPx(c, h - 2 * root - (compact ? 16 : 24));
        float base = WidgetStyleLogic.quoteTextSp(bucket);
        float small = WidgetStyleLogic.secondaryTextSp(bucket);
        // Qur'an/hadith always keep their reference line.
        boolean showAuthor = scripture
                || WidgetStyleLogic.showQuoteAuthor(fit(c, size[1]));
        boolean showNext = WidgetStyleLogic.showNextLine(fit(c, size[1]));
        boolean showPills = showNext
                && WidgetStyleLogic.showPill(fit(c, size[0]));
        int authorH = showAuthor ? textHeight(c, author, small, textW) : 0;
        int dateH = lineHeight(c, WidgetStyleLogic.headerTextSp(bucket));
        int nextH = showNext ? (bucket == WidgetStyleLogic.BUCKET_LARGE ? 3 : 2)
                * lineHeight(c, WidgetStyleLogic.titleTextSp(bucket) - 1.5f)
                + dpPx(c, 8) : 0;
        int pillH = showPills ? dpPx(c, 40) : 0;

        String both = second.isEmpty() ? null
                : main + "\n\u201C" + second + "\u201D";
        String[] texts = {both, main, main, main};
        int[] rooms = {
                free - dateH - authorH - nextH - pillH,
                free - dateH - authorH - nextH - pillH,
                free - dateH - authorH,
                free - authorH};
        String text = null;
        float sp = base;
        int pick = -1;
        for (int i = 0; i < texts.length && text == null; i++) {
            if (texts[i] == null) continue;
            // Keep the translation only near the normal size.
            float min = i == 0 ? base - 1.5f : 11f;
            for (float s = base; s >= min; s -= 0.5f) {
                if (textHeight(c, texts[i], s, textW) <= rooms[i]) {
                    text = texts[i];
                    sp = s;
                    pick = i;
                    break;
                }
            }
        }
        boolean refOnly = text == null;
        if (refOnly) { // never show a partial verse or quote
            text = author;
            sp = small;
            showAuthor = false;
        }
        if (refOnly || pick >= 2) {
            rv.setViewVisibility(R.id.widget_today_next, View.GONE);
            rv.setViewVisibility(R.id.widget_today_new_note, View.GONE);
            rv.setViewVisibility(R.id.widget_today_new_task, View.GONE);
        }
        rv.setViewVisibility(R.id.widget_today_date,
                pick == 3 ? View.GONE : View.VISIBLE);
        rv.setTextViewText(R.id.widget_today_quote, text);
        rv.setTextViewTextSize(R.id.widget_today_quote,
                TypedValue.COMPLEX_UNIT_SP, sp);
        rv.setInt(R.id.widget_today_quote, "setMaxLines", 30);
        rv.setTextViewText(R.id.widget_today_author, author);
        rv.setViewVisibility(R.id.widget_today_author,
                showAuthor ? View.VISIBLE : View.GONE);
    }

    private static int textHeight(Context c, String text, float sp, int widthPx) {
        TextPaint p = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        p.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP,
                sp, c.getResources().getDisplayMetrics()));
        return new StaticLayout(text, p, widthPx, Layout.Alignment.ALIGN_NORMAL,
                1.1f, 0f, true).getHeight();
    }

    private static int lineHeight(Context c, float sp) {
        return textHeight(c, "\u0623g", sp, dpPx(c, 1000));
    }

    /** "Next event 14:00 · Dentist" / "Next task: … · Today 18:00" / quiet. */
    private static String nextLine(Store store, String dateKey, long now,
                                   boolean h24) {
        try {
            JSONArray events = store.eventsOn(dateKey);
            Calendar cal = Calendar.getInstance();
            cal.setTimeInMillis(now);
            int nowMin = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE);
            String bestTitle = null;
            int bestStart = Integer.MAX_VALUE;
            String allDayTitle = null;
            for (int i = 0; i < events.length(); i++) {
                JSONObject ev = events.optJSONObject(i);
                if (ev == null) continue;
                String title = ev.optString("title", "").trim();
                if (title.isEmpty()) continue;
                if (ev.optBoolean("allDay")) {
                    if (allDayTitle == null) allDayTitle = title;
                    continue;
                }
                int start = ev.has("startMin") ? ev.optInt("startMin", -1)
                        : parseLegacyTime(ev.optString("time", ""));
                if (start >= nowMin && start < bestStart) {
                    bestStart = start;
                    bestTitle = title;
                }
            }
            if (bestTitle != null) {
                return t("Next event ", "الموعد التالي ")
                        + Ui.ampm(Pure.clockLabel(bestStart, h24)) + " · "
                        + Pure.truncate(bestTitle, 48);
            }
            List<JSONObject> open = sortedOpenTasks(store, now);
            if (!open.isEmpty()) {
                JSONObject task = open.get(0);
                String due = due(task.optLong("dueMillis", 0), now, h24);
                return t("Next task: ", "المهمة التالية: ")
                        + Pure.truncate(task.optString("title", ""), 48)
                        + (due.isEmpty() ? "" : " · " + due);
            }
            if (allDayTitle != null) {
                return t("All day · ", "طوال اليوم · ") + Pure.truncate(allDayTitle, 48);
            }
        } catch (Exception ignored) {
            // Fall through to the quiet line.
        }
        return t("Nothing scheduled — enjoy the quiet.",
                "لا شيء مجدول — استمتع بالهدوء.");
    }

    private static int parseLegacyTime(String hhmm) {
        try {
            String[] p = hhmm.split(":");
            return Integer.parseInt(p[0].trim()) * 60 + Integer.parseInt(p[1].trim());
        } catch (Exception e) {
            return -1;
        }
    }

    // ------------------------------------------------------------------
    // PendingIntents
    // ------------------------------------------------------------------

    /**
     * Deep link into MainActivity per the module-B contract. The data URI
     * makes each PendingIntent distinct (extras alone don't count toward
     * PendingIntent identity).
     */
    private static PendingIntent openIntent(Context c, String tab, long noteId,
                                            String action, int requestCode) {
        Intent i = new Intent(c, MainActivity.class);
        i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                | Intent.FLAG_ACTIVITY_CLEAR_TOP
                | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        i.putExtra("tab", tab);
        if (noteId >= 0) i.putExtra("note_id", noteId);
        if (action != null) i.putExtra("action", action);
        i.setData(Uri.parse("orbit://widget/" + tab
                + (noteId >= 0 ? "/" + noteId : "")
                + (action != null ? "/" + action : "")));
        return PendingIntent.getActivity(c, requestCode, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private static PendingIntent completeIntent(Context c, long taskId,
                                                int requestCode) {
        Intent i = new Intent(c, CompleteTaskReceiver.class);
        i.setAction(ACTION_COMPLETE_TASK);
        i.putExtra(EXTRA_TASK_ID, taskId);
        i.setData(Uri.parse("orbit://widget/complete/" + taskId));
        return PendingIntent.getBroadcast(c, requestCode, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    /**
     * Placed size {widthDp, heightDp} for one widget instance, from
     * its AppWidgetManager options. Uses the MIN_WIDTH/MIN_HEIGHT pair
     * the shipped row logic already keyed off (proven on device; never
     * overestimates, so rows cannot overflow). On API 31+, when the
     * launcher also reports OPTION_APPWIDGET_SIZES, the reported size
     * closest to that pair refines it — but only if it is in the same
     * ballpark, so a launcher listing hypothetical sizes cannot make
     * the widget render for a size it does not occupy. Any failure or
     * missing value yields 0, which the bucket logic treats as medium.
     * Called per widget id on every build, so refreshAll and
     * onAppWidgetOptionsChanged both preserve each widget's own size.
     */
    private static int[] sizeDp(Context c, int appWidgetId) {
        int w = 0, h = 0;
        try {
            Bundle opts = AppWidgetManager.getInstance(c)
                    .getAppWidgetOptions(appWidgetId);
            if (opts == null) return new int[]{0, 0};
            w = opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0);
            h = opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0);
            if (Build.VERSION.SDK_INT >= 31 && w > 0 && h > 0) {
                ArrayList<SizeF> sizes = Build.VERSION.SDK_INT >= 33
                        ? opts.getParcelableArrayList(
                                AppWidgetManager.OPTION_APPWIDGET_SIZES,
                                SizeF.class)
                        : opts.getParcelableArrayList(
                                AppWidgetManager.OPTION_APPWIDGET_SIZES);
                SizeF best = null;
                float bestDist = Float.MAX_VALUE;
                if (sizes != null) {
                    for (SizeF s : sizes) {
                        if (s == null) continue;
                        float dw = s.getWidth() - w, dh = s.getHeight() - h;
                        float dist = dw * dw + dh * dh;
                        if (dist < bestDist) { bestDist = dist; best = s; }
                    }
                }
                // Same ballpark only: within 40% on both axes.
                if (best != null
                        && Math.abs(best.getWidth() - w) <= w * 0.4f
                        && Math.abs(best.getHeight() - h) <= h * 0.4f) {
                    w = Math.round(best.getWidth());
                    h = Math.round(best.getHeight());
                }
            }
        } catch (Exception ignored) {
            // Fall through with whatever was read; 0 means medium.
        }
        return new int[]{w, h};
    }

    /** Bucket root padding (extraDp: Today's shipped +2 over lists). */
    private static void applyBucket(Context c, RemoteViews rv, int rootId,
                                    int bucket, int extraDp) {
        int padDp = WidgetStyleLogic.rootPaddingDp(bucket) + extraDp;
        int padPx = Math.round(padDp
                * c.getResources().getDisplayMetrics().density);
        rv.setViewPadding(rootId, padPx, padPx, padPx, padPx);
    }

    private static int dpPx(Context c, int dp) {
        return Math.round(dp * c.getResources().getDisplayMetrics().density);
    }

    /**
     * Notes/Tasks header add button (v4.3.1): ALWAYS visible, at every
     * size including the 110dp minimum — narrow widths get an icon-only
     * "+" instead of the full label. The 44x40dp min touch target and
     * centering live in the layouts (minWidth/minHeight/gravity on the
     * pill), so they hold in every bucket and on first inflate; the
     * pill background still restyles via applyStyle. The caller sets
     * the deep-link PendingIntent (new_note / new_task) as before; the
     * content description keeps the full action name when icon-only.
     */
    private static void applyAddButton(RemoteViews rv, int pillId,
                                       String fullLabel, String description,
                                       int widthDp, int heightDp) {
        rv.setViewVisibility(pillId,
                WidgetStyleLogic.showAddButton(widthDp, heightDp)
                        ? View.VISIBLE : View.GONE);
        rv.setTextViewText(pillId,
                WidgetStyleLogic.addButtonLabel(fullLabel, widthDp));
        rv.setTextViewTextSize(pillId, TypedValue.COMPLEX_UNIT_SP,
                WidgetStyleLogic.addButtonTextSp(widthDp));
        rv.setContentDescription(pillId, description);
    }

    /** Header bottom padding: compact trims 8dp -> 4dp so the taller
     *  40dp add-button touch target doesn't push rows down as far. */
    private static void applyHeaderPadding(Context c, RemoteViews rv,
                                           int headerId, int bucket) {
        int bottom = bucket == WidgetStyleLogic.BUCKET_COMPACT ? 4 : 8;
        rv.setViewPadding(headerId, 0, 0, 0, dpPx(c, bottom));
    }

    // ------------------------------------------------------------------
    // Tools UI: widget background style card (coordinator inserts this
    // into ToolsScreens.buildGrid, e.g. after appearanceCard(a))
    // ------------------------------------------------------------------

    /**
     * Self-contained Tools card: Opaque/Translucent/Glass selector chips
     * + a live mini-preview of a Notes widget over a fake wallpaper (so
     * transparency is actually visible) + one-line description. Selecting
     * persists via {@link #setWidgetStyle} and refreshes all placed
     * widgets immediately; the preview/description/chips update in place
     * (no screen rebuild). Preview colors come from WidgetStyleLogic's
     * ARGB spec in the in-app theme's light/dark; real widgets follow
     * the phone's system light/dark, which the caption states.
     * Large-font safe: chips keep natural width in a scroll row, all
     * text wraps, nothing has a fixed height.
     */
    public static View buildWidgetStyleCard(final MainActivity a) {
        LinearLayout card = Ui.card(a);
        card.setBackground(Ui.glassTint(a, 22, Ui.TEAL));

        LinearLayout head = Ui.row(a);
        LinearLayout circle = Ui.column(a);
        circle.setGravity(Gravity.CENTER);
        circle.setBackground(Ui.glassTint(a, 999, Ui.TEAL));
        circle.addView(Icons.make(a, "today", Ui.TEAL, 24));
        LinearLayout.LayoutParams clp = Ui.lp(Ui.dp(a, 50), Ui.dp(a, 50));
        clp.setMarginEnd(Ui.dp(a, 14));
        circle.setLayoutParams(clp);
        head.addView(circle);
        LinearLayout mid = Ui.column(a);
        TextView title = Ui.text(a, SettingsScreen.t("Home screen widgets", "ودجات الشاشة الرئيسية"), 16, Ui.TEXT, true);
        Ui.singleLine(title);
        mid.addView(title);
        mid.addView(Ui.text(a,
                SettingsScreen.t("Background style for the Notes, Tasks and Today widgets. "
                        + "Applies right away.",
                        "خلفية ودجات الملاحظات والمهام واليوم. تُطبّق فورًا."),
                14, Ui.MUTED, false));
        head.addView(mid, Ui.weight(1f));
        card.addView(head);
        card.addView(Ui.spacer(a, 14));

        // Live mini-preview over a fake "wallpaper" gradient.
        final LinearLayout preview = previewWidget(a, widgetStyle(a));
        LinearLayout wallpaper = Ui.column(a);
        wallpaper.setBackground(Ui.accentGradient(a, 18));
        int wp = Ui.dp(a, 14);
        wallpaper.setPadding(wp, wp, wp, wp);
        wallpaper.setLayoutParams(Ui.matchWrap());
        wallpaper.addView(preview);
        card.addView(wallpaper);
        TextView caption = Ui.text(a,
                SettingsScreen.t("Preview: Notes widget. On your home screen the widgets "
                        + "follow the phone's light/dark mode.",
                        "معاينة ودجة الملاحظات. على الشاشة الرئيسية تتبع الودجات مظهر الهاتف."),
                12, Ui.FAINT, false);
        LinearLayout.LayoutParams capLp = Ui.matchWrap();
        capLp.topMargin = Ui.dp(a, 8);
        caption.setLayoutParams(capLp);
        card.addView(caption);
        card.addView(Ui.spacer(a, 12));

        final TextView desc = Ui.text(a,
                styleDesc(widgetStyle(a)),
                13, Ui.MUTED, false);
        card.addView(desc);
        card.addView(Ui.spacer(a, 10));

        // Selector chips (scroll row: natural width at large font).
        final Button[] chips = new Button[WidgetStyleLogic.STYLE_COUNT];
        LinearLayout chipRow = Ui.row(a);
        for (int s = 0; s < WidgetStyleLogic.STYLE_COUNT; s++) {
            final int style = s;
            Button chip = Ui.chip(a, styleLabel(style),
                    style == widgetStyle(a));
            chip.setContentDescription(
                    styleLabel(style) + t(" widget background", " — خلفية الودجة"));
            chips[s] = chip;
            chip.setOnClickListener(v -> {
                if (widgetStyle(a) == style) return;
                setWidgetStyle(a, style); // persists + refreshAll
                for (int i = 0; i < chips.length; i++) {
                    Ui.styleChip(chips[i], i == style);
                }
                desc.setText(styleDesc(style));
                paintPreview(a, preview, style);
                Ui.bounce(preview);
            });
            chipRow.addView(chip);
        }
        card.addView(Ui.scrollRow(a, chipRow));
        card.addView(Ui.spacer(a, 14));
        card.addView(Ui.text(a, SettingsScreen.t("How to add", "طريقة الإضافة"),
                14, Ui.TEXT, true));
        card.addView(Ui.text(a, SettingsScreen.t(
                "Touch and hold an empty spot on your home screen, choose Widgets, "
                        + "find Orbit, then drag one into place.",
                "اضغط مطولًا على مساحة فارغة في الشاشة الرئيسية، اختر الأدوات (Widgets)، "
                        + "ابحث عن Orbit ثم اسحب الودجة إلى مكانها."), 13, Ui.MUTED, false));
        return card;
    }

    private static String styleLabel(int style) {
        return CurrencyScreen.arabic()
                ? new String[]{"معتم", "شبه شفاف", "زجاجي"}
                        [WidgetStyleLogic.normalize(style)]
                : WidgetStyleLogic.labelFor(style);
    }

    private static String styleDesc(int style) {
        return CurrencyScreen.arabic()
                ? new String[]{"بطاقة معتمة — أعلى تباين وتخفي الخلفية.",
                        "تعبئة 60% — تلوّن خلفيتك الودجة كاملة.",
                        "زجاج سائل — صافٍ بحافة ناعمة وتظهر خلفيتك من خلاله."}
                        [WidgetStyleLogic.normalize(style)]
                : WidgetStyleLogic.descriptionFor(style);
    }

    /** Mini Notes-widget mock; paintPreview() restyles it in place. */
    private static LinearLayout previewWidget(MainActivity a, int style) {
        LinearLayout box = Ui.column(a);
        int p = Ui.dp(a, 14);
        box.setPadding(p, p, p, p);
        box.setLayoutParams(Ui.matchWrap());

        LinearLayout head = Ui.row(a);
        TextView label = Ui.text(a, t("NOTES", "الملاحظات"), 12,
                WidgetStyleLogic.accentArgb(Ui.DARK), true);
        label.setLetterSpacing(0.14f);
        Ui.singleLine(label);
        head.addView(label, Ui.weight(1f));
        TextView pill = Ui.text(a, t("+ New", "+ جديد"), 12,
                WidgetStyleLogic.accentArgb(Ui.DARK), true);
        Ui.singleLine(pill);
        pill.setPadding(Ui.dp(a, 10), Ui.dp(a, 4),
                Ui.dp(a, 10), Ui.dp(a, 4));
        pill.setTag("pill");
        head.addView(pill);
        box.addView(head);

        String[][] rows = {
                {t("Groceries for Friday", "مشتريات الجمعة"),
                        t("Eggs, spinach, sourdough…", "بيض، سبانخ، خبز…")},
                {t("Trip ideas", "أفكار للسفر"),
                        t("Kyoto in spring, Lisbon in autumn…",
                                "كيوتو ربيعًا، لشبونة خريفًا…")}};
        for (String[] r : rows) {
            LinearLayout row = Ui.column(a);
            row.setTag("row");
            row.setPadding(Ui.dp(a, 12), Ui.dp(a, 8),
                    Ui.dp(a, 12), Ui.dp(a, 8));
            LinearLayout.LayoutParams rlp = Ui.matchWrap();
            rlp.topMargin = Ui.dp(a, 8);
            row.setLayoutParams(rlp);
            TextView t = Ui.text(a, r[0], 14,
                    WidgetStyleLogic.textArgb(Ui.DARK), true);
            Ui.singleLine(t);
            row.addView(t);
            TextView s = Ui.text(a, r[1], 12.5f,
                    WidgetStyleLogic.mutedArgb(Ui.DARK), false);
            Ui.singleLine(s);
            row.addView(s);
            box.addView(row);
        }
        paintPreview(a, box, style);
        return box;
    }

    /** Paint the preview mock with a style's exact WidgetStyleLogic ARGBs. */
    private static void paintPreview(MainActivity a, LinearLayout box,
                                     int style) {
        boolean dark = Ui.DARK;
        if (WidgetStyleLogic.normalize(style)
                == WidgetStyleLogic.STYLE_GLASS) {
            // V4.4.11 liquid glass (restraint redo; V4.4.10 milky):
            // mirror widget_bg.xml layer for
            // layer — specular rim gradient, clear diagonal shell
            // inset by the rim width, top sheen, bottom inner glow —
            // so the preview matches the home screen.
            float r = Ui.dp(a, 20);
            int px = Math.max(1, Ui.dp(a, 1));
            GradientDrawable shell = new GradientDrawable(
                    GradientDrawable.Orientation.TL_BR,
                    new int[]{WidgetStyleLogic.gradientStartArgb(style, dark),
                            WidgetStyleLogic.gradientEndArgb(style, dark)});
            shell.setCornerRadius(r);
            GradientDrawable sheen = new GradientDrawable(
                    GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[]{dark ? 0x14FFFFFF : 0x1FFFFFFF, 0x00FFFFFF});
            sheen.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
            GradientDrawable glow = new GradientDrawable(
                    GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[]{0x00FFFFFF, dark ? 0x12FFFFFF : 0x1AFFFFFF});
            glow.setCornerRadii(new float[]{0, 0, 0, 0, r, r, r, r});
            GradientDrawable lens = new GradientDrawable();
            lens.setColor(0);
            lens.setCornerRadius(r - px);
            lens.setStroke(3 * px, dark ? 0x0DFFFFFF : 0x17FFFFFF);
            GradientDrawable rim = new GradientDrawable();
            rim.setColor(0);
            rim.setCornerRadius(r);
            rim.setStroke(px, dark ? 0x33FFFFFF : 0x59FFFFFF);
            LayerDrawable layers = new LayerDrawable(
                    new Drawable[]{shell, sheen, glow, lens, rim});
            layers.setLayerHeight(1, Ui.dp(a, 18));
            layers.setLayerGravity(1, Gravity.TOP);
            layers.setLayerHeight(2, Ui.dp(a, 22));
            layers.setLayerGravity(2, Gravity.BOTTOM);
            layers.setLayerInset(3, px, px, px, px);
            box.setBackground(layers);
        } else {
            GradientDrawable bg = new GradientDrawable(
                    GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[]{WidgetStyleLogic.gradientStartArgb(style, dark),
                            WidgetStyleLogic.gradientEndArgb(style, dark)});
            bg.setCornerRadius(Ui.dp(a, 20));
            bg.setStroke(Math.max(1, Ui.dp(a, 1)),
                    WidgetStyleLogic.strokeArgb(style, dark));
            box.setBackground(bg);
        }
        box.setElevation(Ui.dp(a, 3));
        for (int i = 0; i < box.getChildCount(); i++) {
            View child = box.getChildAt(i);
            if ("row".equals(child.getTag())) {
                child.setBackground(Ui.shape(
                        WidgetStyleLogic.rowArgb(style, dark), 12, a));
            }
        }
        // Pill lives inside the header row (first child).
        if (box.getChildCount() > 0
                && box.getChildAt(0) instanceof LinearLayout) {
            LinearLayout head = (LinearLayout) box.getChildAt(0);
            for (int i = 0; i < head.getChildCount(); i++) {
                View child = head.getChildAt(i);
                if ("pill".equals(child.getTag())) {
                    GradientDrawable pillBg = Ui.shape(
                            WidgetStyleLogic.pillArgb(style, dark), 999, a);
                    pillBg.setStroke(Math.max(1, Ui.dp(a, 1)),
                            WidgetStyleLogic.strokeArgb(style, dark));
                    child.setBackground(pillBg);
                }
            }
        }
    }

    // ------------------------------------------------------------------
    // Pure helpers (no Android types — JVM-testable, see WidgetDeviceTest)
    // ------------------------------------------------------------------

    public static final class Pure {
        private Pure() {}

        public static final int OVERDUE_ARGB = 0xFFEF4444;

        /** Collapse whitespace, trim, cap length with an ellipsis. */
        public static String truncate(String s, int max) {
            if (s == null) return "";
            String flat = s.replaceAll("\\s+", " ").trim();
            if (max <= 0) return "";
            if (flat.length() <= max) return flat;
            if (max == 1) return "…";
            String cut = flat.substring(0, max - 1);
            // Backtrack to a word boundary only when the cut lands
            // mid-word, and only if it wouldn't waste most of the line.
            boolean midWord = flat.charAt(max - 1) != ' ' && flat.charAt(max) != ' ';
            int space = cut.lastIndexOf(' ');
            if (midWord && space >= (max - 1) * 3 / 5) {
                cut = cut.substring(0, space);
            }
            return cut.trim() + "…";
        }

        public static int clampPriority(int p) {
            return Math.max(0, Math.min(2, p));
        }

        public static String priorityName(int p) {
            switch (clampPriority(p)) {
                case 2: return "High";
                case 0: return "Low";
                default: return "Normal";
            }
        }

        /** Chevron glyph matching the in-app priority icons (V4.3). */
        public static String priorityGlyph(int p) {
            switch (clampPriority(p)) {
                case 2: return "⌃⌃"; // double chevron up = High
                case 0: return "⌄";  // chevron down = Low
                default: return "＝"; // equals bars = Normal
            }
        }

        /** Dot color readable on both the light and dark widget glass. */
        public static int priorityColorArgb(int p) {
            switch (clampPriority(p)) {
                case 2: return 0xFFEF4444;  // red
                case 0: return 0xFF94A3B8;  // slate
                default: return 0xFFF59E0B; // amber (V4.3 ramp)
            }
        }

        public static boolean isOverdue(long dueMillis, long nowMillis) {
            return dueMillis > 0 && dueMillis < nowMillis;
        }

        /**
         * "Today 18:00" / "Tomorrow 09:00" / "Yesterday 09:00" /
         * "12 Jan 09:00" (year added when not this year), prefixed with
         * "Overdue · " when in the past. "" when there is no due date.
         * Mirrors TasksScreen.dueLabel so widget and app agree.
         */
        public static String dueLabel(long dueMillis, long nowMillis) {
            return dueLabel(dueMillis, nowMillis, true);
        }

        public static String dueLabel(long dueMillis, long nowMillis, boolean h24) {
            if (dueMillis <= 0) return "";
            Calendar due = Calendar.getInstance();
            due.setTimeInMillis(dueMillis);
            Calendar today = Calendar.getInstance();
            today.setTimeInMillis(nowMillis);
            int diff = dayDiff(today, due);
            String time = TimeFmt.time(h24, dueMillis);
            String base;
            if (diff == 0) base = "Today " + time;
            else if (diff == 1) base = "Tomorrow " + time;
            else if (diff == -1) base = "Yesterday " + time;
            else {
                String pattern = due.get(Calendar.YEAR) == today.get(Calendar.YEAR)
                        ? "d MMM" : "d MMM yyyy";
                base = new SimpleDateFormat(pattern, Locale.ENGLISH)
                        .format(due.getTime()) + " " + time;
            }
            return isOverdue(dueMillis, nowMillis) ? "Overdue · " + base : base;
        }

        private static int dayDiff(Calendar from, Calendar to) {
            Calendar a = (Calendar) from.clone();
            Calendar b = (Calendar) to.clone();
            for (Calendar cal : new Calendar[]{a, b}) {
                cal.set(Calendar.HOUR_OF_DAY, 0);
                cal.set(Calendar.MINUTE, 0);
                cal.set(Calendar.SECOND, 0);
                cal.set(Calendar.MILLISECOND, 0);
            }
            return (int) Math.round(
                    (b.getTimeInMillis() - a.getTimeInMillis()) / 86400000.0);
        }

        /**
         * Open-task order, identical to TasksScreen: overdue first, then
         * earliest due (no-due last), then priority desc, then oldest.
         */
        public static int taskCompare(int prioA, long dueA, long createdA,
                                      int prioB, long dueB, long createdB,
                                      long nowMillis) {
            boolean overA = isOverdue(dueA, nowMillis);
            boolean overB = isOverdue(dueB, nowMillis);
            if (overA != overB) return overA ? -1 : 1;
            if ((dueA > 0) != (dueB > 0)) return dueA > 0 ? -1 : 1;
            if (dueA > 0 && dueA != dueB) return Long.compare(dueA, dueB);
            int pa = clampPriority(prioA), pb = clampPriority(prioB);
            if (pa != pb) return Integer.compare(pb, pa);
            return Long.compare(createdA, createdB);
        }

        /** Pinned first, then most recently edited (NotesScreen order). */
        public static int noteCompare(boolean pinnedA, long editedA,
                                      boolean pinnedB, long editedB) {
            if (pinnedA != pinnedB) return pinnedA ? -1 : 1;
            return Long.compare(editedB, editedA);
        }

        /**
         * Rows that fit a widget of this height; 0/unknown = medium
         * default (5). Spec: WidgetStyleLogic.rowsForHeight (v4.3
         * extends past 5 rows for tall widgets, up to MAX_ROWS).
         */
        public static int rowsForHeight(int minHeightDp) {
            return WidgetStyleLogic.rowsForHeight(minHeightDp);
        }

        /** "Sunday, 20 Dec" for the Today widget header. */
        public static String dateLabel(long millis) {
            return new SimpleDateFormat("EEEE, d MMM", Locale.ENGLISH)
                    .format(new Date(millis));
        }

        /** Minutes-from-midnight -> "14:05"; wraps into 0..1439. */
        public static String clockLabel(int minutesFromMidnight) {
            return clockLabel(minutesFromMidnight, true);
        }

        public static String clockLabel(int minutesFromMidnight, boolean h24) {
            return TimeFmt.minutes(h24, minutesFromMidnight);
        }
    }
}
