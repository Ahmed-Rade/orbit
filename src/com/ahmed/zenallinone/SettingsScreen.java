package com.ahmed.zenallinone;

import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.net.Uri;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;

/** Settings tab: name, appearance, Today, widgets, alarm reliability, backup. */
public final class SettingsScreen {
    private SettingsScreen() {}

    static String t(String en, String ar) {
        return CurrencyScreen.arabic() ? ar : en;
    }

    private static boolean focusAlarm;

    /** The next Settings build opens scrolled to the alarm settings. */
    static void showAlarmSettings() {
        focusAlarm = true;
    }

    public static Runnable build(final MainActivity a, LinearLayout root) {
        root.setLayoutDirection(CurrencyScreen.arabic()
                ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        root.addView(Ui.title(a, t("Settings", "الإعدادات")));
        root.addView(Ui.subtitle(a, t("Make Orbit yours.", "اجعل Orbit على ذوقك.")));
        root.addView(ToolsScreens.profileCard(a));
        View appearance = ToolsScreens.appearanceCard(a);
        root.addView(appearance);
        Tour.mark(appearance, "tools.appearance");
        root.addView(languageCard(a));
        root.addView(soundsCard(a));
        root.addView(ToolsScreens.customizeTodayCard(a));
        View widgets = Widgets.buildWidgetStyleCard(a);
        root.addView(widgets);
        Tour.mark(widgets, "tools.widgets");
        View alarms = reliabilityCard(a);
        root.addView(alarms);
        Tour.mark(alarms, "settings.alarms");
        if (focusAlarm) {
            focusAlarm = false;
            scrollToOnce(alarms);
        }
        View backup = ToolsScreens.backupCard(a);
        root.addView(backup);
        Tour.mark(backup, "tools.backup");
        TextView credit = Ui.text(a, "Orbit \u00b7 Ahmed Radi", 12, Ui.FAINT, false);
        credit.setGravity(Gravity.CENTER);
        credit.setPadding(0, Ui.dp(a, 8), 0, Ui.dp(a, 8));
        root.addView(credit, Ui.matchWrap());
        Ui.stagger(root);
        return null;
    }

    /** App sounds on/off. Alarms and timers have their own settings. */
    private static LinearLayout soundsCard(final MainActivity a) {
        LinearLayout card = Ui.settingsCard(a, Ui.TEAL);
        card.addView(Ui.settingsHeader(a, "sound", Ui.TEAL,
                t("Sounds", "الأصوات"),
                t("Soft sounds for launch, tabs, saves and finished tasks.",
                        "أصوات هادئة عند التشغيل والتنقل والحفظ وإنجاز المهام.")));
        card.addView(Ui.spacer(a, 16));

        Switch sw = new Switch(a);
        sw.setText(t("App sounds", "أصوات التطبيق"));
        sw.setTextColor(Ui.TEXT);
        sw.setTextSize(15);
        sw.setMinHeight(Ui.dp(a, 48));
        sw.setChecked(a.store.getBool(SoundFx.KEY, true));
        sw.setThumbTintList(new ColorStateList(
                new int[][]{{android.R.attr.state_checked}, {}},
                new int[]{Ui.TEAL, Ui.FAINT}));
        sw.setTrackTintList(new ColorStateList(
                new int[][]{{android.R.attr.state_checked}, {}},
                new int[]{(Ui.TEAL & 0x00FFFFFF) | 0x6E000000, Ui.STROKE}));
        sw.setOnCheckedChangeListener((v, on) -> {
            a.store.putBool(SoundFx.KEY, on);
            a.refreshDockClicks();
            if (on) SoundFx.play(SoundLogic.SAVE); // a taste of the family
        });
        card.addView(sw, Ui.matchWrap());
        card.addView(Ui.text(a,
                t("Uses media volume. Quiet on silent, vibrate and Do Not Disturb. "
                        + "Alarms and timers are not affected.",
                        "تعمل بمستوى صوت الوسائط، وتصمت في الوضع الصامت والاهتزاز وعدم الإزعاج. "
                        + "لا تتأثر المنبّهات والمؤقّتات."),
                12, Ui.FAINT, false));
        return card;
    }

    /** English | العربية; each choice is written in its own language. */
    private static LinearLayout languageCard(final MainActivity a) {
        LinearLayout card = Ui.settingsCard(a, Ui.PINK);
        card.addView(Ui.settingsHeader(a, "globe", Ui.PINK,
                "Language \u00b7 اللغة",
                t("English is on", "العربية مفعّلة")));
        card.addView(Ui.spacer(a, 16));

        // Equal halves; large font stacks them full-width, like Backup.
        boolean large = Ui.largeFont(a);
        LinearLayout row = large ? Ui.column(a) : Ui.row(a);
        String[][] options = {{"en", "English"}, {"ar", "العربية"}};
        for (int i = 0; i < options.length; i++) {
            final String code = options[i][0];
            boolean selected = "ar".equals(code) == CurrencyScreen.arabic();
            Button option = Ui.button(a, options[i][1], false);
            option.setTextColor(selected ? Ui.ON_ACCENT : Ui.MUTED);
            option.setBackground(selected
                    ? Ui.shape(Ui.TEAL, Ui.R_CONTROL, a)
                    : Ui.glassBg(a, Ui.R_CONTROL));
            option.setSelected(selected);
            option.setOnClickListener(v -> a.switchLanguage(code));
            LinearLayout.LayoutParams lp = large ? Ui.matchWrap() : Ui.weight(1f);
            if (i < options.length - 1) {
                if (large) lp.bottomMargin = Ui.dp(a, 10);
                else lp.setMarginEnd(Ui.dp(a, 10));
            }
            row.addView(option, lp);
        }
        card.addView(row);
        return card;
    }

    /** After first layout, scrolls the enclosing page to the card. */
    private static void scrollToOnce(final View target) {
        target.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override
            public void onLayoutChange(View v, int l, int t, int r, int b,
                                       int ol, int ot, int or, int ob) {
                v.removeOnLayoutChangeListener(this);
                v.post(() -> {
                    int y = 0;
                    View at = v;
                    while (at.getParent() instanceof View
                            && !(at instanceof android.widget.ScrollView)) {
                        y += at.getTop();
                        at = (View) at.getParent();
                    }
                    if (at instanceof android.widget.ScrollView) {
                        at.scrollTo(0, y);
                    }
                });
            }
        });
    }

    /** Read-only statuses; every row opens the matching system screen. */
    private static LinearLayout reliabilityCard(final MainActivity a) {
        LinearLayout card = Ui.settingsCard(a, Ui.AMBER);
        card.addView(Ui.settingsHeader(a, "alarm", Ui.AMBER,
                t("Alarm reliability", "موثوقية المنبّه"),
                t("Tap a row to open its system setting.",
                        "اضغط على أي بند لفتح إعداده في النظام.")));
        card.addView(Ui.spacer(a, 16));

        NotificationManager nm = (NotificationManager)
                a.getSystemService(Context.NOTIFICATION_SERVICE);
        boolean notify = Reminders.notificationsAllowed(a)
                && nm != null && nm.areNotificationsEnabled();

        row(a, card, t("Notifications", "الإشعارات"),
                t("Needed to show reminders and alarms", "لازمة لإظهار التذكيرات والمنبّهات"),
                notify, t("Allowed", "مسموح"), t("Blocked", "محظور"),
                Reminders.notificationSettingsIntent(a));
        row(a, card, t("Exact alarms", "المنبّهات الدقيقة"),
                t("Keeps timed reminders on the minute", "لوصول التذكيرات في وقتها بالدقيقة"),
                Reminders.canScheduleExactAlarms(a),
                t("Allowed", "مسموح"), t("Not allowed", "غير مسموح"),
                Reminders.exactAlarmSettingsIntent(a));
        boolean exempt = Reminders.isIgnoringBatteryOptimizations(a);
        row(a, card, t("Battery optimization", "تحسين البطارية"),
                t("Turn it off so the phone does not delay alarms",
                        "أوقفه حتى لا يؤخّر الهاتف المنبّهات"),
                exempt, t("Off for Orbit", "متوقف لـ Orbit"), t("On", "مفعّل"),
                exempt ? Reminders.batteryOptimizationListIntent()
                        : Reminders.batteryOptimizationIntent(a));
        row(a, card, t("Full-screen alarms", "منبّه بملء الشاشة"),
                t("Lets a ringing alarm take over the screen", "ليظهر المنبّه فوق الشاشة عند الرنين"),
                Reminders.canUseFullScreenIntent(a),
                t("Allowed", "مسموح"), t("Not allowed", "غير مسموح"),
                Reminders.fullScreenIntentSettingsIntent(a));
        return card;
    }

    private static void row(final MainActivity a, LinearLayout card, String name,
                            String why, boolean ok, String yes, String no,
                            final Intent target) {
        LinearLayout row = Ui.row(a);
        row.setBackground(Ui.glassBg(a, Ui.R_CONTROL));
        int p = Ui.dp(a, 14);
        row.setPadding(p, p, p, p);
        row.setMinimumHeight(Ui.dp(a, 56));
        // Stacked text: nothing is squeezed at large font.
        LinearLayout text = Ui.column(a);
        text.addView(Ui.text(a, name, 15, Ui.TEXT, true));
        text.addView(Ui.text(a, why, 13, Ui.MUTED, false));
        String status = (ok ? "\u2713 " : "! ") + (ok ? yes : no);
        text.addView(Ui.text(a, status, 13, ok ? Ui.GREEN : Ui.AMBER, true));
        row.addView(text, Ui.weight(1f));
        row.addView(Ui.text(a, "\u203a", 22, Ui.SUBTLE, true));
        row.setClickable(true);
        row.setFocusable(true);
        row.setContentDescription(name + ", " + (ok ? yes : no));
        row.setOnClickListener(v -> open(a, target));
        Ui.pressFeedback(row);
        LinearLayout.LayoutParams lp = Ui.matchWrap();
        // The first row follows the header spacer directly (child 2).
        lp.topMargin = card.getChildCount() == 2 ? 0 : Ui.dp(a, 10);
        card.addView(row, lp);
    }

    /** Opens the target, or Orbit's app-info page where the OS lacks it. */
    private static void open(MainActivity a, Intent target) {
        if (target != null) {
            try { a.startActivity(target); return; }
            catch (Exception ignored) {}
        }
        try {
            a.startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:" + a.getPackageName())));
        } catch (Exception e) {
            a.toast(t("Couldn't open system settings", "تعذّر فتح إعدادات النظام"));
        }
    }
}
