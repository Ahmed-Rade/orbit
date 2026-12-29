package com.ahmed.zenallinone;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONObject;

/** Unsaved editor input, kept only across process death. Not backed up. */
final class Drafts {
    private Drafts() {}

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("orbit_drafts", Context.MODE_PRIVATE);
    }

    static void put(Context c, String key, JSONObject value) {
        prefs(c).edit().putString(key, value.toString()).commit();
    }

    /** Returns and removes the draft, or null. */
    static JSONObject take(Context c, String key) {
        String raw = prefs(c).getString(key, null);
        if (raw == null) return null;
        remove(c, key);
        try { return new JSONObject(raw); } catch (Exception e) { return null; }
    }

    static void remove(Context c, String key) {
        prefs(c).edit().remove(key).apply();
    }
}
