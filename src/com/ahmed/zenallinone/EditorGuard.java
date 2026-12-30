package com.ahmed.zenallinone;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.widget.Toast;

/**
 * Safety net for the widget's editor. A failure sends the user to the
 * app's list and shows what went wrong, so it can be reported.
 */
final class EditorGuard {
    private EditorGuard() {}

    private static final String PREFS = "orbit_editor_crash";
    private static final String KEY = "last";

    private static Thread.UncaughtExceptionHandler previous;
    private static boolean watching;

    /** While the editor is open, note down any crash before it ends the app. */
    static void watch(Context c) {
        if (watching) return;
        final Context app = c.getApplicationContext();
        previous = Thread.getDefaultUncaughtExceptionHandler();
        watching = true;
        Thread.setDefaultUncaughtExceptionHandler((thread, error) -> {
            try {
                app.getSharedPreferences(PREFS, 0).edit()
                        .putString(KEY, describe(error)).commit();
            } catch (Throwable ignored) {
                // Recording must not hide the original crash.
            }
            if (previous != null) previous.uncaughtException(thread, error);
        });
    }

    static void unwatch() {
        if (!watching) return;
        Thread.setDefaultUncaughtExceptionHandler(previous);
        watching = false;
    }

    /** The recorded crash, returned once; null when there is none. */
    static String takeCrash(Context c) {
        String last = c.getSharedPreferences(PREFS, 0).getString(KEY, null);
        if (last != null) c.getSharedPreferences(PREFS, 0).edit().remove(KEY).commit();
        return last;
    }

    /** Exception type and the first line of Orbit code in the trace. */
    static String describe(Throwable e) {
        Throwable root = e;
        while (root.getCause() != null && root.getCause() != root) root = root.getCause();
        String where = "";
        for (StackTraceElement f : root.getStackTrace()) {
            if (f.getClassName().startsWith("com.ahmed.")) {
                where = " at " + f.getFileName() + ":" + f.getLineNumber();
                break;
            }
        }
        return root.getClass().getSimpleName() + where;
    }

    static void openApp(Activity a, boolean task, String error) {
        Toast.makeText(a, SettingsScreen.t("Editor failed: ", "تعذّر فتح المحرر: ")
                + error, Toast.LENGTH_LONG).show();
        a.startActivity(new Intent(a, MainActivity.class)
                .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                        | Intent.FLAG_ACTIVITY_CLEAR_TOP
                        | Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra("tab", task ? "tasks" : "notes"));
    }
}
