package com.ahmed.zenallinone;

import android.animation.ValueAnimator;
import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.net.Uri;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.text.DateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** Tools -> Currency, plus the compact Today card. */
public final class CurrencyScreen {
    private CurrencyScreen() {}

    /** Saved in-app choice ("en"/"ar"), loaded by Store; null follows the phone. */
    static volatile String language;

    static boolean arabic() {
        String saved = language;
        return "ar".equals(saved != null ? saved : Locale.getDefault().getLanguage());
    }

    private static String tr(String key) { return CurrencyLogic.tr(arabic(), key); }

    private static String savedAt(CurrencyLogic.Table t) {
        return tr("saved") + " " + DateFormat.getDateTimeInstance(
                DateFormat.MEDIUM, DateFormat.SHORT).format(new Date(t.fetchedAt));
    }

    private static String sourceLine(CurrencyLogic.Table t, String code) {
        CurrencyLogic.Rate r = t.rates.get(code);
        if (r == null) return code + ": \u2014";
        return code + ": " + r.source + (r.date.isEmpty() ? "" : " \u00b7 " + r.date);
    }

    public static Runnable build(final MainActivity a, LinearLayout root) {
        final Page p = new Page(a, root);
        p.create();
        CurrencyRepo.watch(root, p::update);
        if (CurrencyRepo.online(a.store) && CurrencyLogic.needsAutoRefresh(
                CurrencyRepo.cached(a.store), System.currentTimeMillis())) {
            p.fetch(false);
        }
        return () -> p.gone = true;
    }

    private static final class Page {
        final MainActivity a;
        final LinearLayout root;
        boolean gone;
        String from, to, error = "";
        List<String> favs;
        EditText amount;
        Button fromBtn, toBtn, toggle, refresh;
        TextView result, pair, status, source, syp, chartNote;
        LinearLayout favList, chips;
        Spark spark;
        double shown = Double.NaN;
        ValueAnimator anim;

        Page(MainActivity a, LinearLayout root) { this.a = a; this.root = root; }

        String pref(String k, String def) { return a.store.getString(k, def); }

        void create() {
            from = CurrencyLogic.allowed(pref("currency_from", "USD"), "USD");
            to = CurrencyLogic.allowed(pref("currency_to", "AED"), "AED");
            favs = CurrencyLogic.favorites(pref("currency_favs", null));
            root.setLayoutDirection(arabic()
                    ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
            root.addView(Ui.toolHeader(a, "currency", Ui.title(a, tr("title"))));
            root.addView(Ui.subtitle(a, tr("sub")));

            LinearLayout hero = Ui.card(a);
            hero.setBackground(Ui.glassTint(a, 28, Ui.TEAL));
            boolean wide = Ui.widthDp(a) > 600 && !Ui.largeFont(a);
            fromBtn = pickerButton(true);
            toBtn = pickerButton(false);
            Button swap = Art.pill(a, "\u21C5", 0, 0);
            swap.setTextSize(26);
            swap.setPadding(0, 0, 0, 0);
            swap.setContentDescription(tr("swap"));
            swap.setOnClickListener(v -> {
                v.animate().rotationBy(180).setDuration(350)
                        .setInterpolator(new android.view.animation.OvershootInterpolator()).start();
                choose(to, from);
            });
            LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(Ui.dp(a, 60), Ui.dp(a, 60));
            sp.gravity = Gravity.CENTER;
            sp.setMargins(Ui.dp(a, 10), Ui.dp(a, 10), Ui.dp(a, 10), Ui.dp(a, 10));
            LinearLayout pickers = wide ? Ui.row(a) : Ui.column(a);
            pickers.addView(fromBtn, wide ? Ui.weight(1) : Ui.matchWrap());
            pickers.addView(swap, sp);
            pickers.addView(toBtn, wide ? Ui.weight(1) : Ui.matchWrap());
            hero.addView(pickers);
            hero.addView(label(tr("amount")));
            amount = Ui.input(a, tr("amount"), false);
            amount.setInputType(InputType.TYPE_CLASS_NUMBER
                    | InputType.TYPE_NUMBER_FLAG_DECIMAL);
            amount.setTextSize(34);
            amount.setGravity(Gravity.CENTER);
            amount.setTextDirection(View.TEXT_DIRECTION_LTR);
            amount.setText(pref("currency_amount", "100"));
            amount.addTextChangedListener(new TextWatcher() {
                public void beforeTextChanged(CharSequence s, int st, int c, int af) {}
                public void onTextChanged(CharSequence s, int st, int b, int c) {}
                public void afterTextChanged(Editable e) {
                    a.store.putString("currency_amount", e.toString());
                    showResult();
                }
            });
            hero.addView(amount, Ui.matchWrap());
            result = Ui.text(a, "\u2014", 56, Ui.TEXT, true);
            result.setTextDirection(View.TEXT_DIRECTION_LTR);
            result.setGravity(Gravity.CENTER);
            result.setSingleLine(true);
            result.setAutoSizeTextTypeUniformWithConfiguration(24, 56, 1,
                    android.util.TypedValue.COMPLEX_UNIT_SP);
            hero.addView(result, Art.gap(a, -1, 0, 14, 0));
            result.getLayoutParams().height = Ui.dp(a, 84);
            pair = Ui.text(a, "", 15, Ui.MUTED, false);
            pair.setTextDirection(View.TEXT_DIRECTION_LTR);
            pair.setGravity(Gravity.CENTER);
            hero.addView(pair, Ui.matchWrap());
            root.addView(hero);
            chips = Ui.row(a);
            android.widget.HorizontalScrollView hs = Ui.scrollRow(a, chips);
            root.addView(hs, spaced());

            syp = Ui.text(a, "", 15, Ui.AMBER, true);
            syp.setBackground(Ui.glassTint(a, 18, Ui.AMBER));
            Ui.tile(syp);
            syp.setPadding(Ui.dp(a, 16), Ui.dp(a, 14), Ui.dp(a, 16), Ui.dp(a, 14));
            root.addView(syp, spaced());

            root.addView(Ui.sectionLabel(a, tr("favorites")));
            favList = Ui.card(a);
            root.addView(favList);

            LinearLayout chart = Ui.card(a);
            chart.addView(Ui.text(a, tr("chart"), 16, Ui.TEXT, true));
            spark = new Spark(a);
            chart.addView(spark, Ui.lp(-1, Ui.dp(a, 120)));
            chartNote = Ui.text(a, "", 13, Ui.MUTED, false);
            chart.addView(chartNote);
            root.addView(chart);

            LinearLayout info = Ui.card(a);
            status = Ui.text(a, "", 15, Ui.TEXT, true);
            info.addView(status);
            source = Ui.text(a, "", 13, Ui.MUTED, false);
            info.addView(source);
            refresh = Art.pill(a, tr("refresh"), 0, 0);
            refresh.setOnClickListener(v -> fetch(true));
            info.addView(refresh, Art.gap(a, -1, 0, 14, 0));
            info.addView(Ui.text(a, tr("optin"), 13, Ui.MUTED, false));
            info.addView(Ui.text(a, tr("cadence"), 13, Ui.MUTED, false));
            toggle = Art.pill(a, "", Ui.CARD2, Ui.TEXT);
            toggle.setOnClickListener(v -> {
                boolean on = !CurrencyRepo.online(a.store);
                a.store.putString(CurrencyRepo.K_ONLINE, on ? "1" : "0");
                error = "";
                CurrencyAuto.schedule(a);
                update();
                if (on) fetch(false);
            });
            info.addView(toggle, Art.gap(a, -1, 0, 12, 0));
            root.addView(info);

            // Required by ExchangeRate-API's open-access terms.
            TextView credit = Ui.text(a, arabic()
                    ? "الأسعار من Exchange Rate API\nRates By Exchange Rate API"
                    : "Rates By Exchange Rate API", 13, Ui.TEAL, false);
            credit.setPadding(0, Ui.dp(a, 14), 0, Ui.dp(a, 14));
            credit.setOnClickListener(v -> {
                try {
                    a.startActivity(new Intent(Intent.ACTION_VIEW,
                            Uri.parse("https://www.exchangerate-api.com")));
                } catch (Exception ignored) {}
            });
            root.addView(credit);
            update();
            loadChart();
        }

        LinearLayout.LayoutParams spaced() {
            LinearLayout.LayoutParams lp = Ui.matchWrap();
            lp.bottomMargin = Ui.dp(a, 16);
            return lp;
        }

        TextView label(String s) {
            TextView t = Ui.text(a, s, 13, Ui.MUTED, false);
            t.setPadding(0, Ui.dp(a, 12), 0, Ui.dp(a, 4));
            t.setGravity(Gravity.CENTER);
            return t;
        }

        Button pickerButton(final boolean isFrom) {
            Button b = Art.pill(a, "", Ui.CARD2, Ui.TEXT);
            b.setSingleLine(false);
            b.setMaxLines(2);
            b.setTextSize(19);
            b.setBackground(Art.ripple(a, Ui.glassBg(a, 20), Ui.R_CARD));
            b.setMinHeight(Ui.dp(a, 76));
            b.setOnClickListener(v -> pick(isFrom));
            return b;
        }

        CharSequence pickerText(String lead, String code) {
            String top = Art.flag(code) + "  " + code + "  \u25BE";
            android.text.SpannableString s = new android.text.SpannableString(
                    top + "\n" + lead + " \u00b7 " + CurrencyLogic.name(code, arabic()));
            s.setSpan(new android.text.style.RelativeSizeSpan(0.68f), top.length(), s.length(), 0);
            s.setSpan(new android.text.style.ForegroundColorSpan(Ui.MUTED), top.length(), s.length(), 0);
            return s;
        }

        void choose(String f, String t) {
            from = f;
            to = t;
            a.store.putString("currency_from", f);
            a.store.putString("currency_to", t);
            update();
            loadChart();
        }

        void fetch(boolean manual) {
            if (!CurrencyRepo.online(a.store)) return;
            final CurrencyLogic.Table before = CurrencyRepo.cached(a.store);
            final long was = before == null ? 0 : before.fetchedAt;
            boolean started = CurrencyRepo.refresh(a.store, () -> {
                if (gone) return;
                CurrencyLogic.Table now = CurrencyRepo.cached(a.store);
                error = now == null || now.fetchedAt == was ? tr("failed") : "";
                update();
                loadChart();
            });
            if (!started && manual) a.toast(tr("wait"));
            update();
        }

        void update() {
            boolean on = CurrencyRepo.online(a.store);
            CurrencyLogic.Table t = CurrencyRepo.cached(a.store);
            fromBtn.setText(pickerText(tr("from"), from));
            toBtn.setText(pickerText(tr("to"), to));
            toggle.setText(tr(on ? "disable" : "enable"));
            refresh.setVisibility(on ? View.VISIBLE : View.GONE);
            refresh.setEnabled(!CurrencyRepo.busy());
            refresh.setText(tr(CurrencyRepo.busy() ? "refreshing" : "refresh"));
            boolean stale = CurrencyLogic.isStale(t, System.currentTimeMillis());
            String head = t == null ? tr("none") : savedAt(t);
            if (stale) head += "\n" + tr("stale");
            if (!error.isEmpty()) head += "\n" + error;
            status.setText(head);
            status.setTextColor(stale || !error.isEmpty() ? Ui.AMBER : Ui.TEXT);
            source.setText(t == null ? "" : sourceLine(t, from) + "\n" + sourceLine(t, to));
            boolean hasSyp = "SYP".equals(from) || "SYP".equals(to) || favs.contains("SYP");
            CurrencyLogic.Rate r = t == null ? null : t.rates.get("SYP");
            syp.setText(tr("syp") + (r != null && r.oldUnit ? " " + tr("sypOld") : ""));
            syp.setVisibility(hasSyp ? View.VISIBLE : View.GONE);
            showResult();
        }

        void showResult() {
            if (result == null) return;
            CurrencyLogic.Table t = CurrencyRepo.cached(a.store);
            double rate = t == null ? Double.NaN : t.cross(from, to);
            double value = CurrencyLogic.parseAmount(amount.getText().toString()) * rate;
            pair.setText(Double.isNaN(rate) ? ""
                    : "1 " + from + " = " + CurrencyLogic.format(rate) + " " + to);
            if (anim != null) anim.cancel();
            if (Double.isNaN(value) || Double.isNaN(shown)) {
                result.setText(CurrencyLogic.format(value));
                shown = value;
            } else {
                final double start = shown, end = value;
                anim = ValueAnimator.ofFloat(0f, 1f);
                anim.setDuration(380);
                anim.addUpdateListener(va -> {
                    float f = va.getAnimatedFraction();
                    shown = f >= 1f ? end : start + (end - start) * f;
                    result.setText(CurrencyLogic.format(shown));
                });
                anim.start();
            }
            showFavorites(t);
        }

        void showFavorites(CurrencyLogic.Table t) {
            favList.removeAllViews();
            chips.removeAllViews();
            double n = CurrencyLogic.parseAmount(amount.getText().toString());
            boolean big = Ui.largeFont(a);
            for (final String code : favs) {
                boolean on = code.equals(to);
                Button chip = on ? Art.pill(a, Art.flag(code) + "  " + code, 0, 0)
                        : Art.pill(a, Art.flag(code) + "  " + code, Ui.CARD2, Ui.TEXT);
                chip.setSelected(on);
                chip.setOnClickListener(x -> choose(from, code));
                chips.addView(chip, Art.gap(a, -2, 0, 0, 10));

                if (favList.getChildCount() > 0) favList.addView(Ui.divider(a));
                LinearLayout row = Ui.row(a);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(0, Ui.dp(a, 12), 0, Ui.dp(a, 12));
                row.addView(Art.badge(a, code, 44));
                LinearLayout names = Ui.column(a);
                names.addView(Ui.text(a, code, 17, Ui.TEXT, true));
                names.addView(Ui.text(a, CurrencyLogic.name(code, arabic()), 13, Ui.MUTED, false));
                row.addView(names, Ui.weight(1));
                double v = t == null ? Double.NaN : n * t.cross(from, code);
                TextView tv = Ui.text(a, CurrencyLogic.format(v), 22, on ? Ui.TEAL : Ui.TEXT, true);
                tv.setTextDirection(View.TEXT_DIRECTION_LTR);
                if (big) names.addView(tv);
                else row.addView(tv);
                if (t != null) names.addView(Ui.text(a, sourceLine(t, code)
                        + ("SYP".equals(code) ? " \u26A0" : ""), 11, Ui.FAINT, false));
                row.setOnClickListener(x -> choose(from, code));
                Ui.pressFeedback(row);
                favList.addView(row, Ui.matchWrap());
            }
        }

        void loadChart() {
            spark.set(null);
            final String f = from, t = to;
            if (!CurrencyRepo.online(a.store) || !CurrencyLogic.chartable(f, t)) {
                chartNote.setText(tr("nochart"));
                return;
            }
            chartNote.setText(tr("loading"));
            CurrencyRepo.series(a.store, f, t, points -> {
                if (gone || !f.equals(from) || !t.equals(to)) return;
                boolean ok = points.size() >= 2;
                spark.set(ok ? points : null);
                chartNote.setText(ok ? f + "/" + t + " \u00b7 "
                        + CurrencyLogic.format(points.get(0)) + " \u2192 "
                        + CurrencyLogic.format(points.get(points.size() - 1))
                        + " \u00b7 " + CurrencyLogic.SRC_FRANKFURTER : tr("nochart"));
            });
        }

        void pick(final boolean isFrom) {
            final CurrencyLogic.Table t = CurrencyRepo.cached(a.store);
            final java.util.Set<String> codes = new java.util.TreeSet<>(favs);
            if (t != null) codes.addAll(t.rates.keySet());
            java.util.Collections.addAll(codes, CurrencyLogic.DEFAULT_FAVS);
            LinearLayout content = Ui.column(a);
            content.setLayoutDirection(root.getLayoutDirection());
            final EditText q = Ui.input(a, tr("search"), false);
            content.addView(q);
            final LinearLayout list = Ui.column(a);
            ScrollView sc = new ScrollView(a);
            sc.addView(list);
            content.addView(sc, Ui.lp(-1, Ui.dp(a, 340)));
            final Dialog d = GlassDialog.custom(a, content);
            final Runnable[] fill = new Runnable[1];
            fill[0] = () -> {
                list.removeAllViews();
                List<String> found = CurrencyLogic.search(
                        codes, q.getText().toString(), favs);
                if (found.isEmpty()) {
                    list.addView(Ui.text(a, tr("noMatch"), 15, Ui.MUTED, false));
                }
                for (final String code : found) {
                    LinearLayout row = Ui.row(a);
                    Button name = Art.pill(a, Art.flag(code) + "  " + code + " \u00b7 "
                            + CurrencyLogic.name(code, arabic()), Ui.CARD2, Ui.TEXT);
                    name.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
                    name.setOnClickListener(v -> {
                        d.dismiss();
                        choose(isFrom ? code : from, isFrom ? to : code);
                    });
                    row.addView(name, Art.gap(a, 0, 1, 0, 10));
                    row.setPadding(0, Ui.dp(a, 4), 0, 0);
                    final boolean fav = favs.contains(code);
                    Button star = Art.pill(a, fav ? "\u2605" : "\u2606", Ui.CARD2, fav ? Ui.AMBER : Ui.MUTED);
                    star.setContentDescription(tr(fav ? "delFav" : "addFav") + " " + code);
                    star.setOnClickListener(v -> {
                        if (!favs.remove(code)) favs.add(code);
                        a.store.putString("currency_favs",
                                android.text.TextUtils.join(",", favs));
                        update();
                        fill[0].run();
                    });
                    row.addView(star);
                    list.addView(row);
                }
            };
            q.addTextChangedListener(new TextWatcher() {
                public void beforeTextChanged(CharSequence s, int st, int c, int af) {}
                public void onTextChanged(CharSequence s, int st, int b, int c) {}
                public void afterTextChanged(Editable e) { fill[0].run(); }
            });
            fill[0].run();
        }
    }

    /** Compact Today tile: saved pair and rate; opens the full screen. */
    static LinearLayout todayCard(final MainActivity a) {
        final String from = CurrencyLogic.allowed(
                a.store.getString("currency_from", "USD"), "USD");
        final String to = CurrencyLogic.allowed(
                a.store.getString("currency_to", "AED"), "AED");
        LinearLayout card = Ui.card(a);
        card.setBackground(Art.ripple(a, Ui.glassTint(a, 28, Ui.TEAL), Ui.R_CARD));
        card.setLayoutDirection(arabic()
                ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        LinearLayout head = Ui.row(a);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(Art.badge(a, from, 40));
        head.addView(Art.badge(a, to, 40));
        head.addView(Ui.text(a, tr("title"), 16, Ui.TEXT, true), Ui.weight(1));
        card.addView(head);
        final TextView value = Ui.text(a, "", 32, Ui.TEXT, true);
        value.setPadding(0, Ui.dp(a, 12), 0, Ui.dp(a, 8));
        value.setTextDirection(View.TEXT_DIRECTION_LTR);
        card.addView(value);
        final TextView note = Ui.text(a, "", 13, Ui.MUTED, false);
        card.addView(note);
        final Runnable show = () -> {
            CurrencyLogic.Table t = CurrencyRepo.cached(a.store);
            double r = t == null ? Double.NaN : t.cross(from, to);
            value.setText(Double.isNaN(r) ? from + " \u2192 " + to
                    : "1 " + from + " = " + CurrencyLogic.format(r) + " " + to);
            String s = t == null ? tr("open") : savedAt(t) + "\n" + sourceLine(t, to);
            if ("SYP".equals(from) || "SYP".equals(to)) s += "\n" + tr("syp");
            if (CurrencyLogic.isStale(t, System.currentTimeMillis())) s += "\n" + tr("stale");
            note.setText(s);
        };
        show.run();
        CurrencyRepo.watch(card, show);
        if (CurrencyRepo.online(a.store) && CurrencyLogic.needsAutoRefresh(
                CurrencyRepo.cached(a.store), System.currentTimeMillis())) {
            CurrencyRepo.refresh(a.store, show);
        }
        card.setClickable(true);
        card.setOnClickListener(v -> a.openSub("today", CurrencyScreen::build));
        Ui.pressFeedback(card);
        return card;
    }

    /** Thirty-day line, no axes: the end values are written underneath. */
    static final class Spark extends View {
        private List<Double> points;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();

        Spark(Context c) {
            super(c);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setStrokeWidth(Ui.dp(c, 3));
        }

        void set(List<Double> p) { points = p; invalidate(); }

        @Override
        protected void onDraw(Canvas cv) {
            if (points == null || points.size() < 2) return;
            double min = points.get(0), max = min;
            for (double v : points) { min = Math.min(min, v); max = Math.max(max, v); }
            float pad = paint.getStrokeWidth() * 2;
            float w = getWidth() - 2 * pad, h = getHeight() - 2 * pad;
            path.rewind();
            for (int i = 0; i < points.size(); i++) {
                float x = pad + w * i / (points.size() - 1);
                float y = max == min ? pad + h / 2
                        : (float) (pad + h * (max - points.get(i)) / (max - min));
                if (i == 0) path.moveTo(x, y); else path.lineTo(x, y);
            }
            paint.setColor(Ui.TEAL);
            cv.drawPath(path, paint);
        }
    }
}
