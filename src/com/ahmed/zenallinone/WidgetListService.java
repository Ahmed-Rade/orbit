package com.ahmed.zenallinone;

import android.content.Context;
import android.content.Intent;
import android.widget.RemoteViews;
import android.widget.RemoteViewsService;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Rows for the widget's list on Android 11 and older. Newer versions get
 * the rows inside the widget update; see Widgets.buildCombo.
 */
public class WidgetListService extends RemoteViewsService {
    static final String EXTRA_WIDGET = "widget";
    static final String EXTRA_TASKS = "tasks";
    static final String EXTRA_TODAY = "today";

    @Override
    public RemoteViewsFactory onGetViewFactory(Intent intent) {
        if (intent.getBooleanExtra(EXTRA_TODAY, false)) {
            return new TodayFactory(getApplicationContext(),
                    intent.getIntExtra(EXTRA_WIDGET, 0));
        }
        return new Factory(getApplicationContext(),
                intent.getBooleanExtra(EXTRA_TASKS, false));
    }

    /** The Orbit Today list on Android 11 and older. */
    private static final class TodayFactory implements RemoteViewsFactory {
        private final Context c;
        private final int widget;
        private volatile List<Widgets.TodayItem> items = new ArrayList<>();
        private volatile int look, style;
        private volatile long now;

        TodayFactory(Context c, int widget) {
            this.c = c;
            this.widget = widget;
        }

        @Override public void onCreate() {}

        @Override
        public void onDataSetChanged() {
            try {
                now = System.currentTimeMillis();
                style = Widgets.widgetStyle(c);
                look = Theme.mode(c);
                items = Widgets.todayItems(c, widget, now);
            } catch (Exception ignored) {
                // Keep the last good rows.
            }
        }

        @Override public void onDestroy() { items = new ArrayList<>(); }
        @Override public int getCount() { return items.size(); }

        @Override
        public RemoteViews getViewAt(int position) {
            List<Widgets.TodayItem> list = items;
            if (position < 0 || position >= list.size()) return getLoadingView();
            return Widgets.todayRow(c, list.get(position), look, style, now);
        }

        @Override public RemoteViews getLoadingView() { return Widgets.emptyRow(c, look, style); }
        @Override public int getViewTypeCount() { return 3; }
        @Override public long getItemId(int position) { return position; }
        @Override public boolean hasStableIds() { return false; }
    }

    /** Data is read once per change and cached until the next one. */
    private static final class Factory implements RemoteViewsFactory {
        private final Context c;
        private final boolean tasks;
        private volatile List<JSONObject> items = new ArrayList<>();
        private volatile int look, style;
        private volatile long now;

        Factory(Context c, boolean tasks) {
            this.c = c;
            this.tasks = tasks;
        }

        @Override public void onCreate() {}

        @Override
        public void onDataSetChanged() {
            try {
                now = System.currentTimeMillis();
                style = Widgets.widgetStyle(c);
                look = Theme.mode(c);
                items = Widgets.comboItems(c, tasks, now);
            } catch (Exception ignored) {
                // Keep the last good rows.
            }
        }

        @Override public void onDestroy() { items = new ArrayList<>(); }

        @Override public int getCount() { return items.size(); }

        @Override
        public RemoteViews getViewAt(int position) {
            List<JSONObject> list = items;
            if (position < 0 || position >= list.size()) return getLoadingView();
            return Widgets.buildRow(c, list.get(position), tasks, look, style, now);
        }

        @Override public RemoteViews getLoadingView() { return Widgets.emptyRow(c, look, style); }

        /** One item layout per appearance. */
        @Override public int getViewTypeCount() { return 3; }

        @Override
        public long getItemId(int position) {
            List<JSONObject> list = items;
            return position >= 0 && position < list.size()
                    ? list.get(position).optLong("id", position) : position;
        }

        @Override public boolean hasStableIds() { return true; }
    }
}
