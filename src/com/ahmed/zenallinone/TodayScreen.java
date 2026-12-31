// Orbit · Ahmed Radi
package com.ahmed.zenallinone;

import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.RelativeSizeSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Today: greeting, live clock, quote of the day, summaries,
 * quick actions — V4.4: every section is an editable tile.
 *
 * Edit mode (V4.4.1 control strip per tile; long-press any tile or
 * Tools -> Customize Today): tiles lift with a glass outline,
 * drag to reorder with live spring reflow, x hides a tile into
 * the hidden tray (tap to add back), gear opens per-tile
 * options, one-tap reset restores defaults. Layout persists
 * via TodayLayoutLogic as a scalar pref, so backup carries it.
 * While editing, tab-swipe is disabled (MainActivity checks
 * isEditing()) and Back exits edit mode (consumeBack()).
 */
public final class TodayScreen {
    private TodayScreen() {}

    private static int quoteOverride = -1;

    private static String tileLabel(String id) {
        if (CurrencyScreen.arabic()) {
            switch (id) {
                case TodayLayoutLogic.BRAND: return "الشعار";
                case TodayLayoutLogic.GREETING: return "التحية";
                case TodayLayoutLogic.CLOCK: return "الساعة";
                case TodayLayoutLogic.QUOTE: return "اقتباس اليوم";
                case TodayLayoutLogic.TASKS: return "المهام";
                case TodayLayoutLogic.EVENTS: return "الأحداث";
                case TodayLayoutLogic.NOTES: return "الملاحظات";
                case TodayLayoutLogic.QUICK: return "إجراءات سريعة";
                case TodayLayoutLogic.CURRENCY: return "العملات";
                case TodayLayoutLogic.WEATHER: return "الطقس";
                default: break;
            }
        }
        return TodayLayoutLogic.label(id);
    }

    private static String quickName(String id) {
        if (CurrencyScreen.arabic()) {
            switch (id) {
                case "note": return "ملاحظة جديدة";
                case "task": return "المهام";
                case "calc": return "الآلة الحاسبة";
                case "clock": return "الساعة";
                default: break;
            }
        }
        return TodayLayoutLogic.quickLabel(id);
    }

    // ---- Static hooks for MainActivity / Tools ----
    private static boolean editingFlag = false;
    private static Runnable exitAction = null;
    private static boolean editRequested = false;

    public static boolean isEditing() { return editingFlag; }

    /** Back press while editing exits edit mode instead of leaving. */
    public static boolean consumeBack() {
        if (editingFlag && exitAction != null) {
            exitAction.run();
            return true;
        }
        return false;
    }

    /** Tools -> Customize Today: enter edit mode on next Today build. */
    public static void requestEdit() { editRequested = true; }

    public static Runnable build(final MainActivity a, LinearLayout root) {
        root.setLayoutDirection(Ui.dir());
        final Session s = new Session(a, root);
        s.layout = TodayLayoutLogic.parse(
                a.store.getString(TodayLayoutLogic.PREF_KEY, null));
        s.rebuildTiles(true);
        // Register shell hooks only for the real Today page, not a
        // swipe-preview build (preview builds while another tab is
        // current; editing disables swipe, so they never overlap).
        final boolean real = "today".equals(a.currentTab());
        if (real) {
            exitAction = s.exitRunnable;
            if (editRequested) {
                editRequested = false;
                root.post(s::enterEdit);
            }
        }
        final Handler handler = new Handler(Looper.getMainLooper());
        final Runnable tick = new Runnable() {
            public void run() {
                TextView tv = s.clockTv;
                if (tv == null || tv.length() == 0 || !tv.isAttachedToWindow()
                        || tv.getWindowVisibility() == View.VISIBLE) {
                    s.tickClock();
                }
                handler.postDelayed(this, 1000);
            }
        };
        handler.post(tick);
        return () -> {
            handler.removeCallbacks(tick);
            s.cancelAutoScroll();
            if (exitAction == s.exitRunnable) {
                exitAction = null;
                editingFlag = false;
            }
        };
    }

    // ================= Session =================

    private static final class Session {
        final MainActivity a;
        final LinearLayout root;
        final Handler handler = new Handler(Looper.getMainLooper());
        TodayLayoutLogic.Layout layout;
        boolean editing = false;
        final Map<String, LinearLayout> wrappers = new LinkedHashMap<>();
        TextView clockTv;
        TextView clockCaption;
        View undoBar;
        Runnable undoDismiss;
        boolean editHintShown = false;

        final Runnable exitRunnable = this::exitEdit;

        Session(MainActivity a, LinearLayout root) {
            this.a = a;
            this.root = root;
        }

        void persist() {
            a.store.putString(TodayLayoutLogic.PREF_KEY, layout.encode());
        }

        void tickClock() {
            if (clockTv == null) return;
            Calendar now = Calendar.getInstance();
            String text = Ui.ampm(TodayLayoutLogic.formatClock(
                    now.get(Calendar.HOUR_OF_DAY), now.get(Calendar.MINUTE),
                    now.get(Calendar.SECOND),
                    TimeFmt.is24(a),
                    layout.optBool(TodayLayoutLogic.OPT_CLOCK_SEC, true)));
            // AM/PM as a smaller suffix so 12h+seconds stays
            // grand without overflowing (V4.4.2: was "12:42:53 …").
            if (text.endsWith(" AM") || text.endsWith(" PM")
                    || text.endsWith(" ص") || text.endsWith(" م")) {
                SpannableString span = new SpannableString(text);
                span.setSpan(new RelativeSizeSpan(0.45f),
                        text.lastIndexOf(' ') + 1, text.length(),
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                if (!android.text.TextUtils.equals(clockTv.getText(), text)) clockTv.setText(span);
            } else {
                TimerScreen.setIfChanged(clockTv, text);
            }
            fitClock(text);
            if (clockCaption != null
                    && layout.optBool(TodayLayoutLogic.OPT_CLOCK_DATE, false)) {
                TimerScreen.setIfChanged(clockCaption, Ui.prettyDate(now));
            }
        }

        /**
         * Size the clock to its measured tile width (pure fit
         * math in TodayLayoutLogic). Replaces autosize, whose
         * 20sp floor ellipsized 12h+seconds at large font.
         */
        void fitClock(String text) {
            if (clockTv == null) return;
            float density = a.getResources()
                    .getDisplayMetrics().density;
            float availDp = clockTv.getWidth() > 0 && density > 0
                    ? clockTv.getWidth() / density
                    : Math.max(160f, Ui.widthDp(a) - 150f);
            float maxDp = 44f * Ui.fontScale(a);
            float sizeDp = TodayLayoutLogic.clockFitDp(
                    text, availDp, maxDp);
            float curDp = density > 0
                    ? clockTv.getTextSize() / density : 0f;
            if (Math.abs(curDp - sizeDp) > 0.5f) {
                clockTv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, sizeDp);
            }
        }

        /** Header pen (normal + edit): edit the motto. */
        void editMottoDialog() {
            GlassDialog.input(a, SettingsScreen.t("Your motto", "شعارك"),
                    SettingsScreen.t("Empty hides it", "اتركه فارغًا لإخفائه"), layout.motto(), SettingsScreen.t("Save", "حفظ"), text -> {
                        layout.setMotto(text);
                        persist();
                        rebuildTiles(false);
                        a.toast(layout.motto().isEmpty()
                                ? SettingsScreen.t("Motto hidden", "تم إخفاء الشعار") : SettingsScreen.t("Motto updated", "تم تحديث الشعار"));
                    });
        }

        /** Greeting pen (normal + edit): edit the name, stay put. */
        void editNameDialog() {
            GlassDialog.input(a, SettingsScreen.t("What should Orbit call you?", "بماذا تريد أن يناديك Orbit؟"),
                    SettingsScreen.t("Your name", "اسمك"), a.store.displayName(), SettingsScreen.t("Save", "حفظ"), text -> {
                        String name = text == null ? "" : text.trim();
                        if (name.length() > 24) {
                            name = name.substring(0, 24).trim();
                        }
                        if (name.isEmpty()) {
                            a.toast(SettingsScreen.t("Name can't be empty \u2014 kept \""
                                    + a.store.displayName() + "\"",
                                    "لا يمكن ترك الاسم فارغًا، لذا بقي «" + a.store.displayName() + "»"));
                            return;
                        }
                        a.store.saveDisplayName(name);
                        a.toast(SettingsScreen.t("Nice to meet you, ", "سعدت بلقائك، ") + name);
                        rebuildTiles(false);
                    });
        }

        // ---- Build / rebuild ----

        /**
         * Rebuild the tile list in place from the layout model.
         * Used on entry, edit-mode toggle, hide/restore/reset and
         * option changes. Scroll position is preserved.
         */
        void rebuildTiles(boolean stagger) {
            final ScrollView sv = scrollParent();
            final int scrollY = sv == null ? 0 : sv.getScrollY();
            dismissUndo(false);
            root.removeAllViews();
            wrappers.clear();
            clockTv = null;
            clockCaption = null;
            if (editing) root.addView(editBar());
            if (layout.allHidden()) {
                root.addView(emptyCard());
            } else {
                for (String id : layout.order) {
                    LinearLayout w = wrapTile(id, buildTile(id));
                    wrappers.put(id, w);
                    root.addView(w);
                    Tour.mark(w, "today." + id);
                }
            }
            if (editing && !layout.hidden.isEmpty()) root.addView(hiddenTray());
            tickClock();
            if (stagger) Ui.stagger(root);
            if (sv != null && scrollY > 0) {
                root.post(() -> sv.scrollTo(0, scrollY));
            }
        }

        ScrollView scrollParent() {
            View p = (View) root.getParent();
            while (p != null && !(p instanceof ScrollView)) {
                p = p.getParent() instanceof View ? (View) p.getParent() : null;
            }
            return (ScrollView) p;
        }

        /**
         * Wrap a tile. V4.4.1 edit architecture (the owner's V4.4
         * screenshot: floating transparent badges overlapped
         * content/each other, outline sliced through text, drags
         * landed on the gear): in edit mode the wrapper is a
         * padded outline box containing a control strip
         * [grip][label][gear][x] ABOVE the tile content, so no
         * control ever covers content and click routing is
         * unambiguous — only the grip drags, only gear opens
         * options, only x hides, content taps do nothing (clicks
         * disabled recursively; scrolling still works).
         */
        LinearLayout wrapTile(final String id, View tile) {
            LinearLayout w = Ui.column(a);
            w.setClipChildren(false);
            w.setClipToPadding(false);
            LinearLayout.LayoutParams lp = Ui.matchWrap();
            lp.bottomMargin = Ui.dp(a, 14);
            w.setLayoutParams(lp);
            // Inner card margins are owned by the wrapper now.
            if (tile.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
                ViewGroup.MarginLayoutParams m =
                        (ViewGroup.MarginLayoutParams) tile.getLayoutParams();
                m.topMargin = 0;
                m.bottomMargin = 0;
                m.leftMargin = 0;
                m.rightMargin = 0;
            }
            tile.setLayoutParams(Ui.matchWrap());
            if (!editing) {
                // Long-press anywhere on the tile enters edit mode.
                tile.setOnLongClickListener(v -> {
                    Motion.tick(v);
                    enterEdit();
                    return true;
                });
                w.addView(tile);
                return w;
            }
            // Outline box with real inner padding: the stroke can
            // never slice through text (V4.4 overlay did).
            GradientDrawable od = new GradientDrawable();
            od.setColor(Ui.DARK ? 0x14FFFFFF : 0x66FFFFFF);
            od.setCornerRadius(Ui.dp(a, 24));
            od.setStroke(Math.max(1, Ui.dp(a, 1)),
                    Color.argb(150, Color.red(Ui.TEAL),
                            Color.green(Ui.TEAL), Color.blue(Ui.TEAL)));
            w.setBackground(od);
            int pad = Ui.dp(a, TodayLayoutLogic.STRIP_PAD_DP);
            w.setPadding(pad, pad, pad, pad);
            w.addView(editStrip(id, w));
            disableClicks(tile);
            // V4.4.2: the header/greeting pens stay ALIVE in edit
            // mode (the owner tapped them, nothing happened). Every
            // other visible control is inert but answers with a
            // pulse + one hint per edit session — nothing visible
            // is silently dead.
            enableEditAlive(tile);
            tile.setOnLongClickListener(null);
            tile.setLongClickable(false);
            tile.setClickable(true);
            tile.setFocusable(false);
            tile.setOnClickListener(v -> editBodyTap(w));
            LinearLayout.LayoutParams tlp = Ui.matchWrap();
            tlp.topMargin = Ui.dp(a, TodayLayoutLogic.STRIP_GAP_DP);
            tile.setLayoutParams(tlp);
            w.addView(tile);
            return w;
        }

        /** [grip][tile label][gear][x] — the only edit controls. */
        LinearLayout editStrip(final String id, final LinearLayout w) {
            LinearLayout strip = Ui.row(a);
            strip.setLayoutParams(Ui.matchWrap());
            // Grip: the ONLY drag source.
            LinearLayout grip = Ui.column(a);
            grip.setGravity(Gravity.CENTER);
            grip.setBackground(Ui.glassTint(a, 999, Ui.TEAL));
            grip.addView(Icons.make(a, "grip", Ui.TEAL, 20));
            LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(
                    Ui.dp(a, TodayLayoutLogic.STRIP_GRIP_W_DP),
                    Ui.dp(a, TodayLayoutLogic.STRIP_BTN_DP));
            grip.setLayoutParams(glp);
            grip.setContentDescription(SettingsScreen.t("Drag to reorder ", "اسحب لإعادة ترتيب ")
                    + tileLabel(id));
            grip.setOnTouchListener(new DragListener(id, w));
            strip.addView(grip);
            TextView label = Ui.text(a, tileLabel(id),
                    13, Ui.MUTED, true);
            Ui.singleLine(label);
            label.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams llp = Ui.weight(1f);
            llp.setMarginStart(Ui.dp(a, 10));
            llp.setMarginEnd(Ui.dp(a, TodayLayoutLogic.STRIP_GAP_DP));
            label.setLayoutParams(llp);
            strip.addView(label);
            strip.addView(stripButton("settings", Ui.TEAL, Ui.ON_ACCENT,
                    SettingsScreen.t("Options for ", "خيارات ") + tileLabel(id),
                    v -> openOptions(id)));
            View x = stripButton("x", Theme.DANGER, Theme.ON_DANGER,
                    SettingsScreen.t("Hide ", "إخفاء ") + tileLabel(id),
                    v -> hideTile(id, w));
            LinearLayout.LayoutParams xlp = (LinearLayout.LayoutParams)
                    x.getLayoutParams();
            xlp.setMarginStart(Ui.dp(a, TodayLayoutLogic.STRIP_GAP_DP));
            strip.addView(x);
            return strip;
        }

        /** Solid, clearly-visible strip button (never transparent). */
        View stripButton(String icon, int fill, int iconColor,
                         String desc, View.OnClickListener onClick) {
            LinearLayout circle = Ui.column(a);
            circle.setGravity(Gravity.CENTER);
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(Color.argb(235, Color.red(fill),
                    Color.green(fill), Color.blue(fill)));
            bg.setCornerRadius(Ui.dp(a, 999));
            circle.setBackground(bg);
            circle.setElevation(Ui.dp(a, 3));
            circle.addView(Icons.make(a, icon, iconColor,
                    TodayLayoutLogic.STRIP_BTN_ICON_DP));
            circle.setLayoutParams(new LinearLayout.LayoutParams(
                    Ui.dp(a, TodayLayoutLogic.STRIP_BTN_DP),
                    Ui.dp(a, TodayLayoutLogic.STRIP_BTN_DP)));
            circle.setClickable(true);
            circle.setContentDescription(desc);
            circle.setOnClickListener(onClick);
            Ui.pressFeedback(circle);
            return circle;
        }

        /** Tag for controls that must work inside edit mode. */
        static final String EDIT_ALIVE = "editAlive";

        /** Re-enable tagged pens after disableClicks. */
        void enableEditAlive(View v) {
            if (EDIT_ALIVE.equals(v.getTag())) {
                v.setClickable(true);
                v.setFocusable(false);
            }
            if (v instanceof ViewGroup) {
                ViewGroup g = (ViewGroup) v;
                for (int i = 0; i < g.getChildCount(); i++) {
                    enableEditAlive(g.getChildAt(i));
                }
            }
        }

        /** Body tap in edit mode: pulse + hint once per session. */
        void editBodyTap(LinearLayout w) {
            Motion.tick(w);
            Motion.pop(w, 0.992f);
            if (!editHintShown) {
                editHintShown = true;
                a.toast(SettingsScreen.t("Use the grip to drag, gear for options", "استخدم المقبض للسحب، ورمز الترس للخيارات"));
            }
        }

        /** Edit mode: tile content is inert (scroll still works). */
        void disableClicks(View v) {
            v.setClickable(false);
            v.setLongClickable(false);
            v.setFocusable(false);
            if (v instanceof ViewGroup) {
                ViewGroup g = (ViewGroup) v;
                for (int i = 0; i < g.getChildCount(); i++) {
                    disableClicks(g.getChildAt(i));
                }
            }
        }

        // ---- Edit mode ----

        void enterEdit() {
            if (editing) return;
            editing = true;
            editingFlag = true;
            editHintShown = false;
            Motion.tick(root);
            rebuildTiles(false);
        }

        void exitEdit() {
            if (!editing) return;
            editing = false;
            editingFlag = false;
            rebuildTiles(false);
        }

        LinearLayout editBar() {
            LinearLayout bar = Ui.card(a);
            bar.setBackground(Ui.glassTint(a, 22, Ui.TEAL));
            bar.setPadding(Ui.dp(a, 16), Ui.dp(a, 14),
                    Ui.dp(a, 16), Ui.dp(a, 14));
            LinearLayout.LayoutParams lp = Ui.matchWrap();
            lp.bottomMargin = Ui.dp(a, 14);
            bar.setLayoutParams(lp);
            TextView title = Ui.text(a, SettingsScreen.t("Editing Today", "تعديل «اليوم»"), 16, Ui.TEXT, true);
            Ui.singleLine(title);
            bar.addView(title);
            TextView hint = Ui.text(a,
                    SettingsScreen.t("Drag the grip to reorder · gear for options · × hides", "اسحب المقبض لإعادة الترتيب · الترس للخيارات · × للإخفاء"),
                    13, Ui.MUTED, false);
            hint.setPadding(0, Ui.dp(a, 2), 0, Ui.dp(a, 10));
            bar.addView(hint);
            LinearLayout row = Ui.wrapRow(a);
            Button reset = Ui.noMargins(Ui.chip(a, SettingsScreen.t("Reset to defaults", "استعادة الافتراضي"), false));
            reset.setOnClickListener(v -> confirmReset());
            row.addView(reset);
            Button done = Ui.noMargins(Ui.chip(a, SettingsScreen.t("Done", "تم"), true));
            done.setOnClickListener(v -> exitEdit());
            row.addView(done);
            bar.addView(row);
            return bar;
        }

        LinearLayout hiddenTray() {
            LinearLayout tray = Ui.column(a);
            LinearLayout.LayoutParams lp = Ui.matchWrap();
            lp.topMargin = Ui.dp(a, 4);
            lp.bottomMargin = Ui.dp(a, 14);
            tray.setLayoutParams(lp);
            TextView label = Ui.sectionLabel(a, SettingsScreen.t("Hidden tiles — tap to add back", "البطاقات المخفية — اضغط لإعادتها"));
            LinearLayout.LayoutParams llp = Ui.matchWrap();
            llp.topMargin = 0;
            llp.bottomMargin = Ui.dp(a, 10);
            label.setLayoutParams(llp);
            tray.addView(label);
            LinearLayout chips = Ui.wrapRow(a);
            for (final String id : new ArrayList<>(layout.hidden)) {
                Button chip = Ui.noMargins(Ui.chip(a,
                        "+ " + tileLabel(id), false));
                chip.setOnClickListener(v -> restoreTile(id));
                chips.addView(chip);
            }
            tray.addView(chips);
            return tray;
        }

        LinearLayout emptyCard() {
            LinearLayout card = Ui.card(a);
            card.setBackground(Ui.glassTint(a, 22, Ui.VIOLET));
            LinearLayout.LayoutParams lp = Ui.matchWrap();
            lp.bottomMargin = Ui.dp(a, 14);
            card.setLayoutParams(lp);
            TextView t = Ui.text(a, SettingsScreen.t("Your Today is empty", "صفحة «اليوم» فارغة"), 18, Ui.TEXT, true);
            card.addView(t);
            TextView sub = Ui.text(a,
                    SettingsScreen.t("Every tile is hidden. Bring some back, or reset "
                            + "to the defaults.", "كل البطاقات مخفية. أعد بعضها أو استعد الإعدادات الافتراضية."), 14, Ui.MUTED, false);
            sub.setPadding(0, Ui.dp(a, 6), 0, Ui.dp(a, 14));
            card.addView(sub);
            LinearLayout row = Ui.wrapRow(a);
            if (!editing) {
                Button edit = Ui.noMargins(Ui.chip(a, SettingsScreen.t("Edit Today", "تعديل «اليوم»"), true));
                edit.setOnClickListener(v -> enterEdit());
                row.addView(edit);
            }
            Button reset = Ui.noMargins(Ui.chip(a, SettingsScreen.t("Reset to defaults", "استعادة الافتراضي"), false));
            reset.setOnClickListener(v -> confirmReset());
            row.addView(reset);
            card.addView(row);
            return card;
        }

        // ---- Mutations ----

        void hideTile(final String id, final LinearLayout w) {
            final String prev = layout.encode();
            final boolean[] committed = {false};
            final Runnable commit = () -> {
                if (committed[0]) return;
                committed[0] = true;
                if (layout.hide(id)) {
                    persist();
                    rebuildTiles(false);
                    showUndo(prev, SettingsScreen.t(TodayLayoutLogic.label(id) + " hidden", "تم إخفاء «" + tileLabel(id) + "»"));
                }
            };
            Motion.to(w, 0f, Float.NaN, Float.NaN, 0.94f,
                    MotionLogic.SNAPPY, 0L, commit);
            // Belt and braces: hiding must never depend on an
            // animation end-action surviving (V4.4 felt dead).
            handler.postDelayed(commit, 400);
        }

        void restoreTile(String id) {
            if (!layout.restore(id)) return;
            persist();
            rebuildTiles(false);
            LinearLayout w = wrappers.get(id);
            if (w != null) {
                Motion.pop(w, 0.94f);
                // Bring the restored tile into view.
                final ScrollView sv = scrollParent();
                if (sv != null) {
                    root.post(() -> sv.smoothScrollTo(0,
                            Math.max(0, w.getTop() - Ui.dp(a, 24))));
                }
            }
        }

        void confirmReset() {
            a.confirm(SettingsScreen.t("Reset Today?", "إعادة ضبط «اليوم»؟"),
                    SettingsScreen.t("Tile order, hidden tiles and tile options go back "
                            + "to the defaults.", "سيعود ترتيب البطاقات والبطاقات المخفية وخياراتها إلى الإعدادات الافتراضية."),
                    SettingsScreen.t("Reset", "إعادة الضبط"), () -> {
                        String prev = layout.encode();
                        layout = TodayLayoutLogic.defaults();
                        quoteOverride = -1;
                        persist();
                        rebuildTiles(false);
                        showUndo(prev, SettingsScreen.t("Today reset to defaults", "تمت استعادة الإعدادات الافتراضية لصفحة «اليوم»"));
                    });
        }

        // ---- Undo banner ----

        void showUndo(final String prevEncoded, String msg) {
            dismissUndo(false);
            LinearLayout bar = Ui.card(a);
            bar.setBackground(Ui.glassTint(a, 18, Ui.AMBER));
            bar.setPadding(Ui.dp(a, 16), Ui.dp(a, 12),
                    Ui.dp(a, 16), Ui.dp(a, 12));
            LinearLayout.LayoutParams lp = Ui.matchWrap();
            lp.bottomMargin = Ui.dp(a, 14);
            bar.setLayoutParams(lp);
            LinearLayout row = Ui.row(a);
            TextView t = Ui.text(a, msg, 14, Ui.TEXT, true);
            row.addView(t, Ui.weight(1f));
            Button undo = Ui.noMargins(Ui.chip(a, SettingsScreen.t("Undo", "تراجع"), true));
            undo.setOnClickListener(v -> {
                layout = TodayLayoutLogic.parse(prevEncoded);
                persist();
                rebuildTiles(false);
            });
            row.addView(undo);
            bar.addView(row);
            undoBar = bar;
            int idx = editing ? 1 : 0;
            root.addView(bar, Math.min(idx, root.getChildCount()));
            bar.setAlpha(0f);
            bar.setTranslationY(-Ui.dp(a, 8));
            Motion.to(bar, 1f, Float.NaN, 0f, Float.NaN, MotionLogic.SNAPPY);
            undoDismiss = () -> dismissUndo(true);
            handler.postDelayed(undoDismiss, 6000);
        }

        void dismissUndo(boolean animate) {
            if (undoDismiss != null) {
                handler.removeCallbacks(undoDismiss);
                undoDismiss = null;
            }
            final View bar = undoBar;
            undoBar = null;
            if (bar == null) return;
            if (animate && bar.getParent() == root) {
                Motion.to(bar, 0f, Float.NaN, -Ui.dp(a, 8), Float.NaN,
                        MotionLogic.SNAPPY, 0L, () -> root.removeView(bar));
            } else {
                root.removeView(bar);
            }
        }

        // ---- Drag to reorder ----

        /**
         * Drag state for one gesture. The dragged wrapper follows
         * the finger via translationY; when its visual center
         * crosses a neighbour's center the layout model + child
         * order update live and the other tiles FLIP-spring to
         * their new slots. Tops are computed arithmetically from
         * measured heights + margins (stable during a drag), so
         * no layout-pass timing can corrupt the math.
         */
        /**
         * V4.4.1 grip drag. ROOT-CAUSE FIX vs V4.4: the dragged
         * wrapper is NEVER removed/re-added mid-gesture (detaching
         * the touched view cancels the touch stream — the tile
         * fell out of the finger). Child order stays fixed during
         * the gesture; neighbours FLIP by translationY to their
         * target slots, the model order updates live, and the
         * real child order is committed once on drop via rebuild.
         */
        private final class DragListener implements View.OnTouchListener {
            private final String id;
            private final LinearLayout w;
            private float downRawY;
            private float lastRawY;
            private boolean dragging = false;
            private boolean dropped = false;
            private final int slop = ViewConfiguration.get(a)
                    .getScaledTouchSlop();
            // Geometry frozen at drag start (child order fixed).
            private Map<String, Integer> origTops;
            private Map<String, Integer> heights;
            private int baseTop;
            private int gapPx;
            private List<String> startOrder;

            DragListener(String id, LinearLayout w) {
                this.id = id;
                this.w = w;
            }

            @Override
            public boolean onTouch(View v, MotionEvent ev) {
                switch (ev.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        downRawY = ev.getRawY();
                        lastRawY = downRawY;
                        dragging = false;
                        dropped = false;
                        // Grip owns the gesture: no ancestor may
                        // intercept (scroll / tab-swipe already off
                        // while editing, this is belt and braces).
                        ViewParentShim.disallow(v);
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        lastRawY = ev.getRawY();
                        float dy = lastRawY - downRawY;
                        if (!dragging && Math.abs(dy) > slop) {
                            beginDrag();
                        }
                        if (dragging) {
                            w.setTranslationY(dy + scrollCompensation);
                            maybeReorder();
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        if (dragging) drop();
                        ViewParentShim.allow(v);
                        return true;
                    default:
                        return true;
                }
            }

            private void beginDrag() {
                dragging = true;
                origTops = computeTops();
                heights = new LinkedHashMap<>();
                for (Map.Entry<String, LinearLayout> e
                        : wrappers.entrySet()) {
                    heights.put(e.getKey(), e.getValue().getHeight());
                }
                baseTop = Integer.MAX_VALUE;
                for (int t : origTops.values()) baseTop = Math.min(baseTop, t);
                if (baseTop == Integer.MAX_VALUE) baseTop = 0;
                gapPx = Ui.dp(a, 14);
                startOrder = new ArrayList<>(layout.order);
                Motion.cancel(w);
                Motion.tick(w);
                w.setTranslationZ(Ui.dp(a, 12));
                w.setElevation(Ui.dp(a, 12));
                w.setScaleX(1.015f);
                w.setScaleY(1.015f);
                w.setAlpha(0.97f);
                startAutoScroll(this);
            }

            /** Live reorder: model + neighbour translations only. */
            void maybeReorder() {
                if (origTops == null || !origTops.containsKey(id)) return;
                int center = origTops.get(id)
                        + Math.round(w.getTranslationY())
                        + w.getHeight() / 2;
                List<String> others = new ArrayList<>();
                List<Integer> centers = new ArrayList<>();
                for (String oid : startOrder) {
                    if (oid.equals(id)) continue;
                    Integer ot = origTops.get(oid);
                    Integer oh = heights.get(oid);
                    if (ot == null || oh == null) continue;
                    others.add(oid);
                    centers.add(ot + oh / 2);
                }
                int[] cArr = new int[centers.size()];
                for (int i = 0; i < cArr.length; i++) cArr[i] = centers.get(i);
                int insert = TodayLayoutLogic.insertIndex(cArr, center);
                List<String> target = new ArrayList<>(others);
                target.add(Math.min(insert, target.size()), id);
                if (target.equals(layout.order)) return;
                layout.order.clear();
                layout.order.addAll(target);
                // FLIP neighbours to their target slots.
                int[] hs = new int[target.size()];
                for (int i = 0; i < target.size(); i++) {
                    Integer h = heights.get(target.get(i));
                    hs[i] = h == null ? 0 : h;
                }
                int[] tops = TodayLayoutLogic.slotTops(hs, gapPx, baseTop);
                for (int i = 0; i < target.size(); i++) {
                    String oid = target.get(i);
                    if (oid.equals(id)) continue;
                    LinearLayout ow = wrappers.get(oid);
                    Integer ot = origTops.get(oid);
                    if (ow == null || ot == null) continue;
                    Motion.to(ow, Float.NaN, Float.NaN,
                            (float) (tops[i] - ot), Float.NaN,
                            MotionLogic.SNAPPY);
                }
            }

            /** Drop: settle into the slot, then commit child order. */
            private void drop() {
                if (dropped) return;
                dropped = true;
                dragging = false;
                cancelAutoScroll();
                persist();
                Motion.tick(w);
                // Target slot offset relative to the fixed child top.
                float settleTy = 0f;
                if (origTops != null && origTops.containsKey(id)) {
                    int[] hs = new int[layout.order.size()];
                    for (int i = 0; i < layout.order.size(); i++) {
                        Integer h = heights.get(layout.order.get(i));
                        hs[i] = h == null ? 0 : h;
                    }
                    int[] tops = TodayLayoutLogic.slotTops(
                            hs, gapPx, baseTop);
                    int idx = layout.order.indexOf(id);
                    if (idx >= 0 && idx < tops.length) {
                        settleTy = tops[idx] - origTops.get(id);
                    }
                }
                final boolean[] committed = {false};
                final Runnable commit = () -> {
                    if (committed[0]) return;
                    committed[0] = true;
                    rebuildTiles(false);
                };
                Motion.to(w, 1f, Float.NaN, settleTy, 1f,
                        MotionLogic.SNAPPY, 0L, commit);
                handler.postDelayed(commit, 450);
            }
        }

        /** Ancestor intercept lock helpers for the grip drag. */
        private static final class ViewParentShim {
            static void disallow(View v) { set(v, true); }
            static void allow(View v) { set(v, false); }
            private static void set(View v, boolean disallow) {
                android.view.ViewParent p = v.getParent();
                while (p != null) {
                    p.requestDisallowInterceptTouchEvent(disallow);
                    p = p.getParent();
                }
            }
        }

        /** Extra translation from auto-scroll under a held finger. */
        private float scrollCompensation = 0f;
        private DragListener activeDrag;
        private Runnable autoScrollStep;

        private void startAutoScroll(final DragListener drag) {
            cancelAutoScroll();
            activeDrag = drag;
            scrollCompensation = 0f;
            autoScrollStep = new Runnable() {
                public void run() {
                    if (activeDrag != drag || !drag.dragging) return;
                    ScrollView sv = scrollParent();
                    if (sv != null) {
                        int[] loc = new int[2];
                        sv.getLocationOnScreen(loc);
                        int edge = Ui.dp(a, 72);
                        int step = 0;
                        if (drag.lastRawY < loc[1] + edge) {
                            step = -Ui.dp(a, 10);
                        } else if (drag.lastRawY
                                > loc[1] + sv.getHeight() - edge) {
                            step = Ui.dp(a, 10);
                        }
                        if (step != 0) {
                            int before = sv.getScrollY();
                            sv.scrollBy(0, step);
                            int delta = sv.getScrollY() - before;
                            if (delta != 0) {
                                scrollCompensation += delta;
                                drag.w.setTranslationY(
                                        drag.lastRawY - drag.downRawY
                                                + scrollCompensation);
                                drag.maybeReorder();
                            }
                        }
                    }
                    handler.postDelayed(this, 16);
                }
            };
            handler.postDelayed(autoScrollStep, 16);
        }

        void cancelAutoScroll() {
            if (autoScrollStep != null) {
                handler.removeCallbacks(autoScrollStep);
                autoScrollStep = null;
            }
            activeDrag = null;
            scrollCompensation = 0f;
        }

        /**
         * Arithmetic tops (root coordinates) for every tile
         * wrapper, from measured heights + margins in current
         * child order. Matches LinearLayout's own placement.
         */
        Map<String, Integer> computeTops() {
            Map<String, Integer> tops = new LinkedHashMap<>();
            int y = root.getPaddingTop();
            for (int i = 0; i < root.getChildCount(); i++) {
                View child = root.getChildAt(i);
                ViewGroup.LayoutParams lp = child.getLayoutParams();
                int topM = 0, botM = 0;
                if (lp instanceof ViewGroup.MarginLayoutParams) {
                    topM = ((ViewGroup.MarginLayoutParams) lp).topMargin;
                    botM = ((ViewGroup.MarginLayoutParams) lp).bottomMargin;
                }
                int top = y + topM;
                for (Map.Entry<String, LinearLayout> e : wrappers.entrySet()) {
                    if (e.getValue() == child) tops.put(e.getKey(), top);
                }
                y = top + child.getHeight() + botM;
            }
            return tops;
        }

        // ---- Tiles ----

        View buildTile(String id) {
            switch (id) {
                case TodayLayoutLogic.BRAND: return brandTile();
                case TodayLayoutLogic.GREETING: return greetingTile();
                case TodayLayoutLogic.CLOCK: return clockTile();
                case TodayLayoutLogic.QUOTE: return quoteCard();
                case TodayLayoutLogic.TASKS: return tasksCard();
                case TodayLayoutLogic.EVENTS: return eventsCard();
                case TodayLayoutLogic.NOTES: return notesCard();
                case TodayLayoutLogic.QUICK: return quickTile();
                case TodayLayoutLogic.CURRENCY:
                    return CurrencyScreen.todayCard(a);
                case TodayLayoutLogic.WEATHER:
                    return WeatherScreen.todayCard(a);
                default: return Ui.spacer(a, 1);
            }
        }

        LinearLayout brandTile() {
            LinearLayout brand = Ui.row(a);
            brand.setLayoutParams(Ui.matchWrap());
            View brandIcon = Icons.make(a, "orbit", Ui.TEAL, 18);
            brand.addView(brandIcon);
            Motion.spin(brandIcon);
            TextView brandTv = Ui.sectionLabel(a, layout.headerText());
            brandTv.setPadding(Ui.dp(a, 8), 0, 0, 0);
            LinearLayout.LayoutParams blp = Ui.weight(1f);
            blp.topMargin = 0;
            blp.bottomMargin = 0;
            brandTv.setLayoutParams(blp);
            Ui.singleLine(brandTv);
            brandTv.setEllipsize(null); // motto never truncates
            brandTv.setLetterSpacing(0.08f);
            Ui.tileTitle(brandTv, 12);
            // Autosize floor low enough to always fit one line
            // beside the pencil at the owner's font size (V4.4.1).
            brandTv.setAutoSizeTextTypeUniformWithConfiguration(
                    7, Math.max(9, Math.round(
                            12 * Ui.fontScale(a))), 1,
                    TypedValue.COMPLEX_UNIT_DIP);
            brand.addView(brandTv);
            // Pen edits the motto (normal + edit mode, V4.4.2);
            // long-press / Tools -> Customize Today enters edit.
            LinearLayout pencil = Ui.column(a);
            pencil.setGravity(Gravity.CENTER);
            pencil.setBackground(Ui.glassTint(a, 999, Ui.TEAL));
            pencil.addView(Icons.make(a, "edit", Ui.TEAL, 15));
            LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                    Ui.dp(a, 36), Ui.dp(a, 36));
            plp.setMarginStart(Ui.dp(a, 10));
            pencil.setLayoutParams(plp);
            pencil.setClickable(true);
            pencil.setTag(EDIT_ALIVE);
            pencil.setContentDescription(SettingsScreen.t("Edit motto", "تعديل الشعار"));
            pencil.setOnClickListener(v -> editMottoDialog());
            Ui.pressFeedback(pencil);
            brand.addView(pencil);
            return brand;
        }

        LinearLayout greetingTile() {
            Calendar now = Calendar.getInstance();
            int hour = now.get(Calendar.HOUR_OF_DAY);
            String greeting = hour < 5 ? SettingsScreen.t("Still up", "ما زلت مستيقظًا")
                    : hour < 12 ? SettingsScreen.t("Morning", "صباح الخير")
                    : hour < 17 ? SettingsScreen.t("Afternoon", "نهارك سعيد")
                    : hour < 22 ? SettingsScreen.t("Evening", "مساء الخير")
                    : SettingsScreen.t("Night", "ليلة سعيدة");
            LinearLayout col = Ui.column(a);
            col.setLayoutParams(Ui.matchWrap());
            LinearLayout greetRow = Ui.row(a);
            greetRow.setClipChildren(false);
            greetRow.setClipToPadding(false);
            greetRow.setPadding(0, Ui.dp(a, 2), 0, Ui.dp(a, 2));
            TextView greetTitle = Ui.title(a,
                    greeting + SettingsScreen.t(", ", "، ") + a.store.displayName());
            LinearLayout.LayoutParams gtp = Ui.weight(1f);
            gtp.topMargin = 0;
            gtp.bottomMargin = 0;
            greetTitle.setLayoutParams(gtp);
            greetRow.addView(greetTitle);
            LinearLayout editCircle = Ui.column(a);
            editCircle.setGravity(Gravity.CENTER);
            editCircle.setClipChildren(false);
            editCircle.setBackground(Ui.glassTint(a, 999, Ui.TEAL));
            View pen = Icons.make(a, "edit", Ui.TEAL, 16);
            LinearLayout.LayoutParams penLp = Ui.lp(Ui.dp(a, 16), Ui.dp(a, 16));
            penLp.gravity = Gravity.CENTER_HORIZONTAL;
            pen.setLayoutParams(penLp);
            editCircle.addView(pen);
            LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(
                    Ui.dp(a, 40), Ui.dp(a, 40));
            elp.setMarginStart(Ui.dp(a, 10));
            elp.gravity = Gravity.CENTER_VERTICAL;
            editCircle.setLayoutParams(elp);
            greetRow.addView(editCircle);
            greetRow.setClickable(true);
            greetRow.setTag(EDIT_ALIVE);
            greetRow.setContentDescription(SettingsScreen.t("Edit your name", "تعديل اسمك"));
            greetRow.setOnClickListener(v -> {
                Motion.playIcons(editCircle);
                editNameDialog();
            });
            Ui.pressFeedback(greetRow);
            col.addView(greetRow);
            if (layout.optBool(TodayLayoutLogic.OPT_GREET_SUB, true)) {
                TextView sub = Ui.subtitle(a, subline(now, hour)
                        + "\n" + Ui.prettyDate(now));
                LinearLayout.LayoutParams slp = Ui.matchWrap();
                slp.bottomMargin = 0;
                sub.setLayoutParams(slp);
                col.addView(sub);
            }
            return col;
        }

        LinearLayout clockTile() {
            LinearLayout clockCard = Ui.card(a);
            clockCard.setBackground(Ui.glassTint(a, 22, Ui.TEAL));
            LinearLayout clockRow = Ui.row(a);
            clockTv = Ui.text(a, "--:--:--", 44, Ui.TEXT, true);
            Ui.singleLine(clockTv);
            clockTv.setFontFeatureSettings("tnum"); // no width jump per tick
            clockTv.setEllipsize(null); // fitClock sizes it, never "…"
            clockTv.addOnLayoutChangeListener(
                    (v, l, t, r, b, ol, ot, orr, ob) -> {
                        if (r - l != orr - ol) {
                            fitClock(clockTv.getText().toString());
                        }
                    });
            clockRow.addView(clockTv, Ui.weight(1f));
            clockRow.addView(Icons.make(a, "clock", Ui.TEAL, 30));
            clockCard.addView(clockRow);
            clockCaption = Ui.text(a,
                    layout.optBool(TodayLayoutLogic.OPT_CLOCK_DATE, false)
                            ? Ui.prettyDate(Calendar.getInstance())
                            : SettingsScreen.t("Right now, on this device", "الآن، على هذا الجهاز"),
                    13, Ui.MUTED, false);
            clockCard.addView(clockCaption);
            return clockCard;
        }

        LinearLayout quoteCard() {
            final String cat = layout.quoteCat();
            final List<Integer> pool = Quotes.indicesFor(cat);
            int dayIndex;
            if ("All".equals(cat)) {
                dayIndex = Quotes.ofTheDay(MainActivity.todayKey());
            } else if (pool.isEmpty()) {
                dayIndex = Quotes.ofTheDay(MainActivity.todayKey());
            } else {
                dayIndex = pool.get(TodayLayoutLogic.pickIndex(
                        TodayLayoutLogic.dateHash(MainActivity.todayKey()),
                        pool.size()));
            }
            final int[] qIndex = {quoteOverride >= 0
                    && pool.contains(quoteOverride) ? quoteOverride : dayIndex};
            LinearLayout card = Ui.card(a);
            card.setBackground(Ui.glassTint(a, 22, Ui.VIOLET));
            card.setClipChildren(false);

            LinearLayout head = Ui.wrapRow(a);
            if (head instanceof Ui.FlowRow) ((Ui.FlowRow) head).setGapsDp(8, 6);
            head.addView(Icons.make(a, "quote", Ui.VIOLET, 18));
            TextView label = Ui.sectionLabel(a, SettingsScreen.t("Quote of the day", "اقتباس اليوم"));
            label.setTextColor(Ui.VIOLET);
            LinearLayout.LayoutParams llp = Ui.lp(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            llp.topMargin = 0;
            llp.bottomMargin = 0;
            label.setLayoutParams(llp);
            Ui.singleLine(label);
            head.addView(label);
            final TextView catTv = Ui.text(a, "", 12, Ui.VIOLET, true);
            Ui.singleLine(catTv);
            catTv.setBackground(Ui.glassTint(a, 999, Ui.VIOLET));
            catTv.setPadding(Ui.dp(a, 10), Ui.dp(a, 4),
                    Ui.dp(a, 10), Ui.dp(a, 4));
            head.addView(catTv);
            card.addView(head);
            card.addView(Ui.spacer(a, 12));

            final TextView qTv = Ui.text(a, "", 19, Ui.TEXT, false);
            qTv.setLineSpacing(Ui.dp(a, 5), 1.0f);
            card.addView(qTv);
            final TextView enTv = Ui.text(a, "", 15, Ui.MUTED, false);
            enTv.setPadding(0, Ui.dp(a, 8), 0, 0);
            card.addView(enTv);
            qTv.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);
            enTv.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);
            final TextView author = Ui.text(a, "", 14, Ui.VIOLET, true);
            author.setPadding(0, Ui.dp(a, 10), 0, Ui.dp(a, 16));
            card.addView(author);

            final Runnable paint = () -> {
                String category = Quotes.category(qIndex[0]);
                boolean hasCat = category != null
                        && !category.trim().isEmpty();
                catTv.setText(hasCat ? Quotes.categoryLabel(category, CurrencyScreen.arabic()) : "");
                catTv.setVisibility(hasCat ? View.VISIBLE : View.GONE);
                qTv.setText("\u201C" + Quotes.primary(qIndex[0], CurrencyScreen.arabic()) + "\u201D");
                String second = Quotes.secondary(qIndex[0], CurrencyScreen.arabic());
                enTv.setText(second);
                enTv.setVisibility(second.isEmpty() ? View.GONE : View.VISIBLE);
                author.setText("\u2014 " + Quotes.author(qIndex[0], CurrencyScreen.arabic()));
            };
            paint.run();

            // V4.4.3: icon-only actions (the owner) — shuffle / copy /
            // share, solid glass circles, vivid contrast both themes.
            LinearLayout btns = Ui.row(a);
            android.widget.FrameLayout refresh =
                    Ui.quoteIconButton(a, "shuffle", SettingsScreen.t("Another quote", "اقتباس آخر"), Ui.TEAL);
            refresh.setOnClickListener(v -> {
                if (pool.size() <= 1) return;
                int n;
                do { n = pool.get((int) (Math.random() * pool.size())); }
                while (n == qIndex[0]);
                final int next = n;
                Ui.crossfade(() -> {
                    qIndex[0] = next;
                    quoteOverride = next;
                    paint.run();
                }, 1, qTv, enTv, author, catTv);
            });
            refresh.setLayoutParams(Ui.lp(Ui.dp(a, 52), Ui.dp(a, 52)));
            btns.addView(refresh);
            android.widget.FrameLayout copy =
                    Ui.quoteIconButton(a, "copy", SettingsScreen.t("Copy quote", "نسخ الاقتباس"), Ui.TEXT);
            copy.setOnClickListener(v ->
                    a.copyText("quote", Quotes.formatted(qIndex[0], CurrencyScreen.arabic())));
            LinearLayout.LayoutParams copyLp = Ui.lp(Ui.dp(a, 52), Ui.dp(a, 52));
            copyLp.setMarginStart(Ui.dp(a, 12));
            copy.setLayoutParams(copyLp);
            btns.addView(copy);
            android.widget.FrameLayout share =
                    Ui.quoteIconButton(a, "share", SettingsScreen.t("Share quote", "مشاركة الاقتباس"), Ui.VIOLET);
            share.setOnClickListener(v ->
                    a.shareText(Quotes.formatted(qIndex[0], CurrencyScreen.arabic())));
            LinearLayout.LayoutParams shareLp = Ui.lp(Ui.dp(a, 52), Ui.dp(a, 52));
            shareLp.setMarginStart(Ui.dp(a, 12));
            share.setLayoutParams(shareLp);
            btns.addView(share);
            card.addView(btns);
            return card;
        }

        LinearLayout quickTile() {
            LinearLayout col = Ui.column(a);
            col.setLayoutParams(Ui.matchWrap());
            TextView label = Ui.sectionLabel(a, SettingsScreen.t("Quick actions", "إجراءات سريعة"));
            LinearLayout.LayoutParams llp = Ui.matchWrap();
            llp.topMargin = 0;
            llp.bottomMargin = Ui.dp(a, 10);
            label.setLayoutParams(llp);
            col.addView(label);
            List<String> actions = layout.quickActions();
            boolean stack = Ui.largeFont(a) || actions.size() == 1;
            if (stack) {
                for (int i = 0; i < actions.size(); i++) {
                    LinearLayout t = quickActionTile(actions.get(i), true, false);
                    LinearLayout.LayoutParams lp = Ui.matchWrap();
                    lp.bottomMargin = i == actions.size() - 1 ? 0 : Ui.dp(a, 12);
                    t.setLayoutParams(lp);
                    col.addView(t);
                }
            } else {
                for (int i = 0; i < actions.size(); i += 2) {
                    boolean lastAlone = i + 1 >= actions.size();
                    if (lastAlone) {
                        LinearLayout t = quickActionTile(actions.get(i), true, false);
                        LinearLayout.LayoutParams lp = Ui.matchWrap();
                        lp.bottomMargin = 0;
                        t.setLayoutParams(lp);
                        col.addView(t);
                    } else {
                        LinearLayout row = Ui.row(a);
                        LinearLayout.LayoutParams rlp = Ui.matchWrap();
                        rlp.bottomMargin = i + 2 >= actions.size()
                                ? 0 : Ui.dp(a, 12);
                        row.setLayoutParams(rlp);
                        row.addView(quickActionTile(actions.get(i), false, true));
                        row.addView(quickActionTile(actions.get(i + 1), false, false));
                        col.addView(row);
                    }
                }
            }
            return col;
        }

        LinearLayout quickActionTile(String actionId, boolean horizontal,
                                     boolean gapAfter) {
            String icon;
            int tint;
            View.OnClickListener click;
            switch (actionId) {
                case "note":
                    icon = "notes"; tint = Ui.VIOLET;
                    click = v -> NotesScreen.openEditor(a, null);
                    break;
                case "task":
                    icon = "check"; tint = Ui.GREEN;
                    click = v -> a.goTab("tasks");
                    break;
                case "calc":
                    icon = "calc"; tint = Ui.TEAL;
                    click = v -> ToolsScreens.openCalculator(a, "today");
                    break;
                case "clock":
                default:
                    icon = "clock"; tint = Ui.VIOLET;
                    click = v -> a.openSub("today", TimerScreen::build);
                    break;
            }
            return quickTileView(icon, tint,
                    quickName(actionId),
                    gapAfter, horizontal, click);
        }

        /**
         * Quick-action tile (v4.1 single-line/autosize fix kept):
         * half tiles stack icon over label so the label owns the
         * full tile width; full-width tiles keep the row.
         */
        LinearLayout quickTileView(String icon, int tint, String label,
                                   boolean gapAfter, boolean horizontal,
                                   View.OnClickListener onClick) {
            LinearLayout tile = Ui.card(a);
            tile.setBackground(Ui.glassBg(a, 20));
            tile.setPadding(Ui.dp(a, 16), Ui.dp(a, 16),
                    Ui.dp(a, 16), Ui.dp(a, 16));
            LinearLayout.LayoutParams lp = horizontal
                    ? Ui.matchWrap() : Ui.weight(1f);
            lp.bottomMargin = 0;
            if (gapAfter) lp.setMarginEnd(Ui.dp(a, 12));
            tile.setLayoutParams(lp);
            LinearLayout circle = Ui.column(a);
            circle.setGravity(Gravity.CENTER);
            int[] t = Ui.toolTint(icon);
            circle.setBackground(Ui.shape(t[1], 999, a));
            circle.addView(Icons.make(a, icon, t[0], 22));
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                    Ui.dp(a, 44), Ui.dp(a, 44));
            TextView labelTv = Ui.text(a, label, 15, Ui.TEXT, true);
            Ui.tileTitle(labelTv, 15);
            if (horizontal) {
                LinearLayout row = Ui.row(a);
                clp.setMarginEnd(Ui.dp(a, 12));
                circle.setLayoutParams(clp);
                row.addView(circle);
                labelTv.setGravity(Gravity.CENTER_VERTICAL);
                row.addView(labelTv, Ui.weight(1f));
                tile.addView(row);
            } else {
                clp.bottomMargin = Ui.dp(a, 10);
                circle.setLayoutParams(clp);
                tile.addView(circle);
                labelTv.setLayoutParams(Ui.matchWrap());
                tile.addView(labelTv);
            }
            tile.setClickable(true);
            tile.setOnClickListener(onClick);
            Ui.pressFeedback(tile);
            return tile;
        }

        // ---- Summary cards ----

        LinearLayout summaryCard(String icon, int tint, String heading,
                                 final String tab) {
            LinearLayout card = Ui.card(a);
            LinearLayout row = Ui.row(a);
            LinearLayout circle = Ui.column(a);
            circle.setGravity(Gravity.CENTER);
            int[] t = Ui.toolTint(icon);
            circle.setBackground(Ui.shape(t[1], 999, a));
            circle.addView(Icons.make(a, icon, t[0], 23));
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                    Ui.dp(a, 46), Ui.dp(a, 46));
            clp.setMarginEnd(Ui.dp(a, 14));
            circle.setLayoutParams(clp);
            row.addView(circle);
            LinearLayout mid = Ui.column(a);
            TextView headingTv = Ui.text(a, heading, 16, Ui.TEXT, true);
            Ui.tileTitle(headingTv, 16);
            headingTv.setLayoutParams(Ui.matchWrap());
            mid.addView(headingTv);
            row.addView(mid, Ui.weight(1f));
            TextView chev = Ui.text(a, "›", 22, Ui.FAINT, true);
            Ui.singleLine(chev);
            row.addView(chev);
            card.addView(row);
            card.setClickable(true);
            card.setOnClickListener(v -> a.goTab(tab));
            Ui.pressFeedback(card);
            card.setTag(mid);
            return card;
        }

        void addLine(LinearLayout card, String text, int color) {
            LinearLayout mid = (LinearLayout) card.getTag();
            TextView tv = Ui.text(a, text, 14, color,
                    color == Ui.RED || color == Ui.AMBER);
            tv.setMaxLines(LayoutLogic.tileSubtitleLines(Ui.fontScale(a)));
            tv.setEllipsize(TextUtils.TruncateAt.END);
            tv.setPadding(0, Ui.dp(a, 4), 0, 0);
            mid.addView(tv);
        }

        LinearLayout tasksCard() {
            int max = layout.optInt(TodayLayoutLogic.OPT_TASKS_MAX, 3, 1, 5);
            List<JSONObject> open = new ArrayList<>();
            for (JSONObject t : TasksScreen.sortedTasks(a)) {
                if (!t.optBoolean("done")) open.add(t);
            }
            String heading = open.isEmpty() ? SettingsScreen.t("No open tasks", "لا توجد مهام مفتوحة")
                    : Ui.count(open.size(), "open task", "open tasks", "مهمة مفتوحة واحدة", "مهمتان مفتوحتان", "مهام مفتوحة", "مهمة مفتوحة", "مهمة مفتوحة");
            LinearLayout card = summaryCard("tasks", Ui.GREEN, heading, "tasks");
            if (open.isEmpty()) {
                addLine(card, SettingsScreen.t("Everything's done. Enjoy it.", "أنجزت كل شيء. استمتع بوقتك."), Ui.MUTED);
                return card;
            }
            Calendar startToday = Calendar.getInstance();
            startToday.set(Calendar.HOUR_OF_DAY, 0);
            startToday.set(Calendar.MINUTE, 0);
            startToday.set(Calendar.SECOND, 0);
            startToday.set(Calendar.MILLISECOND, 0);
            long todayStart = startToday.getTimeInMillis();
            long tomorrowStart = todayStart + 86_400_000L;
            for (int i = 0; i < Math.min(max, open.size()); i++) {
                JSONObject t = open.get(i);
                long due = t.optLong("dueMillis", 0);
                String flag = "";
                int color = Ui.MUTED;
                if (due > 0 && due < todayStart) {
                    flag = SettingsScreen.t("  ·  Overdue", "  ·  متأخرة"); color = Ui.RED;
                } else if (due >= todayStart && due < tomorrowStart) {
                    flag = SettingsScreen.t("  ·  Due today", "  ·  موعدها اليوم"); color = Ui.AMBER;
                }
                addLine(card, "• " + t.optString("title", SettingsScreen.t("Task", "مهمة")) + flag, color);
            }
            if (open.size() > max) {
                addLine(card, SettingsScreen.t("+ " + (open.size() - max) + " more", "+ " + (open.size() - max) + " أخرى"), Ui.FAINT);
            }
            return card;
        }

        LinearLayout eventsCard() {
            int max = layout.optInt(TodayLayoutLogic.OPT_EVENTS_MAX, 3, 1, 5);
            JSONArray arr = a.store.eventsOn(MainActivity.todayKey());
            List<JSONObject> evs = new ArrayList<>();
            for (int i = 0; i < arr.length(); i++) {
                JSONObject ev = arr.optJSONObject(i);
                if (ev != null) evs.add(ev);
            }
            Collections.sort(evs, (x, y) -> {
                int xs = eventStartMin(x), ys = eventStartMin(y);
                if (xs != ys) return Integer.compare(xs, ys);
                return x.optString("title", "")
                        .compareToIgnoreCase(y.optString("title", ""));
            });
            String heading = evs.isEmpty() ? SettingsScreen.t("No events today", "لا أحداث اليوم")
                    : Ui.count(evs.size(), "event today", "events today", "حدث واحد اليوم", "حدثان اليوم", "أحداث اليوم", "حدثًا اليوم", "حدث اليوم");
            LinearLayout card = summaryCard("calendar", Ui.BLUE, heading,
                    "calendar");
            if (evs.isEmpty()) {
                addLine(card, SettingsScreen.t("Tap to plan something.", "اضغط للتخطيط لشيء."), Ui.MUTED);
                return card;
            }
            for (int i = 0; i < Math.min(max, evs.size()); i++) {
                JSONObject ev = evs.get(i);
                addLine(card, eventTimeLabel(a, ev) + "  ·  "
                        + ev.optString("title", SettingsScreen.t("Event", "حدث")), Ui.MUTED);
            }
            if (evs.size() > max) {
                addLine(card, SettingsScreen.t("+ " + (evs.size() - max) + " more", "+ " + (evs.size() - max) + " أخرى"), Ui.FAINT);
            }
            return card;
        }

        LinearLayout notesCard() {
            List<JSONObject> notes = NotesScreen.sortedNotes(a);
            String heading = Ui.count(notes.size(), "note", "notes", "ملاحظة واحدة", "ملاحظتان", "ملاحظات", "ملاحظة", "ملاحظة");
            LinearLayout card = summaryCard("notes", Ui.VIOLET, heading, "notes");
            if (notes.isEmpty()) {
                addLine(card, SettingsScreen.t("Nothing written yet.", "لم تكتب شيئًا بعد."), Ui.MUTED);
            } else if (layout.optBool(
                    TodayLayoutLogic.OPT_NOTES_LATEST, true)) {
                JSONObject latest = notes.get(0);
                String when = NotesScreen.relativeTime(latest.optLong("edited"));
                addLine(card, SettingsScreen.t("Latest: ", "الأحدث: ")
                        + latest.optString("title", SettingsScreen.t("Untitled", "بلا عنوان"))
                        + (when.isEmpty() ? "" : "  ·  " + when), Ui.MUTED);
            }
            return card;
        }

        // ---- Per-tile options ----

        interface Pick { void onPick(int index); }

        /** Label + wrapping chip row; chips restyle in place on pick. */
        LinearLayout optionRow(String label, String[] options,
                               int selected, final Pick pick) {
            LinearLayout col = Ui.column(a);
            LinearLayout.LayoutParams lp = Ui.matchWrap();
            lp.bottomMargin = Ui.dp(a, 14);
            col.setLayoutParams(lp);
            TextView t = Ui.text(a, label, 14, Ui.MUTED, true);
            t.setPadding(0, 0, 0, Ui.dp(a, 8));
            col.addView(t);
            LinearLayout chips = Ui.wrapRow(a);
            final List<Button> btns = new ArrayList<>();
            for (int i = 0; i < options.length; i++) {
                final int idx = i;
                Button b = Ui.noMargins(Ui.chip(a, options[i], i == selected));
                b.setOnClickListener(v -> {
                    for (int j = 0; j < btns.size(); j++) {
                        Ui.styleChip(btns.get(j), j == idx);
                    }
                    pick.onPick(idx);
                });
                btns.add(b);
                chips.addView(b);
            }
            col.addView(chips);
            return col;
        }

        LinearLayout toggleRow(String label, String key, boolean def) {
            boolean cur = layout.optBool(key, def);
            return optionRow(label, new String[]{SettingsScreen.t("On", "تشغيل"),
                    SettingsScreen.t("Off", "إيقاف")}, cur ? 0 : 1,
                    idx -> {
                        layout.setBool(key, idx == 0);
                        persist();
                        rebuildTiles(false);
                    });
        }

        void openOptions(final String id) {
            LinearLayout content = Ui.column(a);
            content.setLayoutParams(Ui.matchWrap());
            TextView title = Ui.text(a, tileLabel(id),
                    18, Ui.TEXT, true);
            title.setPadding(0, 0, 0, Ui.dp(a, 14));
            content.addView(title);

            switch (id) {
                case TodayLayoutLogic.BRAND: {
                    content.addView(toggleRow(SettingsScreen.t("Show motto", "إظهار الشعار"),
                            TodayLayoutLogic.OPT_BRAND_MOTTO, true));
                    Button motto = Ui.button(a, SettingsScreen.t("Edit motto", "تعديل الشعار"), false);
                    motto.setTag("editMotto");
                    content.addView(motto);
                    if (layout.hasCustomMotto()) {
                        Button resetMotto = Ui.button(a,
                                SettingsScreen.t("Reset motto to default", "استعادة الشعار الافتراضي"), false);
                        resetMotto.setTag("resetMotto");
                        content.addView(resetMotto);
                    }
                    break;
                }
                case TodayLayoutLogic.GREETING: {
                    content.addView(toggleRow(SettingsScreen.t("Subline & date", "السطر الفرعي والتاريخ"),
                            TodayLayoutLogic.OPT_GREET_SUB, true));
                    Button name = Ui.button(a, SettingsScreen.t("Change your name", "تغيير اسمك"), false);
                    content.addView(name);
                    // Dialog ref filled below; name edit exits edit
                    // mode first so its rerender lands clean.
                    name.setTag("editName");
                    break;
                }
                case TodayLayoutLogic.CLOCK: {
                    content.addView(toggleRow(SettingsScreen.t("Seconds", "الثواني"),
                            TodayLayoutLogic.OPT_CLOCK_SEC, true));
                    content.addView(toggleRow(SettingsScreen.t("Date under clock", "التاريخ أسفل الساعة"),
                            TodayLayoutLogic.OPT_CLOCK_DATE, false));
                    break;
                }
                case TodayLayoutLogic.QUOTE: {
                    int sel = Arrays.asList(TodayLayoutLogic.QUOTE_CATS)
                            .indexOf(layout.quoteCat());
                    content.addView(optionRow(SettingsScreen.t("Quote category", "فئة الاقتباس"),
                            TodayLayoutLogic.QUOTE_CATS, Math.max(0, sel),
                            idx -> {
                                layout.setStr(
                                        TodayLayoutLogic.OPT_QUOTE_CAT,
                                        TodayLayoutLogic.QUOTE_CATS[idx]);
                                quoteOverride = -1;
                                persist();
                                rebuildTiles(false);
                            }));
                    break;
                }
                case TodayLayoutLogic.TASKS:
                    content.addView(maxRow(SettingsScreen.t("Tasks shown", "عدد المهام المعروضة"),
                            TodayLayoutLogic.OPT_TASKS_MAX));
                    break;
                case TodayLayoutLogic.EVENTS:
                    content.addView(maxRow(SettingsScreen.t("Events shown", "عدد الأحداث المعروضة"),
                            TodayLayoutLogic.OPT_EVENTS_MAX));
                    break;
                case TodayLayoutLogic.NOTES:
                    content.addView(toggleRow(SettingsScreen.t("Show latest note", "إظهار أحدث ملاحظة"),
                            TodayLayoutLogic.OPT_NOTES_LATEST, true));
                    break;
                case TodayLayoutLogic.QUICK:
                    content.addView(quickOptions());
                    break;
                default:
                    break;
            }

            final Dialog d = GlassDialog.custom(a, content);
            // Wire dialog buttons now that the dialog exists.
            // Name/motto edits stay in edit mode (V4.4.2).
            for (int i = 0; i < content.getChildCount(); i++) {
                View child = content.getChildAt(i);
                if ("editName".equals(child.getTag())) {
                    child.setOnClickListener(v -> {
                        d.dismiss();
                        editNameDialog();
                    });
                } else if ("editMotto".equals(child.getTag())) {
                    child.setOnClickListener(v -> {
                        d.dismiss();
                        editMottoDialog();
                    });
                } else if ("resetMotto".equals(child.getTag())) {
                    child.setOnClickListener(v -> {
                        d.dismiss();
                        layout.clearCustomMotto();
                        persist();
                        rebuildTiles(false);
                        a.toast(SettingsScreen.t("Motto reset to default", "تمت استعادة الشعار الافتراضي"));
                    });
                }
            }
            LinearLayout doneRow = Ui.row(a);
            doneRow.setGravity(Gravity.END);
            Button done = Ui.noMargins(Ui.chip(a, SettingsScreen.t("Done", "تم"), true));
            done.setOnClickListener(v -> d.dismiss());
            doneRow.addView(done);
            content.addView(doneRow);
        }

        LinearLayout maxRow(String label, final String key) {
            int cur = layout.optInt(key, 3, 1, 5);
            return optionRow(label,
                    new String[]{"1", "2", "3", "4", "5"}, cur - 1,
                    idx -> {
                        layout.setInt(key, idx + 1);
                        persist();
                        rebuildTiles(false);
                    });
        }

        /** Quick-action toggles; at least one must stay enabled. */
        LinearLayout quickOptions() {
            LinearLayout col = Ui.column(a);
            LinearLayout.LayoutParams lp = Ui.matchWrap();
            lp.bottomMargin = Ui.dp(a, 14);
            col.setLayoutParams(lp);
            TextView t = Ui.text(a, SettingsScreen.t("Actions shown", "الإجراءات المعروضة"), 14, Ui.MUTED, true);
            t.setPadding(0, 0, 0, Ui.dp(a, 8));
            col.addView(t);
            LinearLayout chips = Ui.wrapRow(a);
            final List<String> enabled =
                    new ArrayList<>(layout.quickActions());
            for (final String actionId : TodayLayoutLogic.QUICK_IDS) {
                final Button b = Ui.noMargins(Ui.chip(a,
                        quickName(actionId),
                        enabled.contains(actionId)));
                b.setOnClickListener(v -> {
                    if (enabled.contains(actionId)) {
                        if (enabled.size() <= 1) {
                            a.toast(SettingsScreen.t("Keep at least one action", "أبقِ إجراءً واحدًا على الأقل"));
                            return;
                        }
                        enabled.remove(actionId);
                    } else {
                        enabled.add(actionId);
                    }
                    Ui.styleChip(b, enabled.contains(actionId));
                    layout.setQuickActions(enabled);
                    persist();
                    rebuildTiles(false);
                });
                chips.addView(b);
            }
            col.addView(chips);
            return col;
        }
    }

    // ---- Shared helpers (unchanged behaviour) ----

    private static int eventStartMin(JSONObject ev) {
        if (ev.optBoolean("allDay")) return -1;
        if (ev.has("startMin")) return ev.optInt("startMin", -1);
        return parseLegacyTime(ev.optString("time", ""));
    }

    private static int parseLegacyTime(String time) {
        try {
            String[] p = time.trim().split(":");
            if (p.length == 2) {
                return Integer.parseInt(p[0]) * 60 + Integer.parseInt(p[1]);
            }
        } catch (Exception ignored) {}
        return -1;
    }

    private static String fmtMin(android.content.Context c, int min) {
        return TimeFmt.minutes(c, min);
    }

    private static String eventTimeLabel(android.content.Context c, JSONObject ev) {
        if (ev.optBoolean("allDay")) return SettingsScreen.t("All day", "طوال اليوم");
        if (ev.has("startMin")) {
            int start = ev.optInt("startMin", -1);
            if (start < 0) return SettingsScreen.t("All day", "طوال اليوم");
            int end = ev.optInt("endMin", -1);
            return end > start ? fmtMin(c, start) + "–" + fmtMin(c, end) : fmtMin(c, start);
        }
        String legacy = ev.optString("time", "").trim();
        if (legacy.isEmpty()) return SettingsScreen.t("All day", "طوال اليوم");
        int mins = CalendarScreen.parseLegacyTime(legacy);
        return mins >= 0 ? fmtMin(c, mins) : legacy;
    }

    /** Friendly line under the greeting; rotates daily within each bucket. */
    private static String subline(Calendar now, int hour) {
        String[] lines;
        if (hour < 5) {
            lines = new String[]{
                    SettingsScreen.t("Still up? Take it easy — tomorrow can wait.", "ما زلت مستيقظًا؟ خذ الأمر بهدوء، فالغد ينتظر."),
                    SettingsScreen.t("Burning the midnight oil, huh?", "تسهر حتى وقت متأخر، أليس كذلك؟"),
                    SettingsScreen.t("Quiet hours. One thing at a time.", "ساعات هادئة. شيء واحد في كل مرة."),
                    SettingsScreen.t("Hope you're winding down soon.", "أتمنى أن تخلد للراحة قريبًا.")};
        } else if (hour < 12) {
            lines = new String[]{
                    SettingsScreen.t("How's your morning going?", "كيف يمضي صباحك؟"),
                    SettingsScreen.t("Fresh start. Let's make today count.", "بداية جديدة. لنجعل لهذا اليوم قيمة."),
                    SettingsScreen.t("Coffee first, chaos second.", "القهوة أولًا، ثم الفوضى."),
                    SettingsScreen.t("One thing at a time — you've got this.", "خطوة تلو الأخرى، وأنت لها.")};
        } else if (hour < 17) {
            lines = new String[]{
                    SettingsScreen.t("How's your day going so far?", "كيف يمضي يومك حتى الآن؟"),
                    SettingsScreen.t("Halfway there. Keep it rolling.", "انتصف الطريق. واصل."),
                    SettingsScreen.t("Small steps still move you forward.", "الخطوات الصغيرة تقرّبك أيضًا."),
                    SettingsScreen.t("Need a breather? Take one.", "تحتاج إلى استراحة؟ خذ واحدة.")};
        } else if (hour < 22) {
            lines = new String[]{
                    SettingsScreen.t("How did today treat you?", "كيف كان يومك؟"),
                    SettingsScreen.t("Winding down, or just getting started?", "تختم يومك، أم أنك بدأت للتو؟"),
                    SettingsScreen.t("Almost there — finish strong, then relax.", "أوشكت على الانتهاء. أتمّه بقوة ثم استرح."),
                    SettingsScreen.t("Good time to plan tomorrow, lightly.", "وقت مناسب للتخطيط للغد بهدوء.")};
        } else {
            lines = new String[]{
                    SettingsScreen.t("Getting late — take it easy.", "تأخر الوقت، خذ الأمر بهدوء."),
                    SettingsScreen.t("One last thing, then rest?", "مهمة أخيرة، ثم الراحة؟"),
                    SettingsScreen.t("The day's nearly done. You did enough.", "أوشك اليوم على الانتهاء. لقد أنجزت ما يكفي."),
                    SettingsScreen.t("Quiet hours soon. Unwind a little.", "اقتربت ساعات الهدوء. استرخِ قليلًا.")};
        }
        int day = now.get(Calendar.DAY_OF_YEAR);
        return lines[Math.abs(day * 31 + hour / 6) % lines.length];
    }
}
