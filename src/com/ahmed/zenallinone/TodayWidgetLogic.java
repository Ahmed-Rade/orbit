package com.ahmed.zenallinone;

/** What the Orbit Today widget shows at a given size. Pure, no Android types. */
public final class TodayWidgetLogic {
    private TodayWidgetLogic() {}

    /** Launch buttons, in display order. */
    public static final int CLOCK = 0, TASK = 1, NOTE = 2, WEATHER = 3,
            CURRENCY = 4, CALC = 5;
    /** Which to keep first when narrow; alarm and weather have header taps. */
    private static final int[] KEEP = {TASK, NOTE, CALC, CLOCK, CURRENCY, WEATHER};

    public static final class Plan {
        public boolean date = true, alarm, weather, tasks, launch, list;
        public final boolean[] buttons = new boolean[6];
        /** Task lines under the count when there is no scrolling list. */
        public int taskLines;
        /** Height of the scrolling list, in dp. */
        public int listDp;
    }

    /** Unknown sizes (0) are treated as the default 4x3 placement. */
    public static Plan plan(int w, int h, float fontScale) {
        if (w <= 0) w = 300;
        if (h <= 0) h = 200;
        float s = Math.max(1f, fontScale);
        Plan p = new Plan();
        int line = Math.round(24 * s);
        int free = h - 16 - line; // padding and date
        if (free >= line) { p.alarm = true; free -= line; }
        // Below 150dp tall the widget is "small": the header comes first.
        // Taller, the fixed 48dp launch row is reserved before weather,
        // so large fonts cannot push the tools off the widget.
        boolean small = h < 150;
        if (small && free >= line) { p.weather = true; free -= line; }
        int count = Math.min(6, (w - 16) / 48);
        if (p.alarm && (!small || p.weather) && count > 0 && free >= 48) {
            p.launch = true;
            free -= 48;
            for (int i = 0; i < count; i++) p.buttons[KEEP[i]] = true;
        }
        if (!small && free >= line) { p.weather = true; free -= line; }
        if (p.weather && w >= 180 && free >= Math.round(44 * s)) {
            p.tasks = true;
            free -= line; // the "Tasks today" heading
            if (free >= 100) {
                p.list = true;
                p.listDp = free - 4; // its top margin
            } else {
                p.taskLines = Math.max(1, free / Math.round(20 * s));
            }
        }
        return p;
    }
}
