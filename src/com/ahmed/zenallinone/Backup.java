package com.ahmed.zenallinone;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Orbit backup file format (export / import), pure string-in/string-out
 * on top of {@link Store.Pure} — no Android or org.json calls, so the
 * whole round-trip is JVM-testable. ToolsScreens owns the document
 * picker + stream IO; Store owns dump/restore of the live prefs.
 *
 * Format v1:
 *   {"app":"Orbit","version":1,"exportedAt":"2026-12-20T08:30:00+0400",
 *    "data":{"notes":[...],"tasks":[...],"events":{...},
 *            "countdowns":[...],"fav_quotes":[...],"calc_history":[...],
 *            "alarms":[...],
 *            "settings":{"display_name":"...","theme_mode":"0",
 *                        "calendar_sync":false,"calc_degrees":true,
 *                        "default_alarm_sound":"...", ...future scalars}}}
 *
 * This is also the migration bridge for a future package rename / store
 * listing: export from the old package, import into the new one.
 * Import replaces (after a confirm showing counts); Store.restoreAll
 * snapshots the pre-import state so an import can be undone.
 */
public final class Backup {
    private Backup() {}

    public static final String APP = "Orbit";
    public static final int VERSION = 1;

    /** Suggested export filename, e.g. orbit-backup-20261220.json. */
    public static String suggestedName(int year, int month1to12, int day) {
        return String.format("orbit-backup-%04d%02d%02d.json",
                year, month1to12, day);
    }

    /**
     * Build the export envelope. {@code collections} maps Store collection
     * keys to raw JSON (from Store.dumpCollections); {@code settings} is
     * Store.dumpSettings. Invalid raw JSON is replaced with the empty
     * collection rather than producing an unimportable file.
     */
    public static String buildEnvelope(String exportedAtIso,
                                       Map<String, String> collections,
                                       Map<String, Object> settings) {
        Map<String, Object> data = new LinkedHashMap<>();
        for (String key : Store.COLLECTION_KEYS) {
            Object v = Store.Pure.parse(collections.get(key));
            boolean objectKind = "events".equals(key);
            if (objectKind ? !(v instanceof Map) : !(v instanceof List)) {
                v = Store.Pure.parse(objectKind ? "{}" : "[]");
            }
            data.put(key, v);
        }
        data.put("settings", new LinkedHashMap<>(settings));
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("app", APP);
        root.put("version", VERSION);
        root.put("exportedAt", exportedAtIso == null ? "" : exportedAtIso);
        root.put("data", data);
        return Store.Pure.write(root);
    }

    /** Counts + metadata shown in the import confirm dialog. */
    public static final class Summary {
        public String exportedAt = "";
        /** Per collection key; -1 = not present in the file (kept as-is). */
        public final Map<String, Integer> counts = new LinkedHashMap<>();
        public int settingsCount = 0;

        /** Human lines for the confirm dialog, e.g. "Notes: 12". */
        public String describe() {
            StringBuilder sb = new StringBuilder();
            if (!exportedAt.isEmpty()) {
                sb.append("Exported: ").append(exportedAt).append('\n');
            }
            line(sb, "Notes", "notes");
            line(sb, "Tasks", "tasks");
            line(sb, "Calendar events", "events");
            line(sb, "Countdowns", "countdowns");
            line(sb, "Alarms", "alarms");
            line(sb, "Favorite quotes", "fav_quotes");
            line(sb, "Calculator history", "calc_history");
            sb.append("Settings: ").append(settingsCount);
            return sb.toString();
        }

        private void line(StringBuilder sb, String label, String key) {
            Integer n = counts.get(key);
            sb.append(label).append(": ");
            if (n == null || n < 0) sb.append("not in file (kept)");
            else sb.append(n.intValue());
            sb.append('\n');
        }
    }

    /** Result of {@link #parse(String)}; error != null means reject. */
    public static final class Parsed {
        public String error;
        public Summary summary;
        /** Collection key -> raw JSON, only keys present in the file. */
        public final Map<String, String> collections = new LinkedHashMap<>();
        public final Map<String, Object> settings = new LinkedHashMap<>();
    }

    /**
     * Validate a backup file's text. Rejects: not JSON, wrong app,
     * missing/newer version, missing data object, a collection of the
     * wrong type or with wrongly-typed elements, non-scalar settings.
     * Collections absent from the file are simply not replaced.
     */
    public static Parsed parse(String text) {
        Parsed out = new Parsed();
        if (text == null || text.trim().isEmpty()) {
            out.error = "The file is empty.";
            return out;
        }
        Object rootObj = Store.Pure.parse(text);
        if (!(rootObj instanceof Map)) {
            out.error = "That file isn't an Orbit backup (not valid JSON).";
            return out;
        }
        Map<?, ?> root = (Map<?, ?>) rootObj;
        if (!APP.equals(root.get("app"))) {
            out.error = "That file isn't an Orbit backup.";
            return out;
        }
        Object ver = root.get("version");
        if (!(ver instanceof Number)) {
            out.error = "Backup is missing its version — can't import it.";
            return out;
        }
        int version = ((Number) ver).intValue();
        if (version > VERSION) {
            out.error = "This backup was made by a newer Orbit (version "
                    + version + "). Update Orbit first.";
            return out;
        }
        if (version < 1) {
            out.error = "Backup version " + version + " isn't supported.";
            return out;
        }
        Object dataObj = root.get("data");
        if (!(dataObj instanceof Map)) {
            out.error = "Backup has no data section — can't import it.";
            return out;
        }
        Map<?, ?> data = (Map<?, ?>) dataObj;

        Summary summary = new Summary();
        Object exportedAt = root.get("exportedAt");
        if (exportedAt instanceof String) {
            summary.exportedAt = (String) exportedAt;
        } else if (exportedAt instanceof Number) {
            summary.exportedAt = exportedAt.toString();
        }

        for (String key : Store.COLLECTION_KEYS) {
            if (!data.containsKey(key)) {
                summary.counts.put(key, -1);
                continue;
            }
            Object v = data.get(key);
            String err = validateCollection(key, v);
            if (err != null) {
                out.error = err;
                return out;
            }
            summary.counts.put(key, countCollection(key, v));
            out.collections.put(key, Store.Pure.write(v));
        }

        Object settingsObj = data.get("settings");
        if (settingsObj != null) {
            if (!(settingsObj instanceof Map)) {
                out.error = "Backup settings are corrupt — can't import it.";
                return out;
            }
            for (Map.Entry<?, ?> e : ((Map<?, ?>) settingsObj).entrySet()) {
                String k = String.valueOf(e.getKey());
                Object v = e.getValue();
                // Reserved keys and wrongly-typed known settings would
                // crash typed prefs reads later; reject the file here.
                if (isReservedSettingKey(k) || !knownSettingTypeOk(k, v)
                        || !(v instanceof String || v instanceof Boolean
                        || v instanceof Number)) {
                    out.error = "Backup setting \"" + k
                            + "\" is corrupt — can't import it.";
                    return out;
                }
                out.settings.put(k, v);
            }
        }
        summary.settingsCount = out.settings.size();
        out.summary = summary;
        return out;
    }

    private static boolean isReservedSettingKey(String k) {
        if (k.endsWith("_bak") || Store.KEY_PRE_IMPORT.equals(k)) return true;
        for (String c : Store.COLLECTION_KEYS) if (c.equals(k)) return true;
        return false;
    }

    /** Known settings must keep the type their readers expect. */
    private static boolean knownSettingTypeOk(String k, Object v) {
        switch (k) {
            case "display_name":
            case "theme_mode":
            case "time_format":
            case "default_alarm_sound":
            case "default_vibration":
            case "default_vibration_pattern":
            case "widget_bg_style":
            case "today_layout_v1":
                return v instanceof String;
            case "calendar_sync":
            case "calc_degrees":
            case "tour_seen":
            case "sounds_on":
                return v instanceof Boolean;
            default:
                return true; // unknown/future scalar rides along
        }
    }

    /** Null if OK, else a user-facing rejection reason. */
    private static String validateCollection(String key, Object v) {
        if ("events".equals(key)) {
            if (!(v instanceof Map)) return corrupt(key);
            for (Object day : ((Map<?, ?>) v).values()) {
                if (!(day instanceof List)) return corrupt(key);
                for (Object ev : (List<?>) day) {
                    if (!(ev instanceof Map)) return corrupt(key);
                }
            }
            return null;
        }
        if (!(v instanceof List)) return corrupt(key);
        for (Object item : (List<?>) v) {
            boolean ok;
            if ("fav_quotes".equals(key)) ok = item instanceof Number;
            else if ("calc_history".equals(key)) ok = item instanceof String;
            else ok = item instanceof Map; // notes / tasks / countdowns / alarms
            if (!ok) return corrupt(key);
        }
        return null;
    }

    private static String corrupt(String key) {
        return "Backup section \"" + key + "\" is corrupt — can't import it.";
    }

    private static int countCollection(String key, Object v) {
        if ("events".equals(key)) {
            int n = 0;
            for (Object day : ((Map<?, ?>) v).values()) {
                if (day instanceof List) n += ((List<?>) day).size();
            }
            return n;
        }
        return ((List<?>) v).size();
    }
}
