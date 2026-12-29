package com.ahmed.zenallinone;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * V4.4 Today editor — pure layout model, no Android deps so the
 * JVM suites can pin every rule (reorder math, hide/restore,
 * reset, persistence round-trip, migration tolerance, options,
 * clock formatting).
 *
 * Every Today section is a tile. The layout (visible order,
 * hidden set, per-tile options) serializes to one compact
 * string stored as a scalar pref ("today_layout_v1"), which
 * means backup export/import carries it automatically through
 * Store.dumpSettings — no backup format change.
 *
 * Encoding: v1|visible,csv|hidden,csv|key=value;key=value
 *
 * Tolerance rules (migration safety):
 *  - null/empty/garbage -> defaults (pre-V4.4 data = default).
 *  - unknown tile ids are dropped, duplicates dropped.
 *  - known tiles missing from both lists (e.g. a tile added in
 *    a future version, or a hand-edited backup) are appended
 *    visible at the end — never silently lost.
 *  - unknown option keys are kept (forward compat); known
 *    options are clamped/validated on read.
 */
public final class TodayLayoutLogic {
    private TodayLayoutLogic() {}

    public static final String PREF_KEY = "today_layout_v1";

    /**
     * V4.4.2 motto (the owner: V4.4.1's "Your day, in orbit" was
     * redundant after ORBIT and not meaningful). Default is
     * short enough for ONE header line beside the pencil at
     * large font, never "…"; the owner can replace it with his own
     * (OPT_CUSTOM_MOTTO, capped, empty hides it).
     */
    public static final String MOTTO = "Your world, together.";
    public static final String HEADER_TEXT = "Orbit · your world, together";
    public static final int MOTTO_MAX_CHARS = 36;

    // ---- V4.4.1 edit-strip geometry (dp, pinned by tests) ----
    // Each tile in edit mode gets a control strip INSIDE its
    // outline: [grip][label][gear][x]. Buttons are solid and
    // separated — V4.4's floating transparent badges overlapped
    // content and each other and swallowed drags.
    public static final int STRIP_BTN_DP = 40;    // gear / x touch+visual
    public static final int STRIP_BTN_ICON_DP = 19;
    public static final int STRIP_GRIP_W_DP = 56; // drag handle pill
    public static final int STRIP_GAP_DP = 8;
    public static final int STRIP_PAD_DP = 8;     // outline inner padding

    public static final String BRAND = "brand";
    public static final String GREETING = "greeting";
    public static final String CLOCK = "clock";
    public static final String QUOTE = "quote";
    public static final String TASKS = "tasks";
    public static final String EVENTS = "events";
    public static final String NOTES = "notes";
    public static final String QUICK = "quick";
    public static final String CURRENCY = "currency";
    public static final String WEATHER = "weather";

    /** Canonical tile set + default order (the pre-V4.4 Today). */
    public static final String[] TILES = {
            BRAND, GREETING, CLOCK, QUOTE, TASKS, EVENTS, NOTES, QUICK,
            CURRENCY, WEATHER};

    public static String label(String id) {
        switch (id == null ? "" : id) {
            case BRAND: return "Orbit header";
            case GREETING: return "Greeting";
            case CLOCK: return "Clock";
            case QUOTE: return "Quote of the day";
            case TASKS: return "Open tasks";
            case EVENTS: return "Today's events";
            case NOTES: return "Notes";
            case QUICK: return "Quick actions";
            case CURRENCY: return "Currency";
            case WEATHER: return "Weather";
            default: return id == null ? "" : id;
        }
    }

    public static boolean isTile(String id) {
        if (id == null) return false;
        for (String t : TILES) if (t.equals(id)) return true;
        return false;
    }

    // ---- Option keys + defaults ----
    public static final String OPT_CLOCK_24 = "clock24";       // 1=24h 0=12h
    public static final String OPT_CLOCK_SEC = "clockSec";     // show seconds
    public static final String OPT_CLOCK_DATE = "clockDate";   // date caption
    public static final String OPT_QUOTE_CAT = "quoteCat";     // All/Islamic/...
    public static final String OPT_TASKS_MAX = "tasksMax";     // 1..5
    public static final String OPT_EVENTS_MAX = "eventsMax";   // 1..5
    public static final String OPT_NOTES_LATEST = "notesLatest";
    public static final String OPT_GREET_SUB = "greetSub";     // subline+date
    public static final String OPT_BRAND_MOTTO = "brandMotto";
    public static final String OPT_CUSTOM_MOTTO = "customMotto";
    public static final String OPT_QUICK_ACTIONS = "quickActions";

    public static final String[] QUOTE_CATS = {
            "All", "Islamic", "Motivation", "Wisdom", "Life", "Love", "Humor"};

    public static final String[] QUICK_IDS = {"note", "task", "calc", "clock"};

    public static String quickLabel(String id) {
        switch (id == null ? "" : id) {
            case "note": return "New note";
            case "task": return "Add task";
            case "calc": return "Calculator";
            case "clock": return "Clock";
            default: return id == null ? "" : id;
        }
    }

    /** Mutable layout state. */
    public static final class Layout {
        public final List<String> order = new ArrayList<>();   // visible
        public final List<String> hidden = new ArrayList<>();
        public final Map<String, String> opts = new LinkedHashMap<>();

        public boolean isVisible(String id) { return order.contains(id); }
        public boolean isHidden(String id) { return hidden.contains(id); }
        public boolean allHidden() { return order.isEmpty(); }

        public String encode() {
            StringBuilder sb = new StringBuilder("v1|");
            sb.append(join(order)).append('|').append(join(hidden)).append('|');
            boolean first = true;
            for (Map.Entry<String, String> e : opts.entrySet()) {
                if (!first) sb.append(';');
                first = false;
                sb.append(e.getKey()).append('=').append(
                        OPT_CUSTOM_MOTTO.equals(e.getKey())
                                ? escapeOpt(e.getValue()) : e.getValue());
            }
            return sb.toString();
        }

        /** Move visible tile from index to index (both clamped). */
        public void move(int from, int to) {
            if (order.isEmpty()) return;
            from = clamp(from, 0, order.size() - 1);
            to = clamp(to, 0, order.size() - 1);
            if (from == to) return;
            String id = order.remove(from);
            order.add(to, id);
        }

        /** Hide a visible tile. Returns false if it wasn't visible. */
        public boolean hide(String id) {
            if (!order.remove(id)) return false;
            if (!hidden.contains(id)) hidden.add(id);
            return true;
        }

        /** Restore a hidden tile at the end of the visible list. */
        public boolean restore(String id) {
            if (!hidden.remove(id)) return false;
            if (!order.contains(id)) order.add(id);
            return true;
        }

        // ---- typed option reads (validated/clamped) ----
        public boolean optBool(String key, boolean def) {
            String v = opts.get(key);
            if (v == null) return def;
            if ("1".equals(v) || "true".equals(v)) return true;
            if ("0".equals(v) || "false".equals(v)) return false;
            return def;
        }

        public int optInt(String key, int def, int min, int max) {
            String v = opts.get(key);
            if (v == null) return def;
            try {
                return clamp(Integer.parseInt(v.trim()), min, max);
            } catch (Exception e) {
                return def;
            }
        }

        public String optStr(String key, String def) {
            String v = opts.get(key);
            return v == null || v.isEmpty() ? def : v;
        }

        public void setBool(String key, boolean v) {
            opts.put(key, v ? "1" : "0");
        }

        public void setInt(String key, int v) {
            opts.put(key, String.valueOf(v));
        }

        public void setStr(String key, String v) {
            if (v == null) opts.remove(key);
            else opts.put(key, v);
        }

        /** Quote category, validated against the known set. */
        public String quoteCat() {
            String v = optStr(OPT_QUOTE_CAT, "All");
            for (String c : QUOTE_CATS) if (c.equals(v)) return v;
            return "All";
        }

        /**
         * Enabled quick actions in canonical order. Unknown ids
         * dropped; empty/invalid falls back to all four (the tile
         * must never render as an empty shell).
         */
        public List<String> quickActions() {
            String v = opts.get(OPT_QUICK_ACTIONS);
            List<String> out = new ArrayList<>();
            if (v != null) {
                List<String> wanted = Arrays.asList(v.split("\\+"));
                for (String id : QUICK_IDS) {
                    if (wanted.contains(id)) out.add(id);
                }
            }
            if (out.isEmpty()) out.addAll(Arrays.asList(QUICK_IDS));
            return out;
        }

        public void setQuickActions(List<String> ids) {
            List<String> clean = new ArrayList<>();
            for (String id : QUICK_IDS) {
                if (ids != null && ids.contains(id)) clean.add(id);
            }
            if (clean.isEmpty()) clean.addAll(Arrays.asList(QUICK_IDS));
            StringBuilder sb = new StringBuilder();
            for (String id : clean) {
                if (sb.length() > 0) sb.append('+');
                sb.append(id);
            }
            opts.put(OPT_QUICK_ACTIONS, sb.toString());
        }

        /** True once the owner has set (or cleared) his own motto. */
        public boolean hasCustomMotto() {
            return opts.containsKey(OPT_CUSTOM_MOTTO);
        }

        /** Effective motto; "" means hidden (custom cleared). */
        public String motto() {
            if (!hasCustomMotto()) return MOTTO;
            return sanitizeMotto(opts.get(OPT_CUSTOM_MOTTO));
        }

        /**
         * Set a custom motto (sanitized + capped). Empty hides
         * the motto; typing the default clears the custom value
         * so reset/backup stay canonical.
         */
        public void setMotto(String raw) {
            String clean = sanitizeMotto(raw);
            if (MOTTO.equals(clean)) opts.remove(OPT_CUSTOM_MOTTO);
            else opts.put(OPT_CUSTOM_MOTTO, clean);
            if (!clean.isEmpty()) setBool(OPT_BRAND_MOTTO, true);
        }

        public void clearCustomMotto() {
            opts.remove(OPT_CUSTOM_MOTTO);
            setBool(OPT_BRAND_MOTTO, true);
        }

        /** One-line header: "Orbit" alone when motto off/empty. */
        public String headerText() {
            String m = motto();
            while (m.endsWith(".")) m = m.substring(0, m.length() - 1).trim();
            if (!optBool(OPT_BRAND_MOTTO, true) || m.isEmpty()) {
                return "Orbit";
            }
            return "Orbit \u00b7 " + lowerFirst(m);
        }
    }

    /** Collapse whitespace/control chars, trim, cap length. */
    public static String sanitizeMotto(String raw) {
        if (raw == null) return "";
        String clean = raw.replaceAll("[\\p{Cntrl}]+", " ")
                .replaceAll("\\s+", " ").trim();
        if (clean.length() > MOTTO_MAX_CHARS) {
            clean = clean.substring(0, MOTTO_MAX_CHARS).trim();
            // Never split a surrogate pair at the cap.
            if (!clean.isEmpty()
                    && Character.isHighSurrogate(
                            clean.charAt(clean.length() - 1))) {
                clean = clean.substring(0, clean.length() - 1).trim();
            }
        }
        return clean;
    }

    private static String lowerFirst(String s) {
        if (s.isEmpty()) return s;
        return Character.toLowerCase(s.charAt(0)) + s.substring(1);
    }

    // Custom motto is free text inside a ;/= delimited encoding:
    // percent-escape the delimiters (and % itself) so any motto
    // round-trips through persistence + backup unchanged.
    static String escapeOpt(String v) {
        if (v == null) return "";
        return v.replace("%", "%25").replace(";", "%3B")
                .replace("=", "%3D").replace("|", "%7C");
    }

    static String unescapeOpt(String v) {
        if (v == null) return "";
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < v.length(); i++) {
            char c = v.charAt(i);
            if (c == '%' && i + 2 < v.length()) {
                try {
                    out.append((char) Integer.parseInt(
                            v.substring(i + 1, i + 3), 16));
                    i += 2;
                    continue;
                } catch (NumberFormatException ignored) {}
            }
            out.append(c);
        }
        return out.toString();
    }

    public static Layout defaults() {
        Layout l = new Layout();
        l.order.addAll(Arrays.asList(TILES));
        l.setBool(OPT_CLOCK_24, true);
        l.setBool(OPT_CLOCK_SEC, true);
        l.setBool(OPT_CLOCK_DATE, false);
        l.setStr(OPT_QUOTE_CAT, "All");
        l.setInt(OPT_TASKS_MAX, 3);
        l.setInt(OPT_EVENTS_MAX, 3);
        l.setBool(OPT_NOTES_LATEST, true);
        l.setBool(OPT_GREET_SUB, true);
        l.setBool(OPT_BRAND_MOTTO, true);
        l.setQuickActions(Arrays.asList(QUICK_IDS));
        return l;
    }

    /** Parse a stored layout; any corruption degrades to defaults. */
    public static Layout parse(String raw) {
        if (raw == null || raw.trim().isEmpty()) return defaults();
        try {
            String[] parts = raw.split("\\|", -1);
            if (parts.length < 3 || !"v1".equals(parts[0].trim())) {
                return defaults();
            }
            Layout l = defaults();
            l.order.clear();
            l.hidden.clear();
            addKnown(l.order, parts[1]);
            for (String id : splitCsv(parts[2])) {
                if (isTile(id) && !l.order.contains(id)
                        && !l.hidden.contains(id)) {
                    l.hidden.add(id);
                }
            }
            // Known tiles in neither list (future tile / edited
            // backup): append visible, never lose a tile.
            for (String t : TILES) {
                if (!l.order.contains(t) && !l.hidden.contains(t)) {
                    l.order.add(t);
                }
            }
            if (parts.length >= 4) {
                for (String pair : parts[3].split(";")) {
                    int eq = pair.indexOf('=');
                    if (eq <= 0) continue;
                    String k = pair.substring(0, eq).trim();
                    String v = pair.substring(eq + 1).trim();
                    if (!k.isEmpty()) {
                        l.opts.put(k, OPT_CUSTOM_MOTTO.equals(k)
                                ? unescapeOpt(v) : v);
                    }
                }
            }
            return l;
        } catch (Exception e) {
            return defaults();
        }
    }

    private static void addKnown(List<String> out, String csv) {
        for (String id : splitCsv(csv)) {
            if (isTile(id) && !out.contains(id)) out.add(id);
        }
    }

    private static List<String> splitCsv(String csv) {
        List<String> out = new ArrayList<>();
        if (csv == null) return out;
        for (String s : csv.split(",")) {
            String t = s.trim();
            if (!t.isEmpty()) out.add(t);
        }
        return out;
    }

    private static String join(List<String> ids) {
        StringBuilder sb = new StringBuilder();
        for (String id : ids) {
            if (sb.length() > 0) sb.append(',');
            sb.append(id);
        }
        return sb.toString();
    }

    static int clamp(int v, int min, int max) {
        return Math.max(min, Math.min(max, v));
    }

    // ---- Drag reorder math ----

    /**
     * Insertion index for the dragged tile, given the vertical
     * centers of the OTHER visible tiles (in current order) and
     * the dragged tile's current visual center. The dragged tile
     * inserts before the first other tile whose center is below
     * its own center. Pure + pinned by tests; the UI feeds it
     * real geometry each move event.
     */
    public static int insertIndex(int[] otherCentersY, int draggedCenterY) {
        if (otherCentersY == null) return 0;
        int idx = 0;
        for (int c : otherCentersY) {
            if (draggedCenterY > c) idx++;
            else break;
        }
        return idx;
    }

    /**
     * Apply a live-drag reorder: the dragged tile currently sits
     * at {@code from} in the visible order; the finger says it
     * belongs at {@code insert} among the others. Returns the
     * new index of the dragged tile (== insert, since removing
     * it first shifts everything after {@code from} down one and
     * insert was computed against the others-only list).
     */
    public static int dragTargetIndex(int from, int insert, int size) {
        if (size <= 0) return 0;
        return clamp(insert, 0, size - 1);
    }

    /**
     * V4.4.1 drag slots: tops for tiles laid out in the given
     * sequence. heights[i] is the i-th tile's measured height in
     * that sequence, gapPx the uniform bottom margin after each
     * tile, baseTopPx the first tile's top. Pure so the UI can
     * FLIP neighbours by translation only — the dragged view is
     * NEVER detached/re-parented mid-gesture (V4.4 removed and
     * re-added it on every reorder, which cancels the touch
     * stream: the tile dropped out of the finger's hand).
     */
    public static int[] slotTops(int[] heights, int gapPx, int baseTopPx) {
        if (heights == null) return new int[0];
        int[] tops = new int[heights.length];
        int y = baseTopPx;
        for (int i = 0; i < heights.length; i++) {
            tops[i] = y;
            y += Math.max(0, heights[i]) + Math.max(0, gapPx);
        }
        return tops;
    }

    // ---- Clock + quote helpers ----

    /** "14:05:09" / "14:05" / "2:05:09 PM" / "2:05 PM". */
    public static String formatClock(int hour24, int minute, int second,
                                     boolean use24, boolean showSeconds) {
        int h = ((hour24 % 24) + 24) % 24;
        StringBuilder sb = new StringBuilder();
        if (use24) {
            sb.append(pad(h));
        } else {
            int h12 = h % 12;
            if (h12 == 0) h12 = 12;
            sb.append(h12);
        }
        sb.append(':').append(pad(minute));
        if (showSeconds) sb.append(':').append(pad(second));
        if (!use24) sb.append(h < 12 ? " AM" : " PM");
        return sb.toString();
    }

    private static String pad(int v) {
        int n = ((v % 60) + 60) % 60;
        return n < 10 ? "0" + n : String.valueOf(n);
    }

    /**
     * V4.4.2 clock fit (the owner: 12h + seconds showed
     * "12:42:53 …"). Weighted em-units for the clock string,
     * with the AM/PM suffix rendered at 45% size in the UI.
     * Pure so every format combo is pinned by tests.
     */
    public static float clockUnits(String text) {
        if (text == null) return 0f;
        String main = text;
        float units = 0f;
        if (text.endsWith(" AM") || text.endsWith(" PM")) {
            main = text.substring(0, text.length() - 3);
            units += 0.28f + 2 * 0.68f * 0.45f; // space + suffix
        }
        for (int i = 0; i < main.length(); i++) {
            char c = main.charAt(i);
            if (c >= '0' && c <= '9') units += 0.60f;
            else if (c == ':') units += 0.34f;
            else if (c == ' ') units += 0.28f;
            else units += 0.62f;
        }
        return units;
    }

    /**
     * Largest clock text size (dp) that fits availDp, capped at
     * maxDp, with a 4% safety margin. Never returns a size
     * whose estimated width exceeds the tile — no ellipsis.
     */
    public static float clockFitDp(String text, float availDp,
                                   float maxDp) {
        float units = clockUnits(text);
        if (units <= 0f || availDp <= 0f) return maxDp;
        float fit = availDp / (units * 1.04f);
        return Math.max(14f, Math.min(maxDp, fit));
    }

    /** Deterministic pick inside a pool (quote-of-the-day per category). */
    public static int pickIndex(int hash, int poolSize) {
        if (poolSize <= 0) return 0;
        return Math.floorMod(hash, poolSize);
    }

    /** Same date hash Quotes.ofTheDay uses, exposed for category pools. */
    public static int dateHash(String dateKey) {
        int h = 0;
        if (dateKey != null) {
            for (int i = 0; i < dateKey.length(); i++) {
                h = h * 31 + dateKey.charAt(i);
            }
        }
        return h;
    }
}
