package com.ahmed.zenallinone;

import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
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

    /** English | العربية; each choice is written in its own language. */
    private static LinearLayout languageCard(final MainActivity a) {
        LinearLayout card = Ui.card(a);
        card.addView(Ui.text(a, "Language \u00b7 اللغة", 16, Ui.TEXT, true));
        LinearLayout row = Ui.row(a);
        String[][] options = {{"en", "English"}, {"ar", "العربية"}};
        for (final String[] option : options) {
            boolean selected = "ar".equals(option[0]) == CurrencyScreen.arabic();
            Button chip = Ui.chip(a, option[1], selected);
            chip.setSelected(selected);
            chip.setOnClickListener(v -> a.switchLanguage(option[0]));
            row.addView(chip);
        }
        LinearLayout.LayoutParams lp = Ui.matchWrap();
        lp.topMargin = Ui.dp(a, 10);
        card.addView(row, lp);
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
        LinearLayout card = Ui.card(a);
        card.setBackground(Ui.glassTint(a, 22, Ui.AMBER));
        card.addView(Ui.text(a, t("Alarm reliability", "موثوقية المنبّه"), 16, Ui.TEXT, true));
        card.addView(Ui.text(a, t("Tap a row to open its system setting.",
                "اضغط على أي بند لفتح إعداده في النظام."), 14, Ui.MUTED, false));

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
        row.addView(Ui.text(a, "\u203a", 22, Ui.FAINT, true));
        row.setClickable(true);
        row.setFocusable(true);
        row.setContentDescription(name + ", " + (ok ? yes : no));
        row.setOnClickListener(v -> open(a, target));
        Ui.pressFeedback(row);
        LinearLayout.LayoutParams lp = Ui.matchWrap();
        lp.topMargin = Ui.dp(a, 10);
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
