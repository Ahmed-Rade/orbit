package com.ahmed.zenallinone;

import android.net.Uri;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

/**
 * Tools grid: glass tiles. The calculator itself lives in CalcScreen.
 * Also holds the cards SettingsScreen shows; see {@link DocumentHost}
 * for the one MainActivity hook it needs.
 */
public final class ToolsScreens {
    private ToolsScreens() {}

    /**
     * Document-picker hook MainActivity must implement for Backup
     * export/import. MainActivity currently only exposes pickAudio()
     * (hard-coded audio/*), which cannot create a JSON document or open
     * one, so Backup goes through this interface: ToolsScreens checks
     * {@code a instanceof DocumentHost} and toasts if unimplemented.
     *
     * Exact MainActivity change needed (mirrors pickAudio):
     *   public class MainActivity extends Activity
     *           implements ToolsScreens.DocumentHost { ... }
     *   private static final int REQ_CREATE_DOC = 4202;
     *   private static final int REQ_OPEN_DOC = 4203;
     *   private UriCallback pendingDocCallback;
     *   public void createDocument(String mime, String suggestedName,
     *                              UriCallback cb) {
     *       pendingDocCallback = cb;
     *       Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
     *       i.addCategory(Intent.CATEGORY_OPENABLE);
     *       i.setType(mime);
     *       i.putExtra(Intent.EXTRA_TITLE, suggestedName);
     *       i.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
     *       try { startActivityForResult(i, REQ_CREATE_DOC); }
     *       catch (ActivityNotFoundException e) {
     *           pendingDocCallback = null; if (cb != null) cb.onUri(null);
     *       }
     *   }
     *   public void openDocument(String mime, UriCallback cb) {
     *       pendingDocCallback = cb;
     *       Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
     *       i.addCategory(Intent.CATEGORY_OPENABLE);
     *       i.setType(mime);
     *       i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
     *       try { startActivityForResult(i, REQ_OPEN_DOC); }
     *       catch (ActivityNotFoundException e) {
     *           pendingDocCallback = null; if (cb != null) cb.onUri(null);
     *       }
     *   }
     *   // in onActivityResult, before the REQ_PICK_AUDIO check:
     *   if (requestCode == REQ_CREATE_DOC || requestCode == REQ_OPEN_DOC) {
     *       UriCallback cb = pendingDocCallback;
     *       pendingDocCallback = null;
     *       Uri uri = (resultCode == RESULT_OK && data != null)
     *               ? data.getData() : null;
     *       if (cb != null) cb.onUri(uri);
     *       return;
     *   }
     * Callback contract: chosen Uri, or null on cancel / no picker.
     */
    public interface DocumentHost {
        void createDocument(String mimeType, String suggestedName,
                            MainActivity.UriCallback cb);
        void openDocument(String mimeType, MainActivity.UriCallback cb);
    }

    public static void openCalculator(MainActivity a, String parentTab) {
        CalcScreen.open(a, parentTab);
    }

    public static Runnable buildGrid(final MainActivity a, LinearLayout root) {
        root.setLayoutDirection(CurrencyScreen.arabic()
                ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        root.addView(Ui.title(a, SettingsScreen.t("Tools", "الأدوات")));
        root.addView(Ui.subtitle(a, SettingsScreen.t(
                "The handy stuff, all in one place.", "كل ما تحتاجه في مكان واحد.")));
        boolean ar = CurrencyScreen.arabic();
        // Most used first: Clock and the three daily lists, then utilities.
        LinearLayout r1 = tileRow(a);
        View clockTile = tile(a, "clock", Ui.TEAL, ClockScreen.title(ar),
                clockSubtitle(a, ar), true,
                v -> a.openSub("tools", AlarmScreen::build));
        r1.addView(clockTile);
        Tour.mark(clockTile, "tools.clock");
        r1.addView(tile(a, "notes", Ui.VIOLET,
                SettingsScreen.t("Notes", "الملاحظات"),
                SettingsScreen.t("Ideas and lists", "أفكار وقوائم"), false,
                v -> a.goTab("notes")));
        root.addView(r1);

        LinearLayout r2 = tileRow(a);
        r2.addView(tile(a, "calendar", Ui.BLUE,
                SettingsScreen.t("Calendar", "التقويم"),
                SettingsScreen.t("Events and plans", "المواعيد والخطط"), true,
                v -> a.goTab("calendar")));
        r2.addView(tile(a, "tasks", Ui.GREEN,
                SettingsScreen.t("Tasks", "المهام"),
                SettingsScreen.t("To-dos and reminders", "المهام والتذكيرات"), false,
                v -> a.goTab("tasks")));
        root.addView(r2);

        LinearLayout r3 = tileRow(a);
        View calc = tile(a, "calc", Ui.TEAL,
                SettingsScreen.t("Calculator", "الحاسبة"),
                SettingsScreen.t("Basic · Scientific · Graph", "أساسية · علمية · رسوم"), true,
                v -> CalcScreen.open(a, "tools"));
        r3.addView(calc);
        Tour.mark(calc, "tools.calc");
        r3.addView(tile(a, "weather", Ui.BLUE,
                WeatherLogic.tr(ar, "title"), WeatherLogic.tr(ar, "week"), false,
                v -> a.openSub("tools", WeatherScreen::build)));
        root.addView(r3);

        LinearLayout r4 = tileRow(a);
        r4.addView(tile(a, "currency", Ui.GREEN, CurrencyLogic.tr(ar, "title"),
                "AED \u00b7 USD \u00b7 EUR \u00b7 SYP", true,
                v -> a.openSub("tools", CurrencyScreen::build)));
        View quotes = tile(a, "quote", Ui.AMBER,
                SettingsScreen.t("Quotes", "اقتباسات"),
                SettingsScreen.t("Daily · Islamic · Favorites", "يومية · إسلامية · مفضلة"), false,
                v -> a.openSub("tools", QuotesScreen::build));
        r4.addView(quotes);
        Tour.mark(quotes, "tools.quotes");
        root.addView(r4);

        // Least used, so a slim row instead of a ninth, orphaned tile.
        root.addView(rowCard(a, "device", Ui.BLUE, SettingsScreen.t("Device", "الجهاز"),
                SettingsScreen.t("Full status report", "تقرير كامل للحالة"),
                v -> a.openSub("tools", DeviceScreen::build)));
        root.addView(tourCard(a));
        Ui.stagger(root);
        return null;
    }

    /** Next alarm when one is on, else what the Clock tool holds. */
    private static String clockSubtitle(MainActivity a, boolean ar) {
        long now = System.currentTimeMillis();
        TimeZone tz = TimeZone.getDefault();
        Alarms.Upcoming up = Alarms.next(Alarms.parse(a.store.alarms().toString()),
                now, tz, Reminders.alarmSnoozes(a));
        if (up != null) return Alarms.summary(ar, TimeFmt.is24(a), up, now, tz);
        return ar ? "المنبّه · الإيقاف · العدّ التنازلي"
                : "Alarm · Stopwatch · Countdown";
    }

    /** Replay entry; same shape as the Customize Today row. */
    private static LinearLayout tourCard(final MainActivity a) {
        return rowCard(a, "orbit", Ui.TEAL, SettingsScreen.t("Feature tour", "جولة التطبيق"),
                SettingsScreen.t("A quick walk through Orbit", "تعرّف على Orbit سريعًا"), v -> Tour.start(a));
    }

    /** Full-width row: icon circle, name, one line, chevron. */
    private static LinearLayout rowCard(MainActivity a, String icon, int tint,
                                        String name, String sub,
                                        View.OnClickListener onClick) {
        LinearLayout card = Ui.card(a);
        card.setBackground(Ui.glassTint(a, 22, tint));
        LinearLayout row = Ui.row(a);
        LinearLayout circle = Ui.column(a);
        circle.setGravity(Gravity.CENTER);
        circle.setBackground(Ui.glassTint(a, 999, tint));
        circle.addView(Icons.make(a, icon, tint, 26));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                Ui.dp(a, 54), Ui.dp(a, 54));
        clp.setMarginEnd(Ui.dp(a, 16));
        circle.setLayoutParams(clp);
        row.addView(circle);
        LinearLayout mid = Ui.column(a);
        mid.addView(Ui.text(a, name, 16, Ui.TEXT, true));
        TextView body = Ui.text(a, sub, 14, Ui.MUTED, false);
        body.setPadding(0, Ui.dp(a, 3), 0, 0);
        mid.addView(body);
        row.addView(mid, Ui.weight(1f));
        TextView chev = Ui.text(a, "\u203a",
                22, Ui.FAINT, true);
        Ui.singleLine(chev);
        row.addView(chev);
        card.addView(row);
        card.setClickable(true);
        card.setOnClickListener(onClick);
        Ui.pressFeedback(card);
        return card;
    }

    private static LinearLayout tileRow(MainActivity a) {
        LinearLayout row = Ui.row(a);
        row.setGravity(Gravity.TOP);
        row.setBaselineAligned(false);
        LinearLayout.LayoutParams lp = Ui.matchWrap();
        lp.bottomMargin = Ui.dp(a, 16);
        row.setLayoutParams(lp);
        return row;
    }

    private static LinearLayout tile(MainActivity a, String icon, int tint,
                                     String name, String sub, boolean gapAfter,
                                     View.OnClickListener onClick) {
        LinearLayout card = Ui.card(a);
        card.setBackground(Ui.glassTint(a, 24, tint));
        card.setPadding(Ui.dp(a, 16), Ui.dp(a, 20), Ui.dp(a, 16), Ui.dp(a, 20));
        // Height wraps content (172dp floor): a fixed height overflowed
        // the tile when the subtitle wrapped at large font scale.
        card.setMinimumHeight(Ui.dp(a, 172));
        LinearLayout.LayoutParams lp = Ui.weight(1f);
        // Both tiles of a row take the taller one's height.
        lp.height = ViewGroup.LayoutParams.MATCH_PARENT;
        // End margin, not right: the gap stays between tiles in RTL.
        if (gapAfter) lp.setMarginEnd(Ui.dp(a, 16));
        card.setLayoutParams(lp);
        card.setClickable(true);
        card.setOnClickListener(onClick);
        Ui.pressFeedback(card);

        LinearLayout circle = Ui.column(a);
        circle.setGravity(Gravity.CENTER);
        circle.setBackground(Ui.glassTint(a, 999, tint));
        circle.addView(Icons.make(a, icon, tint, 30));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                Ui.dp(a, 60), Ui.dp(a, 60));
        clp.bottomMargin = Ui.dp(a, 16);
        circle.setLayoutParams(clp);
        card.addView(circle);

        TextView nameTv = Ui.text(a, name, 17, Ui.TEXT, true);
        nameTv.setPadding(0, 0, 0, Ui.dp(a, 5));
        // v4.1: single-line + autosize-to-fit (was single-line but
        // ellipsized "Timer & Clock" at large font). MATCH_PARENT
        // width is required for autosize to have a bound to fit.
        Ui.tileTitle(nameTv, 17);
        nameTv.setLayoutParams(Ui.matchWrap());
        card.addView(nameTv);
        TextView subTv = Ui.text(a, sub, 13, Ui.MUTED, false);
        subTv.setMaxLines(2);
        subTv.setEllipsize(TextUtils.TruncateAt.END);
        card.addView(subTv);
        return card;
    }

    /** Your-name profile card; same setting as tapping the Today greeting. */
    static LinearLayout profileCard(final MainActivity a) {
        LinearLayout card = Ui.card(a);
        card.setBackground(Ui.glassTint(a, 22, Ui.TEAL));
        LinearLayout row = Ui.row(a);

        LinearLayout circle = Ui.column(a);
        circle.setGravity(Gravity.CENTER);
        circle.setBackground(Ui.glassTint(a, 999, Ui.TEAL));
        circle.addView(Icons.make(a, "name", Ui.TEAL, 26));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                Ui.dp(a, 54), Ui.dp(a, 54));
        clp.setMarginEnd(Ui.dp(a, 16));
        circle.setLayoutParams(clp);
        row.addView(circle);

        LinearLayout mid = Ui.column(a);
        TextView nameTitle = Ui.text(a, SettingsScreen.t("Your name", "اسمك"), 16, Ui.TEXT, true);
        nameTitle.setSingleLine(true);
        nameTitle.setEllipsize(TextUtils.TruncateAt.END);
        mid.addView(nameTitle);
        TextView body = Ui.text(a, SettingsScreen.t("Orbit calls you ", "يناديك Orbit: ") + "\"" + a.store.displayName()
                + "\"" + SettingsScreen.t(" — tap to change", " — اضغط للتغيير"), 14, Ui.MUTED, false);
        body.setPadding(0, Ui.dp(a, 3), 0, 0);
        body.setMaxLines(2);
        body.setEllipsize(TextUtils.TruncateAt.END);
        mid.addView(body);
        row.addView(mid, Ui.weight(1f));
        row.addView(Icons.make(a, "edit", Ui.FAINT, 20));

        card.addView(row);
        card.setClickable(true);
        card.setOnClickListener(v -> a.editDisplayName());
        Ui.pressFeedback(card);
        return card;
    }

    /**
     * V4.4: jump to Today in edit mode (also reachable by
     * long-pressing any Today tile or the header pencil). This
     * entry guarantees edit/reset stay reachable even if every
     * Today tile is hidden.
     */
    static LinearLayout customizeTodayCard(final MainActivity a) {
        LinearLayout card = Ui.card(a);
        card.setBackground(Ui.glassTint(a, 22, Ui.GREEN));
        LinearLayout row = Ui.row(a);
        LinearLayout circle = Ui.column(a);
        circle.setGravity(Gravity.CENTER);
        circle.setBackground(Ui.glassTint(a, 999, Ui.GREEN));
        circle.addView(Icons.make(a, "today", Ui.GREEN, 26));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                Ui.dp(a, 54), Ui.dp(a, 54));
        clp.setMarginEnd(Ui.dp(a, 16));
        circle.setLayoutParams(clp);
        row.addView(circle);
        LinearLayout mid = Ui.column(a);
        TextView title = Ui.text(a, SettingsScreen.t("Customize Today", "تخصيص اليوم"), 16, Ui.TEXT, true);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        mid.addView(title);
        TextView body = Ui.text(a,
                SettingsScreen.t("Reorder, hide and tune your Today tiles", "رتّب بطاقات اليوم وأخفِها وعدّلها"), 14, Ui.MUTED, false);
        body.setPadding(0, Ui.dp(a, 3), 0, 0);
        body.setMaxLines(2);
        body.setEllipsize(TextUtils.TruncateAt.END);
        mid.addView(body);
        row.addView(mid, Ui.weight(1f));
        TextView chev = Ui.text(a, "\u203a", 22, Ui.FAINT, true);
        Ui.singleLine(chev);
        row.addView(chev);
        card.addView(row);
        card.setClickable(true);
        card.setOnClickListener(v -> {
            TodayScreen.requestEdit();
            a.goTab("today");
        });
        Ui.pressFeedback(card);
        return card;
    }

    /**
     * Appearance: Follow phone / Light / Dark. Persists via Theme.setMode
     * and asks MainActivity to re-apply (palette + rebuild) via applyTheme().
     */
    static LinearLayout appearanceCard(final MainActivity a) {
        LinearLayout card = Ui.card(a);
        card.setBackground(Ui.glassTint(a, 22, Ui.VIOLET));
        LinearLayout head = Ui.row(a);
        LinearLayout circle = Ui.column(a);
        circle.setGravity(Gravity.CENTER);
        circle.setBackground(Ui.glassTint(a, 999, Ui.VIOLET));
        circle.addView(Icons.make(a, "settings", Ui.VIOLET, 24));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                Ui.dp(a, 50), Ui.dp(a, 50));
        clp.setMarginEnd(Ui.dp(a, 14));
        circle.setLayoutParams(clp);
        head.addView(circle);
        LinearLayout mid = Ui.column(a);
        TextView appTitle = Ui.text(a, SettingsScreen.t("Appearance", "المظهر"), 16, Ui.TEXT, true);
        appTitle.setSingleLine(true);
        appTitle.setEllipsize(TextUtils.TruncateAt.END);
        mid.addView(appTitle);
        TextView body = Ui.text(a, Theme.isDark(a)
                ? SettingsScreen.t("Dark theme is on", "المظهر الداكن مفعّل") : SettingsScreen.t("Light theme is on", "المظهر الفاتح مفعّل"), 14, Ui.MUTED, false);
        body.setPadding(0, Ui.dp(a, 3), 0, 0);
        mid.addView(body);
        head.addView(mid, Ui.weight(1f));
        card.addView(head);
        card.addView(Ui.spacer(a, 16));

        String[] labels = {SettingsScreen.t("Follow phone", "حسب الهاتف"), SettingsScreen.t("Light", "فاتح"), SettingsScreen.t("Dark", "داكن")};
        String[] icons = {"device", "sun", "moon"};
        int[] modes = {Theme.MODE_FOLLOW, Theme.MODE_LIGHT, Theme.MODE_DARK};
        int current = Theme.mode(a);
        // Large font: options take natural width and wrap (SettingsScreen.t("Follow phone", "حسب الهاتف")
        // ellipsized in a fixed third); normal font keeps equal thirds.
        boolean large = Ui.largeFont(a);
        LinearLayout row = large ? Ui.wrapRow(a) : Ui.row(a);
        for (int i = 0; i < labels.length; i++) {
            final int mode = modes[i];
            boolean selected = mode == current;
            LinearLayout opt = Ui.column(a);
            opt.setGravity(Gravity.CENTER);
            opt.setClipChildren(false);
            opt.setBackground(selected
                    ? Ui.accentGradient(a, Ui.R_CONTROL)
                    : Ui.glassBg(a, Ui.R_CONTROL));
            opt.setPadding(large ? Ui.dp(a, 18) : 0, Ui.dp(a, 12),
                    large ? Ui.dp(a, 18) : 0, Ui.dp(a, 10));
            int fg = selected ? Ui.ON_ACCENT : Ui.MUTED;
            View iv = Icons.make(a, icons[i], fg, 22);
            LinearLayout.LayoutParams ivLp = Ui.lp(Ui.dp(a, 22), Ui.dp(a, 22));
            ivLp.gravity = Gravity.CENTER_HORIZONTAL;
            iv.setLayoutParams(ivLp);
            opt.addView(iv);
            TextView tv = Ui.text(a, labels[i], 13, fg, true);
            tv.setGravity(Gravity.CENTER);
            tv.setSingleLine(true);
            tv.setEllipsize(TextUtils.TruncateAt.END);
            tv.setPadding(0, Ui.dp(a, 6), 0, 0);
            opt.addView(tv);
            LinearLayout.LayoutParams olp = large
                    ? Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT)
                    : Ui.weight(1f);
            if (i < labels.length - 1) olp.setMarginEnd(Ui.dp(a, 10));
            opt.setLayoutParams(olp);
            opt.setClickable(true);
            opt.setContentDescription(SettingsScreen.t(labels[i] + " theme", "المظهر: " + labels[i]));
            Ui.pressFeedback(opt);
            opt.setOnClickListener(v -> {
                Ui.armSelector("theme");
                Theme.setMode(a, mode);
                a.applyTheme();
            });
            row.addView(opt);
            if (selected) {
                Ui.slideSelector(row, "theme", opt, Ui.glassBg(a, Ui.R_CONTROL));
            }
        }
        card.addView(row);

        card.addView(Ui.spacer(a, 16));
        card.addView(Ui.text(a, SettingsScreen.t("Time format 12h / 24h", "تنسيق الوقت 12 / 24 ساعة"), 14, Ui.TEXT, true));
        card.addView(Ui.spacer(a, 8));
        boolean h24 = TimeFmt.is24(a);
        LinearLayout formats = Ui.row(a);
        for (boolean option : new boolean[]{false, true}) {
            Button chip = Ui.chip(a, option ? SettingsScreen.t("24-hour", "24 ساعة") : SettingsScreen.t("12-hour", "12 ساعة"), option == h24);
            chip.setOnClickListener(v -> {
                Ui.armSelector("timeFmt");
                TimeFmt.set(a, option);
                a.rerender();
            });
            formats.addView(chip);
            if (option == h24) {
                Ui.slideSelector(formats, "timeFmt", chip, Ui.chipIdle(a));
            }
        }
        card.addView(Ui.scrollRow(a, formats));
        return card;
    }

    // ---- Backup export / import ----

    /**
     * Backup card: export everything to a JSON file, or import one back
     * (replace, with counts + confirm; Store snapshots the pre-import
     * state so it can be undone here). Doubles as the migration bridge
     * if Orbit ever moves to a new package name / store listing.
     */
    static LinearLayout backupCard(final MainActivity a) {
        LinearLayout card = Ui.card(a);
        card.setBackground(Ui.glassTint(a, 22, Ui.BLUE));
        LinearLayout head = Ui.row(a);
        LinearLayout circle = Ui.column(a);
        circle.setGravity(Gravity.CENTER);
        circle.setBackground(Ui.glassTint(a, 999, Ui.BLUE));
        View backupIcon = Icons.make(a, "orbit", Ui.BLUE, 24);
        circle.addView(backupIcon);
        // Entry micro-delight; stagger is once per build and no
        // in-place data refresh rebuilds this grid.
        Motion.spin(backupIcon);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                Ui.dp(a, 50), Ui.dp(a, 50));
        clp.setMarginEnd(Ui.dp(a, 14));
        circle.setLayoutParams(clp);
        head.addView(circle);
        LinearLayout mid = Ui.column(a);
        TextView title = Ui.text(a, SettingsScreen.t("Backup", "النسخ الاحتياطي"), 16, Ui.TEXT, true);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        mid.addView(title);
        TextView body = Ui.text(a, SettingsScreen.t("Export or restore all your Orbit data — "
                + "also how you'd move to a future store version.",
                "صدّر بيانات Orbit أو استعدها، وهي طريقتك للانتقال إلى إصدار متجر جديد."),
                14, Ui.MUTED, false);
        body.setPadding(0, Ui.dp(a, 3), 0, 0);
        body.setMaxLines(3);
        body.setEllipsize(TextUtils.TruncateAt.END);
        mid.addView(body);
        head.addView(mid, Ui.weight(1f));
        card.addView(head);
        card.addView(Ui.spacer(a, 16));

        // Large font: stack full-width so neither label ellipsizes.
        boolean large = Ui.largeFont(a);
        LinearLayout row = large ? Ui.column(a) : Ui.row(a);
        Button exportBtn = Ui.button(a, SettingsScreen.t("Export backup", "تصدير نسخة"), true);
        exportBtn.setSingleLine(true);
        exportBtn.setEllipsize(TextUtils.TruncateAt.END);
        exportBtn.setOnClickListener(v -> exportBackup(a));
        LinearLayout.LayoutParams elp = large ? Ui.matchWrap() : Ui.weight(1f);
        if (large) elp.bottomMargin = Ui.dp(a, 10);
        else elp.setMarginEnd(Ui.dp(a, 10));
        row.addView(exportBtn, elp);
        Button importBtn = Ui.button(a, SettingsScreen.t("Import backup", "استيراد نسخة"), false);
        importBtn.setSingleLine(true);
        importBtn.setEllipsize(TextUtils.TruncateAt.END);
        importBtn.setOnClickListener(v -> importBackup(a));
        row.addView(importBtn, large ? Ui.matchWrap() : Ui.weight(1f));
        card.addView(row);

        if (a.store.hasPreImportSnapshot()) {
            card.addView(Ui.spacer(a, 12));
            Button undo = Ui.chip(a, SettingsScreen.t("Undo last import", "تراجع عن آخر استيراد"), false);
            undo.setSingleLine(true);
            undo.setEllipsize(TextUtils.TruncateAt.END);
            undo.setOnClickListener(v -> GlassDialog.confirm(a,
                    SettingsScreen.t("Undo last import?", "التراجع عن آخر استيراد؟"),
                    SettingsScreen.t("Restore the data from before the last import. You can undo this too.",
                            "استعادة البيانات السابقة لآخر استيراد. يمكنك التراجع عن ذلك أيضًا."),
                    SettingsScreen.t("Restore", "استعادة"), false, () -> {
                        Reminders.cancelAll(a);
                        boolean restored = a.store.restorePreImportSnapshot();
                        Reminders.rescheduleAll(a);
                        if (restored) {
                            a.toast(SettingsScreen.t("Pre-import data restored", "تمت استعادة البيانات السابقة"));
                            a.applyTheme(); // name/theme may differ; rebuilds
                        } else {
                            a.toast(SettingsScreen.t("Couldn't restore — snapshot is unusable", "تعذّرت الاستعادة — النسخة المحفوظة غير صالحة"));
                        }
                    }));
            LinearLayout undoRow = Ui.row(a);
            undoRow.setGravity(Gravity.CENTER);
            undoRow.addView(undo);
            card.addView(undoRow);
        }
        return card;
    }

    private static DocumentHost host(MainActivity a) {
        if (a instanceof DocumentHost) return (DocumentHost) a;
        a.toast(SettingsScreen.t("Backup needs an app update to enable the file picker", "يحتاج النسخ الاحتياطي إلى تحديث التطبيق لتفعيل منتقي الملفات"));
        return null;
    }

    private static void exportBackup(final MainActivity a) {
        DocumentHost host = host(a);
        if (host == null) return;
        Calendar now = Calendar.getInstance();
        String name = Backup.suggestedName(now.get(Calendar.YEAR),
                now.get(Calendar.MONTH) + 1, now.get(Calendar.DAY_OF_MONTH));
        host.createDocument("application/json", name, uri -> {
            if (uri == null) return; // cancelled
            String exportedAt = new SimpleDateFormat(
                    "yyyy-MM-dd'T'HH:mm:ssZ", Locale.US).format(new Date());
            final String json = Backup.buildEnvelope(exportedAt,
                    a.store.dumpCollections(), a.store.dumpSettings());
            new Thread(() -> {
                boolean ok = writeText(a, uri, json);
                a.runOnUiThread(() -> a.toast(ok
                        ? SettingsScreen.t("Backup exported", "تم تصدير النسخة الاحتياطية")
                        : SettingsScreen.t("Export failed — couldn't write that file", "فشل التصدير — تعذّرت الكتابة في الملف")));
            }, "orbit-backup-export").start();
        });
    }

    private static void importBackup(final MainActivity a) {
        DocumentHost host = host(a);
        if (host == null) return;
        // */* rather than application/json: some file managers hand back
        // backups with a generic MIME type, and Backup.parse validates.
        host.openDocument("*/*", uri -> {
            if (uri == null) return; // cancelled
            new Thread(() -> {
                String text = readText(a, uri);
                final Backup.Parsed parsed = text == null ? null
                        : Backup.parse(text);
                a.runOnUiThread(() -> {
                    if (parsed == null) {
                        a.toast(SettingsScreen.t("Import failed — couldn't read that file", "فشل الاستيراد — تعذّرت قراءة الملف"));
                    } else if (parsed.error != null) {
                        a.toast(parsed.error);
                    } else {
                        confirmImport(a, parsed);
                    }
                });
            }, "orbit-backup-import").start();
        });
    }

    private static void confirmImport(final MainActivity a,
                                      final Backup.Parsed parsed) {
        GlassDialog.confirm(a, SettingsScreen.t("Replace with this backup?", "الاستبدال بهذه النسخة الاحتياطية؟"),
                parsed.summary.describe()
                        + SettingsScreen.t("\n\nThis replaces your current Orbit data. Your current data is kept as an undo snapshot.",
                                "\n\nسيتم استبدال بيانات Orbit الحالية، مع الاحتفاظ بنسخة منها للتراجع."),
                SettingsScreen.t("Replace", "استبدال"), true, () -> {
                    Reminders.cancelAll(a);
                    boolean ok = a.store.restoreAll(
                            parsed.collections, parsed.settings);
                    Reminders.rescheduleAll(a); // new data, or old on failure
                    if (ok) {
                        a.toast(SettingsScreen.t("Backup imported", "تم استيراد النسخة الاحتياطية"));
                        a.applyTheme(); // name/theme may differ; rebuilds
                    } else {
                        a.toast(SettingsScreen.t("Import failed — nothing was changed", "فشل الاستيراد — لم يتغير شيء"));
                    }
                });
    }

    private static boolean writeText(MainActivity a, Uri uri, String text) {
        OutputStream out = null;
        try {
            out = a.getContentResolver().openOutputStream(uri, "wt");
            if (out == null) return false;
            out.write(text.getBytes(StandardCharsets.UTF_8));
            out.flush();
            return true;
        } catch (Exception e) {
            return false;
        } finally {
            if (out != null) {
                try { out.close(); } catch (Exception ignored) {}
            }
        }
    }

    /** Read a picked document as UTF-8, capped at 10 MB; null on failure. */
    private static String readText(MainActivity a, Uri uri) {
        InputStream in = null;
        try {
            in = a.getContentResolver().openInputStream(uri);
            if (in == null) return null;
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            byte[] chunk = new byte[8192];
            int n;
            while ((n = in.read(chunk)) > 0) {
                buf.write(chunk, 0, n);
                if (buf.size() > 10 * 1024 * 1024) return null;
            }
            return new String(buf.toByteArray(), StandardCharsets.UTF_8);
        } catch (Exception e) {
            return null;
        } finally {
            if (in != null) {
                try { in.close(); } catch (Exception ignored) {}
            }
        }
    }
}
