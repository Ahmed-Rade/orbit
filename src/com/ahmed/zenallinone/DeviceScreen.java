package com.ahmed.zenallinone;

import android.text.TextUtils;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** Device status: glass section cards, copy/share, quiet in-place refresh. */
public final class DeviceScreen {
    private DeviceScreen() {}

    public static Runnable build(final MainActivity a, LinearLayout root) {
        root.setLayoutDirection(Ui.dir());
        root.addView(Ui.toolHeader(a, "device", Ui.title(a, SettingsScreen.t("Device", "الجهاز"))));
        root.addView(Ui.subtitle(a,
                SettingsScreen.t("Full status and info for this device. No sketchy permissions needed.", "الحالة الكاملة ومعلومات هذا الجهاز، دون أي أذونات مريبة.")));

        final List<String[]>[] rowsHolder = new List[]{DeviceReport.collect(a)};

        Button copy = Ui.button(a, SettingsScreen.t("Copy full report", "نسخ التقرير الكامل"), true);
        LinearLayout.LayoutParams clp = Ui.matchWrap();
        copy.setMinHeight(Ui.dp(a, 60)); // min, not fixed: font-scale safe
        clp.bottomMargin = Ui.dp(a, 12);
        copy.setLayoutParams(clp);
        copy.setTextSize(17);
        copy.setSingleLine(true);
        copy.setEllipsize(TextUtils.TruncateAt.END);
        copy.setOnClickListener(v ->
                a.copyText("device report", DeviceReport.toPlainText(rowsHolder[0])));
        root.addView(copy);

        LinearLayout btnRow = Ui.row(a);
        // Refresh: icon + label in a glass pill, debounced, never toasts.
        final LinearLayout refresh = Ui.row(a);
        refresh.setGravity(Gravity.CENTER);
        refresh.setBackground(Ui.glassBg(a, 16));
        final android.view.View refreshIcon = Icons.make(a, "refresh", Ui.TEAL, 20);
        refresh.addView(refreshIcon);
        TextView refreshLabel = Ui.text(a, SettingsScreen.t("  Refresh", "  تحديث"), 15, Ui.TEXT, true);
        refreshLabel.setSingleLine(true);
        refreshLabel.setEllipsize(TextUtils.TruncateAt.END);
        refresh.addView(refreshLabel);
        LinearLayout.LayoutParams rlp = Ui.weight(1f);
        refresh.setMinimumHeight(Ui.dp(a, 54));
        rlp.rightMargin = Ui.dp(a, 12);
        refresh.setLayoutParams(rlp);
        refresh.setClickable(true);
        Ui.pressFeedback(refresh);
        btnRow.addView(refresh);

        Button share = Ui.button(a, SettingsScreen.t("Share report", "مشاركة التقرير"), false);
        share.setSingleLine(true);
        share.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams slp = Ui.weight(1f);
        share.setMinHeight(Ui.dp(a, 54));
        share.setLayoutParams(slp);
        share.setOnClickListener(v -> a.shareText(DeviceReport.toPlainText(rowsHolder[0])));
        btnRow.addView(share);
        root.addView(btnRow);

        final TextView updated = Ui.text(a, SettingsScreen.t("Updated ", "آخر تحديث:") + timeNow(), 12, Ui.FAINT, false);
        updated.setGravity(Gravity.CENTER);
        updated.setPadding(0, Ui.dp(a, 10), 0, Ui.dp(a, 6));
        root.addView(updated);

        final LinearLayout sections = Ui.column(a);
        root.addView(sections);
        fillSections(a, sections, rowsHolder[0]);

        final long[] lastRefresh = {0};
        final boolean[] collecting = {false};
        refresh.setOnClickListener(v -> {
            long now = System.currentTimeMillis();
            if (collecting[0] || now - lastRefresh[0] < 800) return; // debounce
            lastRefresh[0] = now;
            collecting[0] = true;
            try {
                rowsHolder[0] = DeviceReport.collect(a);
                // Crossfade ONLY the sections (spring, via Ui/Motion);
                // header/buttons/updated stamp stay put and the
                // entrance stagger above never replays on refresh.
                final java.util.List<String[]> fresh = rowsHolder[0];
                Ui.crossfade(() -> fillSections(a, sections, fresh),
                        0, sections);
                updated.setText(SettingsScreen.t("Updated ", "آخر تحديث:") + timeNow());
            } finally {
                collecting[0] = false;
            }
        });
        Ui.stagger(root);
        return null;
    }

    private static String timeNow() {
        return new SimpleDateFormat("HH:mm:ss", Locale.ENGLISH).format(new Date());
    }

    private static void fillSections(MainActivity a, LinearLayout box, List<String[]> rows) {
        box.removeAllViews();
        // At large system font scales side-by-side label/value columns get
        // too narrow (labels wrap letter-by-letter). Stack instead: label
        // on its own single line, value full-width below it, wrapping.
        boolean stacked = a.getResources().getConfiguration().fontScale >= 1.25f;
        LinearLayout card = null;
        boolean firstRowInCard = true;
        for (String[] r : rows) {
            if (r[0].startsWith("##")) {
                box.addView(Ui.sectionLabel(a, DeviceReport.tr(r[0].substring(2))));
                card = Ui.card(a);
                card.setPadding(Ui.dp(a, 18), Ui.dp(a, 10), Ui.dp(a, 18), Ui.dp(a, 10));
                box.addView(card);
                firstRowInCard = true;
            } else if (card != null) {
                if (!firstRowInCard) {
                    android.view.View div = new android.view.View(a);
                    div.setBackgroundColor(Ui.STROKE); // theme-aware hairline
                    card.addView(div, new LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            Math.max(1, Ui.dp(a, 1))));
                }
                firstRowInCard = false;
                TextView label = Ui.text(a, DeviceReport.tr(r[0]), 14, Ui.MUTED, false);
                label.setSingleLine(true);
                label.setEllipsize(TextUtils.TruncateAt.END);
                TextView value = Ui.text(a, DeviceReport.tr(r[1]), 14,
                        "Unavailable".equals(r[1]) ? Ui.FAINT : Ui.TEXT, true);
                // Values wrap (fingerprints, sensor lists); never ellipsize
                // away device data the user may copy from the report.
                value.setSingleLine(false);
                if (stacked) {
                    LinearLayout col = Ui.column(a);
                    col.setPadding(0, Ui.dp(a, 8), 0, Ui.dp(a, 8));
                    col.addView(label, Ui.matchWrap());
                    LinearLayout.LayoutParams vlp = Ui.matchWrap();
                    vlp.topMargin = Ui.dp(a, 2);
                    col.addView(value, vlp);
                    card.addView(col);
                } else {
                    LinearLayout row = Ui.row(a);
                    row.setGravity(Gravity.TOP);
                    row.setPadding(0, Ui.dp(a, 8), 0, Ui.dp(a, 8));
                    row.addView(label, Ui.weight(1f));
                    value.setGravity(Gravity.END);
                    LinearLayout.LayoutParams vlp = Ui.weight(1.25f);
                    vlp.leftMargin = Ui.dp(a, 14);
                    row.addView(value, vlp);
                    card.addView(row);
                }
            }
        }
    }
}
