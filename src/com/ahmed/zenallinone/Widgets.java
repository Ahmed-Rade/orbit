package com.ahmed.zenallinone;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.SharedPreferences;
import android.graphics.Paint;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Parcel;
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
 * Orbit home-screen widgets: Tasks + Notes, and Today.
 *
 *  - Tasks + Notes shows notes / open tasks in a scrolling ListView. On
 *    Android 12+ the rows travel inside the widget update itself, so tab
 *    and rows change together; older versions use
 *    {@link WidgetListService}. Row taps and checkbox taps share
 *    one PendingIntent template that opens {@link WidgetClickActivity}.
 *  - The combined widget follows the app's appearance setting through
 *    fixed light/dark layouts; Today follows the system night mode.
 *
 * Call {@link #refreshAll(Context)} after any data change. It is a no-op
 * when no widget is placed. The 30-minute updatePeriodMillis covers
 * date/due label rollover.
 *
 * Background style (Opaque / Translucent / Glass) is persisted under
 * "widget_bg_style"; see WidgetStyleLogic.
 */
public final class Widgets {
    private Widgets() {}

    /** Broadcast action for the widget checkbox (explicit intent). */
    public static final String ACTION_COMPLETE_TASK =
            "com.ahmed.zenallinone.WIDGET_COMPLETE_TASK";
    public static final String EXTRA_TASK_ID = "task_id";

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
            refresh(mgr, app, TodayProvider.class);
            refresh(mgr, app, ComboProvider.class);
        } catch (Exception ignored) {
            // Widgets must never crash the app that hosts their data.
        }
    }

    /**
     * A task save touches only what shows tasks: a combo widget switched
     * to Tasks, and Today's "next" line. The line
     * goes as a partial update, so Today's quote is not re-measured.
     */
    static void refreshTasks(Context c) {
        try {
            Context app = c.getApplicationContext();
            AppWidgetManager mgr = AppWidgetManager.getInstance(app);
            refreshCombo(mgr, app, true);
            int[] today = mgr.getAppWidgetIds(new ComponentName(app, TodayProvider.class));
            if (today.length == 0) return;
            Store store = new Store(app);
            long now = System.currentTimeMillis();
            String dateKey = new SimpleDateFormat("yyyy-MM-dd", Locale.ENGLISH)
                    .format(new Date(now));
            RemoteViews rv = new RemoteViews(app.getPackageName(), R.layout.widget_today);
            rv.setTextViewText(R.id.widget_today_next,
                    nextLine(store, dateKey, now, TimeFmt.is24(app)));
            mgr.partiallyUpdateAppWidget(today, rv);
        } catch (Exception ignored) {
            // Widgets must never crash the app that hosts their data.
        }
    }

    /** A note save touches only a combo widget showing Notes. */
    static void refreshNotes(Context c) {
        try {
            Context app = c.getApplicationContext();
            AppWidgetManager mgr = AppWidgetManager.getInstance(app);
            refreshCombo(mgr, app, false);
        } catch (Exception ignored) {
            // Widgets must never crash the app that hosts their data.
        }
    }

    private static void refreshCombo(AppWidgetManager mgr, Context app, boolean tasks) {
        for (int id : mgr.getAppWidgetIds(new ComponentName(app, ComboProvider.class))) {
            if (comboShowsTasks(app, id) == tasks) {
                updateCombo(mgr, app, id);
            }
        }
    }

    private static void refresh(AppWidgetManager mgr, Context app,
                                Class<? extends AppWidgetProvider> cls) {
        int[] ids = mgr.getAppWidgetIds(new ComponentName(app, cls));
        for (int id : ids) {
            if (cls == ComboProvider.class) updateCombo(mgr, app, id);
            else mgr.updateAppWidget(id, buildToday(app, id));
        }
    }

    /** Redraw one widget. */
    private static void updateCombo(AppWidgetManager mgr, Context c, int id) {
        mgr.updateAppWidget(id, buildCombo(c, id));
        // Never on 12+: there the rows are already in the update, and this
        // call can make Android re-send the views it had stored before.
        if (Build.VERSION.SDK_INT < 31) {
            mgr.notifyAppWidgetViewDataChanged(id, R.id.combo_list);
        }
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
        boolean pill = part == WidgetStyleLogic.PART_PILL;
        boolean panel = part == WidgetStyleLogic.PART_PANEL;
        switch (WidgetStyleLogic.normalize(style)) {
            case WidgetStyleLogic.STYLE_OPAQUE:
                return pill ? R.drawable.widget_pill_opaque
                        : panel ? R.drawable.widget_panel_opaque
                                : R.drawable.widget_bg_opaque;
            case WidgetStyleLogic.STYLE_TRANSLUCENT:
                return pill ? R.drawable.widget_pill_translucent
                        : panel ? R.drawable.widget_panel_translucent
                                : R.drawable.widget_bg_translucent;
            default: // Glass: the unsuffixed drawables layouts reference.
                return pill ? R.drawable.widget_pill
                        : panel ? R.drawable.widget_panel : R.drawable.widget_bg;
        }
    }

    /** Restyle Today: root background, pill fills and panel fills. */
    private static void applyStyle(Context c, RemoteViews rv, int rootId,
                                   int[] pillIds, int[] panelIds) {
        int style = widgetStyle(c); // builds a Store: loads the language
        rv.setInt(rootId, "setLayoutDirection", Ui.dir());
        rv.setInt(rootId, "setBackgroundResource",
                styleDrawableRes(style, WidgetStyleLogic.PART_BG));
        int pill = styleDrawableRes(style, WidgetStyleLogic.PART_PILL);
        for (int id : pillIds) rv.setInt(id, "setBackgroundResource", pill);
        int panel = styleDrawableRes(style, WidgetStyleLogic.PART_PANEL);
        for (int id : panelIds) rv.setInt(id, "setBackgroundResource", panel);
    }

    // ------------------------------------------------------------------
    // Providers (manifest receivers; see report for exact entries)
    // ------------------------------------------------------------------

    public static class TodayProvider extends Base {}

    public abstract static class Base extends AppWidgetProvider {
        @Override
        public void onUpdate(Context c, AppWidgetManager mgr, int[] ids) {
            for (int id : ids) render(c, mgr, id);
        }

        @Override
        public void onAppWidgetOptionsChanged(Context c, AppWidgetManager mgr,
                                              int appWidgetId, Bundle options) {
            render(c, mgr, appWidgetId);
        }

        private void render(Context c, AppWidgetManager mgr, int id) {
            if (this instanceof ComboProvider) updateCombo(mgr, c, id);
            else mgr.updateAppWidget(id, buildToday(c, id));
        }
    }

    // Combined Tasks | Notes widget; the choice is stored per instance.
    private static final String COMBO_PREFS = "orbit_combo_widget";
    private static final String ACTION_SHOW = "com.ahmed.zenallinone.COMBO_SHOW";
    private static final String KEY_TABS_KEPT = "tabs_kept_0910";
    public static class ComboProvider extends Base {
        @Override
        public void onReceive(Context c, Intent i) {
            if (!ACTION_SHOW.equals(i.getAction())) { super.onReceive(c, i); return; }
            int id = i.getIntExtra("id", 0);
            if (id == 0) return;
            c.getSharedPreferences(COMBO_PREFS, 0).edit()
                    .putBoolean("tasks" + id, i.getBooleanExtra("tasks", false)).commit();
            updateCombo(AppWidgetManager.getInstance(c), c, id);
        }

        @Override
        public void onDeleted(Context c, int[] ids) {
            for (int id : ids) {
                c.getSharedPreferences(COMBO_PREFS, 0).edit().remove("tasks" + id).apply();
            }
        }
    }

    private static PendingIntent showIntent(Context c, int id, boolean tasks) {
        Intent i = new Intent(c, ComboProvider.class).setAction(ACTION_SHOW)
                .setData(Uri.parse("orbit://combo/" + id + "/" + tasks))
                .putExtra("id", id).putExtra("tasks", tasks)
                .addFlags(Intent.FLAG_RECEIVER_FOREGROUND); // a tap: no queueing
        return PendingIntent.getBroadcast(c, 0, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    static Intent editorIntent(Context c, boolean task, long id) {
        return new Intent(c, QuickTaskActivity.class)
                .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK)
                .setData(Uri.parse("orbit://edit/" + task + "/" + id))
                .putExtra("task", task).putExtra("id", id);
    }

    static PendingIntent editIntent(Context c, boolean task, long id) {
        Intent i = editorIntent(c, task, id);
        return PendingIntent.getActivity(c, 0, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    // Combined widget art, indexed [Theme.mode][priority 0..2].
    private static final int[][] STRIP_ART = {
            {R.drawable.widget_strip_low, R.drawable.widget_strip_normal, R.drawable.widget_strip_high},
            {R.drawable.combo_l_strip_low, R.drawable.combo_l_strip_normal, R.drawable.combo_l_strip_high},
            {R.drawable.combo_d_strip_low, R.drawable.combo_d_strip_normal, R.drawable.combo_d_strip_high}};
    private static final int[][] PRIO_ART = {
            {R.drawable.widget_prio_low, R.drawable.widget_prio_normal, R.drawable.widget_prio_high},
            {R.drawable.combo_l_prio_low, R.drawable.combo_l_prio_normal, R.drawable.combo_l_prio_high},
            {R.drawable.combo_d_prio_low, R.drawable.combo_d_prio_normal, R.drawable.combo_d_prio_high}};
    private static final int[][] PRIO_BG_ART = {
            {R.drawable.widget_prio_bg_low, R.drawable.widget_prio_bg_normal, R.drawable.widget_prio_bg_high},
            {R.drawable.combo_l_prio_bg_low, R.drawable.combo_l_prio_bg_normal, R.drawable.combo_l_prio_bg_high},
            {R.drawable.combo_d_prio_bg_low, R.drawable.combo_d_prio_bg_normal, R.drawable.combo_d_prio_bg_high}};

    private static int comboRow(int look, int style) {
        boolean opaque = style == WidgetStyleLogic.STYLE_OPAQUE;
        boolean clearer = style == WidgetStyleLogic.STYLE_GLASS;
        if (look == Theme.MODE_LIGHT) {
            return opaque ? R.drawable.combo_l_row_opaque
                    : clearer ? R.drawable.combo_l_row : R.drawable.combo_l_row_translucent;
        }
        if (look == Theme.MODE_DARK) {
            return opaque ? R.drawable.combo_d_row_opaque
                    : clearer ? R.drawable.combo_d_row : R.drawable.combo_d_row_translucent;
        }
        return opaque ? R.drawable.combo_f_row_opaque
                : clearer ? R.drawable.combo_f_row : R.drawable.combo_f_row_translucent;
    }

    /** Card background for the combined widget, in the app's appearance. */
    private static void applyComboStyle(RemoteViews rv, int look, int style) {
        boolean opaque = style == WidgetStyleLogic.STYLE_OPAQUE;
        boolean clearer = style == WidgetStyleLogic.STYLE_GLASS;
        int bg;
        if (look == Theme.MODE_LIGHT) {
            bg = opaque ? R.drawable.combo_l_bg_opaque
                    : clearer ? R.drawable.combo_l_bg : R.drawable.combo_l_bg_translucent;
        } else if (look == Theme.MODE_DARK) {
            bg = opaque ? R.drawable.combo_d_bg_opaque
                    : clearer ? R.drawable.combo_d_bg : R.drawable.combo_d_bg_translucent;
        } else {
            bg = opaque ? R.drawable.combo_f_bg_opaque
                    : clearer ? R.drawable.combo_f_bg : R.drawable.combo_f_bg_translucent;
        }
        rv.setInt(R.id.combo_root, "setLayoutDirection", Ui.dir());
        rv.setInt(R.id.combo_root, "setBackgroundResource", bg);
    }

    static boolean comboShowsTasks(Context c, int appWidgetId) {
        keepExistingComboTabs(c);
        return c.getSharedPreferences(COMBO_PREFS, 0)
                .getBoolean("tasks" + appWidgetId, true);
    }

    /**
     * 0.9.10 made Tasks the default. Before that, a widget that was never
     * switched had nothing stored and showed Notes, so on the first run
     * after an update, store Notes for each such widget. Runs once.
     */
    static synchronized void keepExistingComboTabs(Context c) {
        try {
            SharedPreferences p = c.getSharedPreferences(COMBO_PREFS, 0);
            if (p.getBoolean(KEY_TABS_KEPT, false)) return;
            PackageInfo info = c.getPackageManager()
                    .getPackageInfo(c.getPackageName(), 0);
            SharedPreferences.Editor e = p.edit();
            // A fresh install has no older widgets to preserve.
            if (info.lastUpdateTime > info.firstInstallTime) {
                for (int id : AppWidgetManager.getInstance(c).getAppWidgetIds(
                        new ComponentName(c, ComboProvider.class))) {
                    if (!p.contains("tasks" + id)) e.putBoolean("tasks" + id, false);
                }
            }
            e.putBoolean(KEY_TABS_KEPT, true).commit();
        } catch (Exception ignored) {
            // Leave the flag unset so the next call tries again.
        }
    }

    /** Everything the list shows, in app order. No row cap. */
    static List<JSONObject> comboItems(Context c, boolean tasks, long now) {
        Store store = new Store(c);
        return tasks ? sortedOpenTasks(store, now) : sortedNotes(store);
    }

    static RemoteViews buildCombo(Context c, int appWidgetId) {
        int style = widgetStyle(c); // builds a Store: loads the language
        int look = Theme.mode(c);   // the app's appearance setting
        // One layout per appearance: a changed layout id makes the launcher
        // re-inflate, so no colour from the previous appearance survives.
        RemoteViews rv = new RemoteViews(c.getPackageName(),
                look == Theme.MODE_LIGHT ? R.layout.widget_combo_light
                        : look == Theme.MODE_DARK ? R.layout.widget_combo_dark
                                : R.layout.widget_combo);
        applyComboStyle(rv, look, style);
        boolean tasks = comboShowsTasks(c, appWidgetId);
        long now = System.currentTimeMillis();
        List<JSONObject> items = comboItems(c, tasks, now);
        boolean isEmpty = items.isEmpty();

        String n = t("Notes", "الملاحظات"), k = t("Tasks", "المهام");
        rv.setTextViewText(R.id.combo_notes_on, n);
        rv.setTextViewText(R.id.combo_notes_off, n);
        rv.setTextViewText(R.id.combo_tasks_on, k);
        rv.setTextViewText(R.id.combo_tasks_off, k);
        rv.setViewVisibility(R.id.combo_notes_on, tasks ? View.GONE : View.VISIBLE);
        rv.setViewVisibility(R.id.combo_notes_off, tasks ? View.VISIBLE : View.GONE);
        rv.setViewVisibility(R.id.combo_tasks_on, tasks ? View.VISIBLE : View.GONE);
        rv.setViewVisibility(R.id.combo_tasks_off, tasks ? View.GONE : View.VISIBLE);
        rv.setOnClickPendingIntent(R.id.combo_notes_off, showIntent(c, appWidgetId, false));
        rv.setOnClickPendingIntent(R.id.combo_tasks_off, showIntent(c, appWidgetId, true));

        rv.setOnClickPendingIntent(R.id.combo_add, editIntent(c, tasks, -1));
        // Tapping the selected segment opens that tab (the footer hides when short).
        rv.setOnClickPendingIntent(tasks ? R.id.combo_tasks_on : R.id.combo_notes_on,
                openIntent(c, tasks ? "tasks" : "notes", -1, null, 303));
        rv.setContentDescription(R.id.combo_add,
                tasks ? t("New task", "مهمة جديدة") : t("New note", "ملاحظة جديدة"));

        int hidden = 0;
        if (Build.VERSION.SDK_INT >= 31) {
            hidden = items.size() - putRows(c, rv, items, tasks, look, style, now);
        } else {
            // The data URI gives each widget and tab its own list adapter.
            Intent adapter = new Intent(c, WidgetListService.class)
                    .setData(Uri.parse("orbit://combo-list/" + appWidgetId + "/" + tasks))
                    .putExtra(WidgetListService.EXTRA_WIDGET, appWidgetId)
                    .putExtra(WidgetListService.EXTRA_TASKS, tasks);
            rv.setRemoteAdapter(R.id.combo_list, adapter);
        }
        rv.setEmptyView(R.id.combo_list, R.id.combo_empty);
        rv.setPendingIntentTemplate(R.id.combo_list, rowTemplate(c, appWidgetId));

        float scale = c.getResources().getConfiguration().fontScale;
        int[] size = sizeDp(c, appWidgetId);
        // Strips beside the list never reach it, so a page swipe starting
        // there stays with the launcher. Skipped on narrow widgets.
        int lane = size[0] <= 0 || size[0] >= 180 ? dpPx(c, 14) : 0;
        rv.setViewPadding(R.id.combo_list_area, lane, 0, lane, 0);
        boolean footer = size[1] >= 157;
        String empty = tasks ? t("No open tasks", "لا مهام مفتوحة") : t("No notes yet", "لا ملاحظات بعد");
        if (footer && scale <= 1.3f) empty += "\n" + t("Tap + to add one", "اضغط + للإضافة");
        // Blank while there are items, so nothing flashes as the list loads.
        rv.setTextViewText(R.id.combo_empty, isEmpty ? empty : "");
        rv.setViewVisibility(R.id.combo_more, footer ? View.VISIBLE : View.GONE);
        rv.setTextViewText(R.id.combo_more, hidden > 0
                ? "+" + hidden + t(" more · Open Orbit", " أخرى · افتح Orbit")
                : t("Open Orbit", "افتح Orbit"));
        rv.setOnClickPendingIntent(R.id.combo_more,
                openIntent(c, tasks ? "tasks" : "notes", -1, null, 303));
        return rv;
    }

    /** Keeps one widget update well inside Android's 1 MB transfer limit. */
    static final int ROW_BYTES_BUDGET = 500_000;

    /** Android 12+: put the rows in the update. Returns how many fit. */
    private static int putRows(Context c, RemoteViews rv, List<JSONObject> items,
                               boolean tasks, int look, int style, long now) {
        RemoteViews.RemoteCollectionItems.Builder rows =
                new RemoteViews.RemoteCollectionItems.Builder().setHasStableIds(true);
        int bytes = 0, n = 0;
        for (JSONObject o : items) {
            RemoteViews row = buildRow(c, o, tasks, look, style, now);
            Parcel p = Parcel.obtain();
            row.writeToParcel(p, 0);
            bytes += p.dataSize();
            p.recycle();
            if (bytes > ROW_BYTES_BUDGET) break;
            rows.addItem(o.optLong("id", n), row);
            n++;
        }
        rv.setRemoteAdapter(R.id.combo_list, rows.build());
        return n;
    }

    /** Mutable so each row can fill in which item was tapped. */
    private static PendingIntent rowTemplate(Context c, int appWidgetId) {
        Intent i = new Intent(c, WidgetClickActivity.class)
                .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_MULTIPLE_TASK
                        | Intent.FLAG_ACTIVITY_NO_ANIMATION)
                .setData(Uri.parse("orbit://combo-click/" + appWidgetId));
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 31) flags |= PendingIntent.FLAG_MUTABLE;
        return PendingIntent.getActivity(c, 0, i, flags);
    }

    /** One list row. */
    static RemoteViews buildRow(Context c, JSONObject o, boolean tasks, int look,
                                int style, long now) {
        RemoteViews rv = emptyRow(c, look, style);
        long id = o.optLong("id", -1);
        String title = o.optString("title", "").trim();
        String body = tasks ? "" : o.optString("body", "");
        if (title.isEmpty()) { title = Pure.truncate(body, 48); body = ""; }
        if (title.isEmpty()) title = t("Untitled", "بدون عنوان");
        boolean roomy = c.getResources().getConfiguration().fontScale <= 1.3f;
        rv.setTextViewText(R.id.combo_title, Pure.truncate(title, 60));
        rv.setTextViewText(R.id.combo_sub, Pure.truncate(body, 90));
        rv.setViewVisibility(R.id.combo_sub,
                body.trim().isEmpty() || !roomy ? View.GONE : View.VISIBLE);
        rv.setViewVisibility(R.id.combo_check, tasks ? View.VISIBLE : View.GONE);
        rv.setViewVisibility(R.id.combo_strip, tasks ? View.VISIBLE : View.GONE);
        rv.setViewVisibility(R.id.combo_meta, tasks ? View.VISIBLE : View.GONE);
        rv.setOnClickFillInIntent(R.id.combo_row,
                WidgetClickActivity.fillIn(tasks, id, false));
        if (tasks) {
            bindMeta(c, rv, o, now, 12, R.id.combo_strip, R.id.combo_prio,
                    R.id.combo_due, R.id.combo_over, look);
            rv.setContentDescription(R.id.combo_check, t("Complete ", "إكمال ") + title);
            rv.setOnClickFillInIntent(R.id.combo_check,
                    WidgetClickActivity.fillIn(true, id, true));
        }
        return rv;
    }

    /** A styled, unfilled row; also the placeholder while rows load. */
    static RemoteViews emptyRow(Context c, int look, int style) {
        RemoteViews rv = new RemoteViews(c.getPackageName(),
                look == Theme.MODE_LIGHT ? R.layout.widget_combo_item_l
                        : look == Theme.MODE_DARK ? R.layout.widget_combo_item_d
                                : R.layout.widget_combo_item_f);
        rv.setInt(R.id.combo_row, "setLayoutDirection", Ui.dir());
        rv.setInt(R.id.combo_row, "setBackgroundResource", comboRow(look, style));
        rv.setViewVisibility(R.id.combo_check, View.GONE);
        return rv;
    }

    /** Checkbox tap in the widget: complete silently, then refresh. */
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
                    return; // saveTasks already refreshed the widgets
                }
            } catch (Exception ignored) {
                // Never crash on a widget tap; refresh below still runs.
            }
            refreshAll(c);
        }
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

    /** "Overdue · Today 09:00", worded like the app's task rows. "" = no date. */
    private static String rowDue(Context c, JSONObject task, long now) {
        long due = task.optLong("dueMillis", 0);
        if (due <= 0) return "";
        return (Pure.isOverdue(due, now) ? t("Overdue · ", "متأخرة · ") : "")
                + TasksScreen.dueLabel(c, due);
    }

    /**
     * Priority strip, priority chip and due chip, as on the app's task
     * rows. Colours sit in resources so the launcher resolves light/dark;
     * overdue is a second TextView for the same reason.
     */
    private static void bindMeta(Context c, RemoteViews rv, JSONObject task, long now,
                                 float sp, int strip, int prio, int due, int over, int look) {
        int p = Pure.clampPriority(task.optInt("priority", 1));
        boolean overdue = Pure.isOverdue(task.optLong("dueMillis", 0), now);
        int level = overdue || p == 2 ? 2 : p;
        rv.setInt(strip, "setBackgroundResource", STRIP_ART[look][level]);
        rv.setImageViewResource(prio, PRIO_ART[look][p]);
        rv.setInt(prio, "setBackgroundResource", PRIO_BG_ART[look][p]);
        rv.setContentDescription(prio, p == 2 ? t("High priority", "أولوية عالية")
                : p == 0 ? t("Low priority", "أولوية منخفضة")
                : t("Normal priority", "أولوية عادية"));
        String label = rowDue(c, task, now);
        int shown = overdue ? over : due;
        rv.setViewVisibility(due, !overdue && !label.isEmpty() ? View.VISIBLE : View.GONE);
        rv.setViewVisibility(over, overdue ? View.VISIBLE : View.GONE);
        rv.setTextViewText(shown, label);
        rv.setTextViewTextSize(shown, TypedValue.COMPLEX_UNIT_SP, sp);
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
        applyStyle(c, rv, R.id.widget_today_root,
                new int[]{R.id.widget_today_new_note,
                        R.id.widget_today_new_task},
                new int[]{R.id.widget_today_quote_box,
                        R.id.widget_today_next});
        rv.setOnClickPendingIntent(R.id.widget_today_root,
                openIntent(c, "today", -1, null, 300));
        rv.setOnClickPendingIntent(R.id.widget_today_new_note,
                openIntent(c, "notes", -1, "new_note", 301));
        rv.setOnClickPendingIntent(R.id.widget_today_new_task,
                editIntent(c, true, -1));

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

    // ------------------------------------------------------------------
    // Tools UI: widget background style card (coordinator inserts this
    // into ToolsScreens.buildGrid, e.g. after appearanceCard(a))
    // ------------------------------------------------------------------

    /**
     * Self-contained Tools card: Opaque/Translucent/Glass selector chips
     * + a live mini widget preview over a fake wallpaper (so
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
        LinearLayout card = Ui.settingsCard(a, Ui.TEAL);
        card.addView(Ui.settingsHeader(a, "today", Ui.TEAL,
                SettingsScreen.t("Home screen widgets", "ودجات الشاشة الرئيسية"),
                SettingsScreen.t("Background style for the Tasks + Notes and Today widgets. "
                        + "Applies right away.",
                        "خلفية ودجتي الملاحظات والمهام واليوم. تُطبّق فورًا.")));
        card.addView(Ui.spacer(a, 16));

        // Live mini-preview over a flat stand-in wallpaper.
        final LinearLayout preview = previewWidget(a, widgetStyle(a));
        LinearLayout wallpaper = Ui.column(a);
        wallpaper.setBackground(Ui.shape(Ui.CARD2, 18, a));
        int wp = Ui.dp(a, 14);
        wallpaper.setPadding(wp, wp, wp, wp);
        wallpaper.setLayoutParams(Ui.matchWrap());
        wallpaper.addView(preview);
        card.addView(wallpaper);
        TextView caption = Ui.text(a,
                SettingsScreen.t("Style preview. On your home screen, Tasks + Notes "
                        + "follows Orbit's appearance; Today follows the phone.",
                        "معاينة النمط. على الشاشة الرئيسية تتبع ودجة الملاحظات والمهام "
                        + "مظهر Orbit، وتتبع ودجة اليوم مظهر الهاتف."),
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
        card.addView(Ui.text(a, t("Tasks + Notes widget: scroll through all open tasks and notes. Add it from your home screen's widget picker.",
                "أداة الملاحظات والمهام: مرر بين كل الملاحظات والمهام المفتوحة. أضفها من قائمة الأدوات في الشاشة الرئيسية."),
                13, Ui.MUTED, false));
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

    /** Mini widget mock; paintPreview() restyles it in place. */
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
        TextView pill = Ui.text(a, "+", 12,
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
        GradientDrawable bg = Ui.shape(
                WidgetStyleLogic.gradientStartArgb(style, dark), 20, a);
        bg.setStroke(Math.max(1, Ui.dp(a, 1)),
                WidgetStyleLogic.strokeArgb(style, dark));
        box.setBackground(bg);
        box.setElevation(0);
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
