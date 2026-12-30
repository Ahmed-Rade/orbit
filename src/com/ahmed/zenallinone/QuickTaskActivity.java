package com.ahmed.zenallinone;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Home-screen editor for one note or task: the app's own glass dialog over
 * a transparent activity, so surface, scrim and motion match the app.
 * Only Save and Delete write.
 */
public class QuickTaskActivity extends Activity {
    private Store store;
    private boolean task, saved, deleting;
    private long id;

    // Stored values, and the draft being edited.
    private String oldTitle = "", oldBody = "";
    private boolean oldDone, oldPinned;
    private int oldPriority = 1;
    private long oldDue;
    private boolean done, pinned;
    private int priority = 1;
    private long due;

    private EditText title, body;
    private LinearLayout priorityHolder, dueHolder;
    private Dialog dialog;

    private static String t(String en, String ar) { return SettingsScreen.t(en, ar); }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        task = getIntent().getBooleanExtra("task", false);
        id = getIntent().getLongExtra("id", -1);
        try {
            // A crash after onCreate cannot be caught here: it is recorded,
            // and the next tap on an item opens the app instead.
            String last = id < 0 ? null : EditorGuard.takeCrash(this);
            if (last != null) {
                EditorGuard.openApp(this, task, last);
                finish();
                return;
            }
            EditorGuard.watch(this);
            open(state);
        } catch (RuntimeException e) {
            EditorGuard.openApp(this, task, EditorGuard.describe(e));
            finish();
        }
    }

    @Override
    protected void onDestroy() {
        EditorGuard.unwatch();
        super.onDestroy();
    }

    private void open(Bundle state) {
        store = new Store(this); // also loads the language
        Theme.apply(this);       // palette, including the in-app override
        SoundFx.init(this);
        JSONObject old = id < 0 ? null
                : Store.findById(task ? store.tasks() : store.notes(), id);
        if (id >= 0 && old == null) {
            gone();
            finish();
            return;
        }
        if (old != null) {
            oldTitle = old.optString("title", "");
            oldBody = old.optString("body", "");
            oldDone = old.optBoolean("done");
            oldPinned = old.optBoolean("pinned");
            oldPriority = Math.max(0, Math.min(2, old.optInt("priority", 1)));
            oldDue = old.optLong("dueMillis", 0);
        }
        done = oldDone;
        pinned = oldPinned;
        priority = oldPriority;
        due = oldDue;
        String name = oldTitle, text = oldBody;
        if (state != null) {
            name = state.getString("title", name);
            text = state.getString("body", text);
            done = state.getBoolean("done", done);
            pinned = state.getBoolean("pinned", pinned);
            priority = state.getInt("priority", priority);
            due = state.getLong("due", due);
        }
        show(name, text);
    }

    private void show(String name, String text) {
        LinearLayout root = Ui.column(this);
        root.addView(Ui.text(this, heading(), 20, Ui.TEXT, true));
        root.addView(Ui.spacer(this, 16));

        LinearLayout fields = Ui.column(this);
        title = Ui.input(this, t("Title", "العنوان"), false);
        title.setText(name);
        title.setSelection(title.length());
        fields.addView(title, Ui.matchWrap());
        if (task) {
            title.setImeOptions(EditorInfo.IME_ACTION_DONE);
            title.setOnEditorActionListener((v, action, event) -> {
                if (action != EditorInfo.IME_ACTION_DONE) return false;
                save();
                return true;
            });
            fields.addView(Ui.spacer(this, 14));
            dueHolder = Ui.column(this);
            fields.addView(dueHolder, Ui.matchWrap());
            bindDue();
            fields.addView(Ui.sectionLabel(this, t("Priority", "الأولوية")));
            priorityHolder = Ui.column(this);
            fields.addView(priorityHolder, Ui.matchWrap());
            bindPriority();
            if (id >= 0) {
                fields.addView(Ui.spacer(this, 14));
                fields.addView(toggle(done, t("Completed", "منجزة"),
                        t("Mark done", "تحديد كمنجزة"), () -> {
                            done = !done;
                            bindDue(); // done tasks are not overdue
                            return done;
                        }));
                fields.addView(Ui.spacer(this, 14));
                Button delete = Ui.button(this, t("Delete task", "حذف المهمة"), false);
                delete.setTextColor(Ui.RED);
                delete.setOnClickListener(v -> confirmDelete());
                fields.addView(delete, Ui.matchWrap());
            }
        } else {
            fields.addView(Ui.spacer(this, 10));
            body = Ui.input(this, t("Note", "الملاحظة"), true);
            body.setMinLines(4);
            body.setText(text);
            fields.addView(body, Ui.matchWrap());
            fields.addView(Ui.spacer(this, 14));
            fields.addView(toggle(pinned, t("Pinned", "مثبّتة"),
                    t("Pin", "تثبيت"), () -> pinned = !pinned));
        }

        // Fields scroll; Cancel and Save stay put above the keyboard.
        ScrollView scroll = new ScrollView(this);
        scroll.addView(fields);
        LinearLayout.LayoutParams slp = Ui.matchWrap();
        slp.weight = 1f;
        root.addView(scroll, slp);

        LinearLayout bar = Ui.row(this);
        bar.setPadding(0, Ui.dp(this, 16), 0, 0);
        Button cancel = Ui.button(this, t("Cancel", "إلغاء"), false);
        cancel.setOnClickListener(v -> dialog.cancel());
        LinearLayout.LayoutParams clp = Ui.weight(1f);
        clp.setMarginEnd(Ui.dp(this, 10));
        bar.addView(cancel, clp);
        Button save = Ui.button(this, t("Save", "حفظ"), true);
        SoundFx.quiet(save);
        save.setOnClickListener(v -> save());
        bar.addView(save, Ui.weight(1f));
        root.addView(bar, Ui.matchWrap());

        dialog = GlassDialog.custom(this, root);
        dialog.setOnDismissListener(d -> {
            // Back, outside tap or Cancel: say plainly that nothing was kept.
            if (!saved && changed()) toast(t("Changes discarded", "لم تُحفظ التغييرات"));
            finish();
            overridePendingTransition(0, 0);
        });
        if (!dialog.isShowing()) { // never strand an invisible activity
            finish();
            return;
        }
        Window w = dialog.getWindow();
        if (w != null) {
            w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                    | (id < 0 ? WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE
                            : WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN));
        }
        if (id < 0) title.requestFocus();
    }

    private String heading() {
        if (task) return id < 0 ? t("New task", "مهمة جديدة") : t("Edit task", "تعديل المهمة");
        return id < 0 ? t("New note", "ملاحظة جديدة") : t("Edit note", "تعديل الملاحظة");
    }

    /** An app chip that flips one flag, repainted in place. */
    private Button toggle(boolean on, String onLabel, String offLabel,
                          java.util.function.BooleanSupplier flip) {
        Button chip = Ui.chip(this, on ? onLabel : offLabel, on);
        chip.setOnClickListener(v -> {
            boolean now = flip.getAsBoolean();
            chip.setText(now ? onLabel : offLabel);
            Ui.styleChip(chip, now);
            Motion.tick(v);
        });
        return chip;
    }

    private void bindPriority() {
        priorityHolder.removeAllViews();
        priorityHolder.addView(TasksScreen.prioritySelector(this, null, priority, p -> {
            priority = p;
            bindPriority();
        }));
    }

    private void bindDue() {
        dueHolder.removeAllViews();
        boolean overdue = due > 0 && !done && due < System.currentTimeMillis();
        dueHolder.addView(TasksScreen.dueControl(this, due, overdue, due > 0, () -> {
            InputMethodManager imm = (InputMethodManager)
                    getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) imm.hideSoftInputFromWindow(title.getWindowToken(), 0);
            DateTimePicker.show(this, due, ms -> {
                due = ms;
                bindDue();
            });
        }, () -> {
            due = 0;
            bindDue();
        }));
    }

    private void confirmDelete() {
        GlassDialog.confirm(this, t("Delete task?", "حذف المهمة؟"),
                t("\"" + oldTitle + "\" will be removed.", "ستُحذف «" + oldTitle + "»."),
                () -> {
                    if (deleting) return;
                    deleting = true;
                    Reminders.cancelTask(this, id);
                    store.saveTasks(Store.removeById(store.tasks(), id));
                    saved = true;
                    dialog.dismiss();
                });
    }

    private boolean changed() {
        if (title == null) return false;
        if (!title.getText().toString().equals(oldTitle)) return true;
        if (task) return done != oldDone || priority != oldPriority || due != oldDue;
        return pinned != oldPinned || !body.getText().toString().equals(oldBody);
    }

    private void save() {
        if (saved) return; // a second tap during the exit must not add twice
        if (id >= 0 && !changed()) { dialog.dismiss(); return; }
        String name = title.getText().toString().trim();
        String text = task ? "" : body.getText().toString().trim();
        if (name.isEmpty() && !task) {
            String first = text.split("\\n")[0].trim();
            name = first.length() > 48 ? first.substring(0, 48) + "…" : first;
        }
        if (name.isEmpty()) {
            title.setError(t("Write something first", "اكتب شيئًا أولًا"));
            title.requestFocus();
            return;
        }
        // Re-read and write only what changed here, so a newer edit made
        // elsewhere to another field survives.
        JSONArray arr = task ? store.tasks() : store.notes();
        JSONObject o = id < 0 ? null : Store.findById(arr, id);
        if (id >= 0 && o == null) { // deleted elsewhere: do not bring it back
            saved = true;
            gone();
            dialog.dismiss();
            return;
        }
        try {
            boolean add = o == null;
            if (add) {
                o = new JSONObject();
                o.put("id", Store.newId());
                if (task) {
                    o.put("done", false).put("priority", 1).put("dueMillis", 0)
                            .put("reminderMin", -1)
                            .put("created", System.currentTimeMillis());
                } else {
                    o.put("pinned", false);
                }
                arr.put(o);
            }
            boolean renamed = !title.getText().toString().equals(oldTitle);
            if (task) {
                if (add || renamed) o.put("title", name);
                if (done != oldDone) o.put("done", done);
                if (priority != oldPriority) o.put("priority", priority);
                if (due != oldDue) {
                    o.put("dueMillis", due);
                    if (due <= 0) o.put("reminderMin", -1);
                }
                store.saveTasks(arr);
                Reminders.scheduleTask(this, o); // cancels when done or no reminder
            } else {
                // A pin-only change keeps the note's "edited" time.
                boolean rewritten = !body.getText().toString().equals(oldBody);
                if (add || renamed || rewritten) {
                    o.put("title", name).put("edited", System.currentTimeMillis());
                    if (add || rewritten) o.put("body", text);
                }
                if (pinned != oldPinned) o.put("pinned", pinned);
                store.saveNotes(arr);
            }
            saved = true;
            SoundFx.play(task && done && !oldDone ? SoundLogic.DONE : SoundLogic.SAVE);
            dialog.dismiss();
        } catch (JSONException e) {
            title.setError(t("Could not save", "تعذّر الحفظ"));
        }
    }

    private void gone() {
        toast(t("That item is gone", "لم يعد هذا العنصر موجودًا"));
        Widgets.refreshAll(this);
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        if (title == null) return;
        out.putString("title", title.getText().toString());
        if (body != null) out.putString("body", body.getText().toString());
        out.putBoolean("done", done);
        out.putBoolean("pinned", pinned);
        out.putInt("priority", priority);
        out.putLong("due", due);
    }
}
