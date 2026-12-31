package com.ahmed.zenallinone;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Persistence via SharedPreferences holding JSON.
 * Notes:    [{id,title,body,pinned,edited}]
 * Tasks:    [{id,title,done,priority,created}]  priority 0=Low 1=Normal 2=High
 * Events:   {"2026-12-19":[{id,title,time}]}
 * FavQuotes:[quoteIndex,...]
 * CalcHist: ["2+2 = 4", ...] newest first
 *
 * v4 durability (notes/tasks/events/countdowns/fav_quotes/calc_history/alarms):
 *  - Every collection save is a synchronous commit(), not apply(), so a
 *    process kill right after an edit cannot lose it.
 *  - Before a non-empty value is overwritten, the previous valid non-empty
 *    JSON rotates into "<key>_bak".
 *  - On read, a corrupt / missing / blank primary — or a primary that is
 *    empty while a valid non-empty backup exists (a state a deliberate
 *    delete-all never produces, see below) — is restored from "<key>_bak"
 *    and the primary is healed in place.
 *  - Delete-all still works: saving an empty collection after a healthy
 *    read writes the empty value AND clears the backup to empty, so the
 *    deleted data cannot resurrect on the next read.
 *  - Parse-failure guard: if a read found the primary corrupt with no
 *    usable backup ("degraded"), a later save of an EMPTY collection for
 *    that key is refused, so a screen that loaded the fallback empty list
 *    cannot cement the loss by saving it back. Saving non-empty data is
 *    always allowed and clears the degraded flag. The corrupt primary is
 *    left untouched until then (forensics / manual recovery).
 * The decision logic lives in {@link Pure} (no Android / org.json calls)
 * so JVM tests can exercise it directly.
 */
public final class Store {
    private final SharedPreferences prefs;
    /** Application context, kept for widget refresh after saves. */
    private final Context appCtx;

    /** Collection keys, in backup/export order. */
    public static final String[] COLLECTION_KEYS = {
            "notes", "tasks", "events", "countdowns", "fav_quotes", "calc_history",
            "alarms"};

    /** Prefs key holding the automatic pre-import snapshot (internal JSON). */
    public static final String KEY_PRE_IMPORT = "pre_import_snapshot";

    /**
     * Keys whose last read was degraded (corrupt, no usable backup).
     * Static: screens, widgets and receivers each construct their own
     * Store, and the guard must hold across instances in this process.
     */
    private static final Set<String> degraded = new HashSet<>();

    public Store(Context c) {
        prefs = c.getSharedPreferences("zen_store", Context.MODE_PRIVATE);
        Context app = c.getApplicationContext();
        appCtx = app != null ? app : c;
        CurrencyScreen.language = language();
    }

    /** Saved UI language, "en" or "ar"; null when never chosen. */
    String language() {
        String v;
        try {
            v = prefs.getString("language", null); // getAll() copies every entry
        } catch (ClassCastException wrongType) {
            return null;
        }
        return "en".equals(v) || "ar".equals(v) ? v : null;
    }

    void setLanguage(String code) {
        prefs.edit().putString("language", code).commit();
        CurrencyScreen.language = code;
        refreshWidgets();
    }

    /** Refresh home-screen widgets; must never break a save. */
    private void refreshWidgets() {
        try {
            Widgets.refreshAll(appCtx);
        } catch (Throwable ignored) {
            // Widget refresh is best-effort; the save already committed.
        }
    }

    private static boolean isObjectKey(String key) {
        return "events".equals(key);
    }

    private static String emptyRaw(String key) {
        return isObjectKey(key) ? "{}" : "[]";
    }

    /**
     * Raw JSON for a collection, applying backup recovery + healing.
     * Never returns null; worst case the empty collection.
     */
    private String readRaw(String key) {
        String primary = prefs.getString(key, null);
        String backup = prefs.getString(key + "_bak", null);
        int decision = Pure.decide(primary, backup, isObjectKey(key));
        switch (decision) {
            case Pure.USE_PRIMARY:
                degraded.remove(key);
                return primary;
            case Pure.USE_BACKUP:
                degraded.remove(key);
                // Heal the primary so the next read is healthy again.
                prefs.edit().putString(key, backup).commit();
                return backup;
            case Pure.EMPTY_DEGRADED:
                degraded.add(key);
                return emptyRaw(key);
            case Pure.EMPTY_HEALTHY:
            default:
                degraded.remove(key);
                return emptyRaw(key);
        }
    }

    private JSONArray getArray(String key) {
        try {
            return new JSONArray(readRaw(key));
        } catch (JSONException e) {
            return new JSONArray();
        }
    }

    private JSONObject getObject(String key) {
        try {
            return new JSONObject(readRaw(key));
        } catch (JSONException e) {
            return new JSONObject();
        }
    }

    /**
     * Durable collection save: rotate previous valid non-empty JSON into
     * "<key>_bak", then commit() synchronously. Returns false only when
     * the parse-failure guard refused an empty overwrite (see class doc).
     */
    private boolean put(String key, Object json) {
        String newRaw = json.toString();
        boolean newEmpty = Pure.isEmptyCollection(newRaw, isObjectKey(key));
        if (Pure.shouldBlockEmptySave(newEmpty, degraded.contains(key))) {
            return false;
        }
        if (newEmpty) {
            // Same guard, checked against disk: an empty save that never
            // went through readRaw must not cement a corrupt primary or
            // wipe a recoverable backup. A healthy primary (full or
            // already empty) is a deliberate delete-all and proceeds.
            int onDisk = Pure.decide(prefs.getString(key, null),
                    prefs.getString(key + "_bak", null), isObjectKey(key));
            if (onDisk == Pure.USE_BACKUP || onDisk == Pure.EMPTY_DEGRADED) {
                return false;
            }
        }
        SharedPreferences.Editor ed = prefs.edit();
        if (newEmpty) {
            // Deliberate empty (delete-all / clear): clear the backup too,
            // otherwise the next read would "recover" the deleted data.
            ed.putString(key + "_bak", emptyRaw(key));
        } else {
            String old = prefs.getString(key, null);
            if (Pure.isValidNonEmpty(old, isObjectKey(key))) {
                ed.putString(key + "_bak", old);
            }
            // Old corrupt/empty: keep any existing backup untouched rather
            // than rotating garbage over a good copy.
        }
        ed.putString(key, newRaw);
        boolean ok = ed.commit();
        if (ok) degraded.remove(key);
        return ok;
    }

    public static long newId() {
        return System.currentTimeMillis() * 1000 + (long) (Math.random() * 1000);
    }

    // ---- Display name (greeting) ----
    public String displayName() {
        String n = prefs.getString("display_name", "Friend");
        return (n == null || n.trim().isEmpty()) ? "Friend" : n.trim();
    }

    public void saveDisplayName(String name) {
        prefs.edit().putString("display_name", name).apply();
    }

    static JSONObject findById(JSONArray arr, long id) {
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o != null && o.optLong("id", -1) == id) return o;
        }
        return null;
    }

    // ---- Notes ----
    public JSONArray notes() { return getArray("notes"); }
    public void saveNotes(JSONArray a) { put("notes", a);
        try { Widgets.refreshNotes(appCtx); } catch (Throwable ignored) {} }

    // ---- Tasks ----
    public JSONArray tasks() { return getArray("tasks"); }
    public void saveTasks(JSONArray a) { put("tasks", a);
        try { Widgets.refreshTasks(appCtx); } catch (Throwable ignored) {} }

    // ---- Events ----
    public JSONObject events() { return getObject("events"); }
    public void saveEvents(JSONObject o) { put("events", o); refreshWidgets(); }

    public JSONArray eventsOn(String dateKey) {
        JSONArray a = events().optJSONArray(dateKey);
        return a == null ? new JSONArray() : a;
    }

    // ---- Favorite quotes ----
    public Set<Integer> favQuotes() {
        Set<Integer> set = new HashSet<>();
        JSONArray a = getArray("fav_quotes");
        for (int i = 0; i < a.length(); i++) set.add(a.optInt(i, -1));
        set.remove(-1);
        return set;
    }

    public void saveFavQuotes(Set<Integer> set) {
        JSONArray a = new JSONArray();
        for (int i : set) a.put(i);
        put("fav_quotes", a);
    }

    // ---- Calculator history ----
    public JSONArray calcHistory() { return getArray("calc_history"); }
    public void saveCalcHistory(JSONArray a) { put("calc_history", a); }

    // ---- v2 additions ----
    // Events v2: {"2026-12-19":[{id,title,desc,startMin,endMin,allDay,reminderMin,source}]}
    //   startMin/endMin: minutes from midnight, -1 = none. reminderMin: -1 none, else minutes before.
    //   Legacy v1 events {id,title,time:"HH:mm"} are migrated by CalendarScreen on read.
    // Tasks v2 adds: dueMillis (0 = none), reminderMin (-1 none).
    // Countdowns: [{id,name,mode:"dur"|"date",durMillis,targetMillis,remainingMillis,running,endsAt}]
    public JSONArray countdowns() { return getArray("countdowns"); }
    public void saveCountdowns(JSONArray a) { put("countdowns", a); }

    // Wake-up alarms: [{id,hour,minute,label,days,on}], see Alarms.
    public JSONArray alarms() { return getArray("alarms"); }

    /** Stored text of tasks, notes and alarms, for change detection without
     *  building JSON trees. Same backup recovery as the typed getters. */
    String listsSnapshot() {
        return readRaw("tasks") + readRaw("notes") + readRaw("alarms");
    }
    public void saveAlarms(JSONArray a) { put("alarms", a);
        try { Widgets.refreshToday(appCtx); } catch (Throwable ignored) {} }

    public boolean calendarSync() { return prefs.getBoolean("calendar_sync", false); }
    public void setCalendarSync(boolean on) {
        prefs.edit().putBoolean("calendar_sync", on).apply();
    }

    public boolean getBool(String key, boolean def) { return prefs.getBoolean(key, def); }
    public void putBool(String key, boolean v) { prefs.edit().putBoolean(key, v).apply(); }
    public String getString(String key, String def) { return prefs.getString(key, def); }
    public void putString(String key, String v) { prefs.edit().putString(key, v).apply(); }
    public long getLong(String key, long def) { return prefs.getLong(key, def); }
    public void putLong(String key, long v) { prefs.edit().putLong(key, v).apply(); }

    // ---- Backup dump / restore (used by Backup + ToolsScreens) ----

    /**
     * Raw (healed) JSON per collection key, in {@link #COLLECTION_KEYS}
     * order. Reading through readRaw means a corrupt primary exports its
     * recovered backup content instead of garbage.
     */
    public Map<String, String> dumpCollections() {
        Map<String, String> out = new LinkedHashMap<>();
        for (String key : COLLECTION_KEYS) out.put(key, readRaw(key));
        return out;
    }

    /**
     * All scalar settings currently stored, typed (String / Boolean /
     * Integer / Long / Float). Known keys today: display_name, theme_mode,
     * calendar_sync, calc_degrees, default_alarm_sound. Unknown scalar keys
     * (future settings) ride along automatically; collection keys, their
     * "_bak" rotations and the pre-import snapshot are excluded, as are
     * StringSets (none are used; they have no backup representation).
     */
    public Map<String, Object> dumpSettings() {
        Map<String, Object> out = new LinkedHashMap<>();
        for (Map.Entry<String, ?> e : prefs.getAll().entrySet()) {
            String k = e.getKey();
            if (isCollectionKey(k) || k.endsWith("_bak")
                    || KEY_PRE_IMPORT.equals(k)) continue;
            Object v = e.getValue();
            if (v instanceof String || v instanceof Boolean
                    || v instanceof Integer || v instanceof Long
                    || v instanceof Float) {
                out.put(k, v);
            }
        }
        return out;
    }

    private static boolean isCollectionKey(String key) {
        for (String k : COLLECTION_KEYS) if (k.equals(key)) return true;
        return false;
    }

    /**
     * Replace collections + settings with imported values, all-or-nothing:
     * every collection is validated before anything is written, the
     * current state is snapshotted to {@link #KEY_PRE_IMPORT} first, and
     * the whole swap lands in one synchronous commit(). Collections absent
     * from {@code collections} are left unchanged; settings keys absent
     * from {@code settings} are left unchanged (an older backup must not
     * reset newer settings to defaults). Imported empty collections also
     * clear their "_bak" (deliberate replace, no resurrection); imported
     * non-empty collections rotate the replaced value into "_bak".
     * Returns false (nothing written) on any validation failure.
     */
    public boolean restoreAll(Map<String, String> collections,
                              Map<String, Object> settings) {
        // Validate everything up front.
        for (Map.Entry<String, String> e : collections.entrySet()) {
            String key = e.getKey();
            if (!isCollectionKey(key)) return false;
            Object parsed = Pure.parse(e.getValue());
            if (isObjectKey(key)) {
                if (!(parsed instanceof Map)) return false;
            } else if (!(parsed instanceof List)) {
                return false;
            }
        }
        for (Map.Entry<String, Object> e : settings.entrySet()) {
            String k = e.getKey();
            if (isCollectionKey(k) || k.endsWith("_bak")
                    || KEY_PRE_IMPORT.equals(k)) return false;
            Object v = e.getValue();
            if (!(v instanceof String || v instanceof Boolean
                    || v instanceof Number)) return false;
        }

        SharedPreferences.Editor ed = prefs.edit();
        ed.putString(KEY_PRE_IMPORT, snapshotJson());
        for (Map.Entry<String, String> e : collections.entrySet()) {
            String key = e.getKey(), raw = e.getValue();
            if (Pure.isEmptyCollection(raw, isObjectKey(key))) {
                ed.putString(key + "_bak", emptyRaw(key));
            } else {
                String old = prefs.getString(key, null);
                if (Pure.isValidNonEmpty(old, isObjectKey(key))) {
                    ed.putString(key + "_bak", old);
                }
            }
            ed.putString(key, raw);
        }
        for (Map.Entry<String, Object> e : settings.entrySet()) {
            putTyped(ed, e.getKey(), e.getValue());
        }
        // Old alarms must be cancelled while their ids are still stored.
        boolean alarmsReplaced = collections.containsKey("alarms");
        if (alarmsReplaced) Reminders.cancelAlarms(appCtx, alarms());
        boolean ok = ed.commit();
        if (alarmsReplaced) Reminders.rescheduleAlarms(appCtx);
        if (ok) {
            degraded.clear();
            CurrencyScreen.language = language(); // may come from the backup
            refreshWidgets(); // import may have replaced notes/tasks/events
        }
        return ok;
    }

    private static void putTyped(SharedPreferences.Editor ed, String k, Object v) {
        if (v instanceof String) ed.putString(k, (String) v);
        else if (v instanceof Boolean) ed.putBoolean(k, (Boolean) v);
        else if (v instanceof Float || v instanceof Double) {
            ed.putFloat(k, ((Number) v).floatValue());
        } else if (v instanceof Number) {
            // JSON numbers arrive as Pure.Num; keep integral values Long so
            // getLong() callers keep working, fractional ones Float.
            Pure.Num n = v instanceof Pure.Num ? (Pure.Num) v : null;
            if (n != null && !n.isIntegral()) {
                ed.putFloat(k, (float) n.doubleValue());
            } else {
                ed.putLong(k, ((Number) v).longValue());
            }
        }
    }

    /** Internal snapshot of current state (not the export format). */
    private String snapshotJson() {
        Map<String, Object> root = new LinkedHashMap<>();
        Map<String, Object> cols = new LinkedHashMap<>();
        for (Map.Entry<String, String> e : dumpCollections().entrySet()) {
            cols.put(e.getKey(), Pure.parse(e.getValue()));
        }
        root.put("collections", cols);
        root.put("settings", new LinkedHashMap<>(dumpSettings()));
        return Pure.write(root);
    }

    public boolean hasPreImportSnapshot() {
        return prefs.getString(KEY_PRE_IMPORT, null) != null;
    }

    /**
     * Undo the last import: restore the automatic pre-import snapshot.
     * The state being replaced becomes the new snapshot, so undo is
     * itself undoable. Returns false if there is no usable snapshot.
     */
    public boolean restorePreImportSnapshot() {
        String raw = prefs.getString(KEY_PRE_IMPORT, null);
        Object parsed = Pure.parse(raw);
        if (!(parsed instanceof Map)) return false;
        Map<?, ?> root = (Map<?, ?>) parsed;
        Map<String, String> cols = new LinkedHashMap<>();
        Object c = root.get("collections");
        if (c instanceof Map) {
            for (Map.Entry<?, ?> e : ((Map<?, ?>) c).entrySet()) {
                cols.put(String.valueOf(e.getKey()), Pure.write(e.getValue()));
            }
        }
        Map<String, Object> settings = new LinkedHashMap<>();
        Object s = root.get("settings");
        if (s instanceof Map) {
            for (Map.Entry<?, ?> e : ((Map<?, ?>) s).entrySet()) {
                settings.put(String.valueOf(e.getKey()), e.getValue());
            }
        }
        if (cols.isEmpty() && settings.isEmpty()) return false;
        return restoreAll(cols, settings);
    }

    /** Helper: remove object with given id from array, returns new array. */
    public static JSONArray removeById(JSONArray a, long id) {
        JSONArray out = new JSONArray();
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o != null && o.optLong("id", -1) != id) out.put(o);
        }
        return out;
    }

    /**
     * Pure JSON core + durability decisions. No Android / org.json calls:
     * parse() yields LinkedHashMap / ArrayList / String / Num / Boolean /
     * null, write() serializes those (plus plain Numbers) back. Numbers
     * keep their raw token so long ids survive a round-trip exactly.
     * Shared by Store (recovery decisions) and Backup (envelope).
     */
    public static final class Pure {
        private Pure() {}

        public static final int USE_PRIMARY = 0;
        public static final int USE_BACKUP = 1;
        public static final int EMPTY_HEALTHY = 2;
        public static final int EMPTY_DEGRADED = 3;

        /** A JSON number preserving its raw token. */
        public static final class Num extends Number {
            public final String raw;
            public Num(String raw) { this.raw = raw; }
            public boolean isIntegral() {
                return raw.indexOf('.') < 0 && raw.indexOf('e') < 0
                        && raw.indexOf('E') < 0;
            }
            @Override public int intValue() { return (int) longValue(); }
            @Override public long longValue() {
                try { return Long.parseLong(raw); }
                catch (NumberFormatException e) { return (long) doubleValue(); }
            }
            @Override public float floatValue() { return (float) doubleValue(); }
            @Override public double doubleValue() {
                try { return Double.parseDouble(raw); }
                catch (NumberFormatException e) { return 0; }
            }
            @Override public String toString() { return raw; }
            @Override public boolean equals(Object o) {
                return o instanceof Num && raw.equals(((Num) o).raw);
            }
            @Override public int hashCode() { return raw.hashCode(); }
        }

        // ---- Durability decisions ----

        /**
         * Which copy of a collection to trust. objectKind: events ("{}")
         * vs arrays ("[]"). A valid-but-empty primary with a valid
         * non-empty backup recovers from the backup: deliberate delete-all
         * clears the backup too, so that state means data loss, not intent.
         */
        public static int decide(String primary, String backup,
                                 boolean objectKind) {
            // Backup is parsed only when the primary can't settle it: every
            // read used to parse both copies, several times over.
            if (primary == null) {
                // Never written (fresh install) — unless a backup survived
                // a partial wipe, in which case it is the truth.
                return isValidNonEmpty(backup, objectKind) ? USE_BACKUP : EMPTY_HEALTHY;
            }
            Object p = parse(primary);
            if (objectKind ? p instanceof Map : p instanceof List) {
                boolean empty = objectKind ? ((Map<?, ?>) p).isEmpty()
                        : ((List<?>) p).isEmpty();
                if (empty && isValidNonEmpty(backup, objectKind)) {
                    return USE_BACKUP;
                }
                return USE_PRIMARY;
            }
            // Primary corrupt / blank / wrong type.
            if (isValidCollection(backup, objectKind)) return USE_BACKUP;
            return EMPTY_DEGRADED;
        }

        /**
         * Parse-failure guard: refuse to save an empty collection over a
         * key whose last read was degraded. Healthy reads (including a
         * deliberate delete-all) are never blocked.
         */
        public static boolean shouldBlockEmptySave(boolean newEmpty,
                                                   boolean lastReadDegraded) {
            return newEmpty && lastReadDegraded;
        }

        public static boolean isValidCollection(String raw, boolean objectKind) {
            Object v = parse(raw);
            return objectKind ? v instanceof Map : v instanceof List;
        }

        public static boolean isValidNonEmpty(String raw, boolean objectKind) {
            return isValidCollection(raw, objectKind)
                    && !isEmptyCollection(raw, objectKind);
        }

        /** True for a parseable empty array/object; false for garbage. */
        public static boolean isEmptyCollection(String raw, boolean objectKind) {
            Object v = parse(raw);
            if (objectKind) return v instanceof Map && ((Map<?, ?>) v).isEmpty();
            return v instanceof List && ((List<?>) v).isEmpty();
        }

        /** Element count of a raw array; entry count of a raw object; -1 if invalid. */
        public static int countTopLevel(String raw) {
            Object v = parse(raw);
            if (v instanceof List) return ((List<?>) v).size();
            if (v instanceof Map) return ((Map<?, ?>) v).size();
            return -1;
        }

        // ---- Parser ----

        private static final Object INVALID = new Object();
        private static final int MAX_DEPTH = 100;

        /** Parse JSON, or return null if invalid (also for JSON null). */
        public static Object parse(String s) {
            Object v = parseStrict(s);
            return v == INVALID ? null : v;
        }

        public static boolean isValidJson(String s) {
            return parseStrict(s) != INVALID;
        }

        private static Object parseStrict(String s) {
            if (s == null) return INVALID;
            Parser p = new Parser(s);
            Object v = p.value(0);
            if (v == INVALID) return INVALID;
            p.ws();
            return p.atEnd() ? v : INVALID;
        }

        private static final class Parser {
            private final String s;
            private int i;
            Parser(String s) { this.s = s; }
            boolean atEnd() { return i >= s.length(); }
            void ws() {
                while (i < s.length()) {
                    char c = s.charAt(i);
                    if (c == ' ' || c == '\t' || c == '\n' || c == '\r') i++;
                    else break;
                }
            }
            private boolean eat(char c) {
                ws();
                if (i < s.length() && s.charAt(i) == c) { i++; return true; }
                return false;
            }
            Object value(int depth) {
                if (depth > MAX_DEPTH) return INVALID;
                ws();
                if (atEnd()) return INVALID;
                char c = s.charAt(i);
                switch (c) {
                    case '{': return object(depth);
                    case '[': return array(depth);
                    case '"': return string();
                    case 't': return literal("true", Boolean.TRUE);
                    case 'f': return literal("false", Boolean.FALSE);
                    case 'n': return literal("null", null);
                    default:
                        return (c == '-' || (c >= '0' && c <= '9'))
                                ? number() : INVALID;
                }
            }
            private Object literal(String word, Object v) {
                if (s.startsWith(word, i)) { i += word.length(); return v; }
                return INVALID;
            }
            private Object object(int depth) {
                i++; // {
                Map<String, Object> map = new LinkedHashMap<>();
                if (eat('}')) return map;
                while (true) {
                    ws();
                    if (atEnd() || s.charAt(i) != '"') return INVALID;
                    Object k = string();
                    if (k == INVALID || !eat(':')) return INVALID;
                    Object v = value(depth + 1);
                    if (v == INVALID) return INVALID;
                    map.put((String) k, v);
                    if (eat('}')) return map;
                    if (!eat(',')) return INVALID;
                }
            }
            private Object array(int depth) {
                i++; // [
                List<Object> list = new ArrayList<>();
                if (eat(']')) return list;
                while (true) {
                    Object v = value(depth + 1);
                    if (v == INVALID) return INVALID;
                    list.add(v);
                    if (eat(']')) return list;
                    if (!eat(',')) return INVALID;
                }
            }
            private Object string() {
                i++; // opening quote
                StringBuilder sb = new StringBuilder();
                while (i < s.length()) {
                    char c = s.charAt(i++);
                    if (c == '"') return sb.toString();
                    if (c < 0x20) return INVALID;
                    if (c != '\\') { sb.append(c); continue; }
                    if (i >= s.length()) return INVALID;
                    char e = s.charAt(i++);
                    switch (e) {
                        case '"': sb.append('"'); break;
                        case '\\': sb.append('\\'); break;
                        case '/': sb.append('/'); break;
                        case 'b': sb.append('\b'); break;
                        case 'f': sb.append('\f'); break;
                        case 'n': sb.append('\n'); break;
                        case 'r': sb.append('\r'); break;
                        case 't': sb.append('\t'); break;
                        case 'u': {
                            if (i + 4 > s.length()) return INVALID;
                            int code = 0;
                            for (int j = 0; j < 4; j++) {
                                int d = Character.digit(s.charAt(i++), 16);
                                if (d < 0) return INVALID;
                                code = code * 16 + d;
                            }
                            sb.append((char) code);
                            break;
                        }
                        default: return INVALID;
                    }
                }
                return INVALID; // unterminated
            }
            private Object number() {
                int start = i;
                if (i < s.length() && s.charAt(i) == '-') i++;
                if (i >= s.length()) return INVALID;
                if (s.charAt(i) == '0') {
                    i++;
                } else if (s.charAt(i) >= '1' && s.charAt(i) <= '9') {
                    while (i < s.length() && Character.isDigit(s.charAt(i))) i++;
                } else {
                    return INVALID;
                }
                if (i < s.length() && s.charAt(i) == '.') {
                    i++;
                    if (i >= s.length() || !Character.isDigit(s.charAt(i))) {
                        return INVALID;
                    }
                    while (i < s.length() && Character.isDigit(s.charAt(i))) i++;
                }
                if (i < s.length() && (s.charAt(i) == 'e' || s.charAt(i) == 'E')) {
                    i++;
                    if (i < s.length() && (s.charAt(i) == '+' || s.charAt(i) == '-')) i++;
                    if (i >= s.length() || !Character.isDigit(s.charAt(i))) {
                        return INVALID;
                    }
                    while (i < s.length() && Character.isDigit(s.charAt(i))) i++;
                }
                return new Num(s.substring(start, i));
            }
        }

        // ---- Writer ----

        /** Serialize parse() output (or plain Maps/Lists/Strings/Numbers). */
        public static String write(Object v) {
            StringBuilder sb = new StringBuilder();
            writeInto(sb, v);
            return sb.toString();
        }

        private static void writeInto(StringBuilder sb, Object v) {
            if (v == null) {
                sb.append("null");
            } else if (v instanceof String) {
                writeString(sb, (String) v);
            } else if (v instanceof Boolean || v instanceof Num) {
                sb.append(v.toString());
            } else if (v instanceof Number) {
                double d = ((Number) v).doubleValue();
                if (v instanceof Float || v instanceof Double) {
                    // Avoid "1.0" noise for integral floats (theme etc. are
                    // strings, but unknown future float settings ride along).
                    if (d == Math.rint(d) && Math.abs(d) < 1e15) {
                        sb.append(Long.toString((long) d));
                    } else {
                        sb.append(Double.toString(d));
                    }
                } else {
                    sb.append(Long.toString(((Number) v).longValue()));
                }
            } else if (v instanceof Map) {
                sb.append('{');
                boolean first = true;
                for (Map.Entry<?, ?> e : ((Map<?, ?>) v).entrySet()) {
                    if (!first) sb.append(',');
                    first = false;
                    writeString(sb, String.valueOf(e.getKey()));
                    sb.append(':');
                    writeInto(sb, e.getValue());
                }
                sb.append('}');
            } else if (v instanceof List) {
                sb.append('[');
                boolean first = true;
                for (Object e : (List<?>) v) {
                    if (!first) sb.append(',');
                    first = false;
                    writeInto(sb, e);
                }
                sb.append(']');
            } else {
                writeString(sb, String.valueOf(v));
            }
        }

        private static void writeString(StringBuilder sb, String s) {
            sb.append('"');
            for (int i = 0; i < s.length(); i++) {
                char c = s.charAt(i);
                switch (c) {
                    case '"': sb.append("\\\""); break;
                    case '\\': sb.append("\\\\"); break;
                    case '\b': sb.append("\\b"); break;
                    case '\f': sb.append("\\f"); break;
                    case '\n': sb.append("\\n"); break;
                    case '\r': sb.append("\\r"); break;
                    case '\t': sb.append("\\t"); break;
                    default:
                        if (c < 0x20) {
                            sb.append(String.format("\\u%04x", (int) c));
                        } else {
                            sb.append(c);
                        }
                }
            }
            sb.append('"');
        }
    }
}
