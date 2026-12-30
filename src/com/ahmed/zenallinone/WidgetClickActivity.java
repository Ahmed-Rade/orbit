package com.ahmed.zenallinone;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;

/**
 * Invisible hop for taps inside the widget's list. A list has a single
 * PendingIntent template, so this one target either opens the editor or
 * completes the task, then finishes at once.
 */
public class WidgetClickActivity extends Activity {
    private static final String EXTRA_ITEM_TASK = "task";
    private static final String EXTRA_ITEM_ID = "id";
    private static final String EXTRA_COMPLETE = "complete";

    static Intent fillIn(boolean task, long id, boolean complete) {
        return new Intent().putExtra(EXTRA_ITEM_TASK, task)
                .putExtra(EXTRA_ITEM_ID, id)
                .putExtra(EXTRA_COMPLETE, complete);
    }

    private static final String EXTRA_TAB = "open_tab";

    /** A row that just opens a screen (calendar event, quote). */
    static Intent openTab(String tab) {
        return new Intent().putExtra(EXTRA_TAB, tab);
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        Intent i = getIntent();
        long id = i.getLongExtra(EXTRA_ITEM_ID, -1);
        String tab = i.getStringExtra(EXTRA_TAB);
        if (tab != null) {
            startActivity(new Intent(this, MainActivity.class)
                    .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                            | Intent.FLAG_ACTIVITY_CLEAR_TOP
                            | Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    .putExtra("tab", tab));
        }
        if (id >= 0) {
            if (i.getBooleanExtra(EXTRA_COMPLETE, false)) {
                sendBroadcast(new Intent(this, Widgets.CompleteTaskReceiver.class)
                        .setAction(Widgets.ACTION_COMPLETE_TASK)
                        .putExtra(Widgets.EXTRA_TASK_ID, id));
            } else {
                boolean task = i.getBooleanExtra(EXTRA_ITEM_TASK, false);
                try {
                    startActivity(Widgets.editorIntent(this, task, id));
                } catch (RuntimeException e) {
                    EditorGuard.openApp(this, task, EditorGuard.describe(e));
                }
            }
        }
        finish();
    }
}
