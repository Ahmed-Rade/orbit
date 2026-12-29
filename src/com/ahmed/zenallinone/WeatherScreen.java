package com.ahmed.zenallinone;

import android.Manifest;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.animation.ObjectAnimator;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.*;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Tools -> Weather, plus the Today card. Data: Open-Meteo (no key). */
public final class WeatherScreen {
    private WeatherScreen() {}

    private static final String K_PLACE = "weather_place", K_CACHE = "weather_cache",
            K_AT = "weather_at", K_CACHE_PLACE = "weather_cache_place", K_F = "weather_f",
            K_PREV = "weather_prev";
    private static final int WHITE = 0xFFFFFFFF, SOFT = 0xE6FFFFFF;
    private static final ExecutorService IO = Executors.newFixedThreadPool(2);
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private static boolean ar() { return CurrencyScreen.arabic(); }
    private static String tr(String k) { return WeatherLogic.tr(ar(), k); }
    private static String place(Store s) { return s.getString(K_PLACE, WeatherLogic.AJMAN); }
    /** Places are "lat|lon|name"; a southern-hemisphere moon is lit on the other side. */
    private static boolean south(Store s) { return place(s).startsWith("-"); }
    private static String name(String place) {
        String n = place.split("\\|", 3)[2];
        if (n.isEmpty()) return tr("ajman");
        return n.equals("*") ? tr("mine") : n;
    }
    /** Cache only counts for the place it was fetched for. */
    private static WeatherLogic.Forecast cached(Store s) {
        if (!place(s).equals(s.getString(K_CACHE_PLACE, ""))) return null;
        return WeatherLogic.parse(s.getString(K_CACHE, ""));
    }
    private static boolean stale(Store s) {
        return System.currentTimeMillis() - s.getLong(K_AT, 0) > WeatherLogic.STALE_MS;
    }

    interface Body { void done(String body); }

    private static void get(final String url, final Body cb) {
        IO.execute(() -> {
            String out = null;
            try {
                HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
                try {
                    c.setConnectTimeout(8000);
                    c.setReadTimeout(8000);
                    if (c.getResponseCode() != 200) throw new IOException("HTTP");
                    try (InputStream in = c.getInputStream()) {
                        ByteArrayOutputStream b = new ByteArrayOutputStream();
                        byte[] buf = new byte[8192];
                        for (int n; (n = in.read(buf)) > 0;) {
                            b.write(buf, 0, n);
                            if (b.size() > 1_000_000) throw new IOException("too large");
                        }
                        out = b.toString("UTF-8");
                    }
                } finally { c.disconnect(); }
            } catch (Exception ignored) {}
            final String body = out;
            MAIN.post(() -> cb.done(body));
        });
    }

    private static void fetch(final Store s, final Runnable ok, final Runnable fail) {
        final String p = place(s);
        get(WeatherLogic.forecastUrl(p), body -> {
            if (!p.equals(place(s))) return;   // city changed meanwhile
            if (body == null || WeatherLogic.parse(body) == null) { fail.run(); return; }
            s.putString(K_CACHE, body);
            s.putString(K_CACHE_PLACE, p);
            s.putLong(K_AT, System.currentTimeMillis());
            ok.run();
        });
    }

    // ---- Animated sky: one instance per surface, colours cross-fade ----
    private static final class Sky extends Drawable implements Runnable {
        private int[] from, to;
        private long changed;
        private int kind;
        private boolean day;
        private final float radius, u;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        private final RectF r = new RectF();
        private final Path clip = new Path();
        private LinearGradient base;
        private float baseW, baseH;
        private int baseTop, baseMid;

        /** cornerDp 32 for the Today card, 0 for the full-screen page. */
        Sky(Context c, WeatherLogic.Forecast f, int cornerDp) {
            radius = Ui.dp(c, cornerDp);
            u = Ui.dp(c, 1);
            update(f);
        }

        /** New weather on the same drawable, so the surface never blinks. */
        void update(WeatherLogic.Forecast f) {
            boolean golden = false;
            kind = f == null ? WeatherLogic.CLEAR : WeatherLogic.kind(f.code);
            day = f == null || f.day;
            if (f != null) {
                SimpleDateFormat t = new SimpleDateFormat("HH:mm", Locale.US);
                t.setTimeZone(TimeZone.getTimeZone("UTC"));
                golden = WeatherLogic.golden(t.format(new Date(System.currentTimeMillis()
                        + f.offsetSec * 1000L)), f.days.get(0).sunrise, f.days.get(0).sunset);
            }
            int[] next = Ui.DARK ? WeatherLogic.sky(kind, day, golden)
                    : WeatherLogic.lightSky(kind, day, golden);
            from = to == null ? next : now();
            to = next;
            changed = SystemClock.uptimeMillis();
            invalidateSelf();
        }
        private int[] now() {
            float t = !ValueAnimator.areAnimatorsEnabled() ? 1
                    : Math.min(1, (SystemClock.uptimeMillis() - changed) / 700f);
            android.animation.ArgbEvaluator e = new android.animation.ArgbEvaluator();
            return new int[]{(int) e.evaluate(t, from[0], to[0]), (int) e.evaluate(t, from[1], to[1])};
        }
        /** Paint alpha also scales a shader, and stars and rain leave it low. */
        private void opaque() {
            if (!Ui.DARK) p.setColor(0xFF000000);
        }
        private void glow(Canvas cv, float x, float y, float r, int color) {
            opaque();
            p.setShader(new RadialGradient(x, y, r, color, color & 0x00FFFFFF, Shader.TileMode.CLAMP));
            cv.drawCircle(x, y, r, p);
            p.setShader(null);
        }

        private static int fade(int color, float k) {
            return (Math.round((color >>> 24) * k) << 24) | (color & 0x00FFFFFF);
        }

        @Override public void draw(Canvas cv) {
            r.set(getBounds());
            float w = r.width(), h = r.height();
            if (w <= 0 || h <= 0) return;
            boolean move = ValueAnimator.areAnimatorsEnabled();
            float t = move ? SystemClock.uptimeMillis() / 1000f : 0;
            int[] c = now();
            if (w != baseW || h != baseH) {
                clip.rewind();
                clip.addRoundRect(r, radius, radius, Path.Direction.CW);
            }
            cv.save();
            cv.clipPath(clip);
            opaque();
            if (base == null || h != baseH || c[0] != baseTop || c[1] != baseMid) {
                base = new LinearGradient(0, 0, 0, Math.min(h, 900 * u),
                        new int[]{c[0], c[1], c[0]}, new float[]{0, 0.55f, 1}, Shader.TileMode.CLAMP);
                baseTop = c[0];
                baseMid = c[1];
            }
            baseW = w;
            baseH = h;
            p.setShader(base);
            cv.drawRect(r, p);
            p.setShader(null);
            boolean wet = kind == WeatherLogic.RAIN || kind == WeatherLogic.STORM;
            float breathe = 1 + 0.07f * (float) Math.sin(t * 0.8f);
            // Light theme: quieter glows and particles behind the text.
            float soft = Ui.DARK ? 1f : 0.5f;
            if (kind == WeatherLogic.CLEAR && day) {
                glow(cv, w * 0.85f, 60 * u, 190 * u * breathe, fade(0x55FFE29A, soft));
                glow(cv, w * 0.05f, 420 * u, 220 * u, fade(0x2266E0FF, soft));
            } else if (!day) {
                glow(cv, w * 0.8f, 90 * u, 150 * u * breathe, fade(0x33B8C4FF, soft));
                for (int i = 0; i < 60 && !wet; i++) {
                    p.setColor(fade(((int) (80 + 70 * Math.sin(t * 1.3 + i)) << 24) | 0xFFFFFF, soft));
                    cv.drawCircle((i * 97 % 101) / 101f * w, (i * 53 % 89) / 89f * Math.min(h, 700 * u),
                            (i % 7 == 0 ? 1.8f : 1f) * u, p);
                }
            }
            if (kind != WeatherLogic.CLEAR) {
                for (int i = 0; i < 9; i++) {
                    float span = w + 320 * u;
                    float x = (i * 0.31f * w + t * (5 + i % 4 * 3) * u) % span - 160 * u;
                    glow(cv, x, (40 + i * 85) * u, (110 + i % 3 * 35) * u, fade(0x1CFFFFFF, soft));
                }
            }
            if (wet || kind == WeatherLogic.SNOW) {
                for (int i = 0; i < 90; i++) {
                    float depth = 0.5f + (i % 3) * 0.25f;
                    float x = (i * 97 % 101) / 101f * w, y0 = (i * 53 % 89) / 89f * h;
                    p.setColor(fade(((int) (110 * depth) << 24) | 0xFFFFFF, soft));
                    if (wet) {
                        float y = (y0 + t * 520 * depth * u) % h;
                        p.setStrokeWidth(1.6f * depth * u);
                        cv.drawLine(x, y, x - 4 * u * depth, y + 18 * u * depth, p);
                    } else {
                        cv.drawCircle(x + (float) Math.sin(t + i) * 10 * u,
                                (y0 + t * 40 * depth * u) % h, 3 * u * depth, p);
                    }
                }
            }
            cv.restore();
            if (move && isVisible()) {
                unscheduleSelf(this);
                scheduleSelf(this, SystemClock.uptimeMillis() + 33);
            }
        }
        @Override public void run() { invalidateSelf(); }
        @Override public boolean setVisible(boolean v, boolean restart) {
            boolean was = super.setVisible(v, restart);
            if (!v) unscheduleSelf(this); else invalidateSelf();
            return was;
        }
        @Override public void setAlpha(int a) {}
        @Override public void setColorFilter(ColorFilter f) {}
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    private static TextView white(Context c, String s, float sp, boolean bold) {
        TextView t = Ui.text(c, s, sp, bold ? WHITE : SOFT, false);
        t.setTypeface(Typeface.create(bold ? "sans-serif-medium" : "sans-serif", Typeface.NORMAL));
        t.setPadding(0, Ui.dp(c, 3), 0, Ui.dp(c, 3));
        // Keep descenders and Arabic tails inside the line box.
        t.setIncludeFontPadding(true);
        return t;
    }
    private static TextView light(Context c, String s, float sp) {
        TextView t = Ui.text(c, s, sp, WHITE, false);
        t.setTypeface(Typeface.create("sans-serif-thin", Typeface.NORMAL));
        t.setTextDirection(View.TEXT_DIRECTION_LTR);
        t.setShadowLayer(Ui.dp(c, 12), 0, Ui.dp(c, 4), 0x40000000);
        return t;
    }
    private static TextView centered(TextView t) {
        t.setGravity(Gravity.CENTER_HORIZONTAL);
        return t;
    }
    private static GradientDrawable frost(Context c, float radius) {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                // Light theme: smoked glass, so cards never turn pale behind white text.
                Ui.DARK ? new int[]{0x1FFFFFFF, 0x1A000000, 0x33000000}
                        : new int[]{0x14000000, 0x24000000, 0x33000000});
        g.setCornerRadius(Ui.dp(c, radius));
        g.setStroke(Math.max(1, Ui.dp(c, 1)), 0x3DFFFFFF);
        return g;
    }
    private static LinearLayout glass(Context c) {
        LinearLayout l = Ui.column(c);
        l.setBackground(frost(c, 28));
        int p = Ui.dp(c, 18);
        l.setPadding(p, p, p, p);
        LinearLayout.LayoutParams lp = Ui.matchWrap();
        lp.topMargin = Ui.dp(c, 14);
        l.setLayoutParams(lp);
        return l;
    }
    private static int minutes(String hhmm) {
        try { return Integer.parseInt(hhmm.substring(0, 2)) * 60 + Integer.parseInt(hhmm.substring(3, 5)); }
        catch (RuntimeException e) { return -1; }
    }
    /** Gentle float for the hero icon; cancelled when the view leaves. */
    private static void floating(final View v) {
        if (!ValueAnimator.areAnimatorsEnabled()) return;
        final ObjectAnimator o = ObjectAnimator.ofFloat(v, "translationY", -Ui.dp(v.getContext(), 6),
                Ui.dp(v.getContext(), 6));
        o.setDuration(2600);
        o.setRepeatCount(ValueAnimator.INFINITE);
        o.setRepeatMode(ValueAnimator.REVERSE);
        v.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            public void onViewAttachedToWindow(View x) { o.start(); }
            public void onViewDetachedFromWindow(View x) { o.cancel(); }
        });
    }

    public static View todayCard(final MainActivity a) {
        LinearLayout card = Ui.column(a);
        int pad = Ui.dp(a, 22);
        card.setPadding(pad, pad, pad, pad);
        LinearLayout.LayoutParams lp = Ui.matchWrap();
        lp.bottomMargin = Ui.dp(a, 14);
        card.setLayoutParams(lp);
        card.setLayoutDirection(ar() ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        card.setOnClickListener(v -> a.openSub("today", WeatherScreen::build));
        Ui.pressFeedback(card);
        fillToday(a, card);
        // Never a first-time fetch from Today: only refreshes weather already opened once.
        if (cached(a.store) != null && stale(a.store)) {
            fetch(a.store, () -> fillToday(a, card), () -> {});
        }
        return card;
    }
    private static void fillToday(MainActivity a, LinearLayout card) {
        WeatherLogic.Forecast f = cached(a.store);
        boolean far = "1".equals(a.store.getString(K_F, "0"));
        card.removeAllViews();
        if (card.getBackground() instanceof Sky) ((Sky) card.getBackground()).update(f);
        else card.setBackground(new Sky(a, f, 32));
        card.addView(white(a, tr("title") + " · " + name(place(a.store)), 16, true));
        if (f == null) { card.addView(white(a, tr("open"), 20, true)); return; }
        LinearLayout row = Ui.row(a);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(light(a, WeatherLogic.temp(f.temp, far), 72), Ui.weight(1));
        row.addView(new Art.Glyph(a, WeatherLogic.kind(f.code), f.day).south(south(a.store)), Ui.lp(Ui.dp(a, 92), Ui.dp(a, 92)));
        card.addView(row, Ui.matchWrap());
        card.addView(white(a, tr("k" + WeatherLogic.kind(f.code)) + " · " + tr("feels") + " "
                + WeatherLogic.temp(f.feels, far), 17, true));
        card.addView(white(a, tr("saved") + " " + when(a.store), 13, false));
    }
    private static String when(Store s) {
        return new SimpleDateFormat("d/M HH:mm", Locale.US).format(new Date(s.getLong(K_AT, 0)));
    }

    public static Runnable build(final MainActivity a, LinearLayout root) {
        final Page p = new Page(a, root);
        if (cached(a.store) == null || stale(a.store)) p.load();
        return () -> {
            p.gone = true;
            MAIN.removeCallbacks(p.pending);
        };
    }

    /**
     * The full-screen sky, search box and header are built once and updated in place.
     * Only the forecast body is rebuilt, and only when there is new data:
     * the last forecast stays on screen while another one loads.
     */
    private static final class Page {
        final MainActivity a;
        final LinearLayout sky, list, body;
        final Sky paint;
        final TextView city, status;
        final Button celsius, fahrenheit;
        final EditText in;
        LinearLayout prevPill;
        boolean gone;
        int seq;
        Runnable pending = () -> {};
        WeatherLogic.Forecast shown;
        String shownPlace, shownAt = "";
        List<String[]> results = new ArrayList<>();

        Page(MainActivity a, LinearLayout root) {
            this.a = a;
            shownPlace = place(a.store);
            shown = cached(a.store);
            if (shown != null) shownAt = when(a.store);
            boolean big = Ui.largeFont(a);
            // Page padding and safe areas come from Ui.page / MainActivity,
            // so Back sits where it does on every other tool.
            sky = Ui.column(a);
            sky.setLayoutDirection(ar() ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
            paint = new Sky(a, shown, 0);
            a.setPageSky(paint);
            root.addView(sky, Ui.matchWrap());

            LinearLayout head = Ui.row(a);
            head.addView(Ui.backButton(a, true));
            head.addView(Ui.flexSpacer(a));
            LinearLayout units = Ui.row(a);
            units.setBackground(Ui.shape(0x40000000, 999, a));
            int in4 = Ui.dp(a, 4);
            units.setPadding(in4, in4, in4, in4);
            celsius = chip("\u200E°C", () -> unit(false));
            fahrenheit = chip("\u200E°F", () -> unit(true));
            units.addView(celsius);
            units.addView(fahrenheit);
            head.addView(units);
            sky.addView(head, Ui.matchWrap());

            LinearLayout find = Ui.row(a);
            find.setGravity(Gravity.CENTER_VERTICAL);
            find.setBackground(frost(a, 999));
            find.setPadding(Ui.dp(a, 8), in4, in4, in4);
            in = Ui.input(a, tr("search"), false);
            in.setBackground(null);
            in.setTextColor(WHITE);
            in.setHintTextColor(SOFT);
            in.setSingleLine(true);
            in.setInputType(InputType.TYPE_CLASS_TEXT);
            in.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
            find.addView(in, Art.gap(a, 0, 1, 0, 4));
            Button clear = chip("✕", () -> in.setText(""));
            clear.setContentDescription(ar() ? "مسح" : "Clear");
            find.addView(clear);
            sky.addView(find, Art.gap(a, -1, 0, 18, 0));
            list = glass(a);
            list.setPadding(in4, in4, in4, in4);
            list.setVisibility(View.GONE);
            sky.addView(list);

            LinearLayout actions = big ? Ui.column(a) : Ui.row(a);
            actions.setBaselineAligned(false);
            LinearLayout[] places = {
                    placePill(tr("mine"), true, this::locate),
                    prevPill = placePill("", false, () -> {
                        String p = previous();
                        if (p != null) choose(p);
                    })};
            for (int i = 0; i < places.length; i++) {
                LinearLayout.LayoutParams pl = new LinearLayout.LayoutParams(
                        big ? -1 : 0, big ? -2 : -1, big ? 0 : 1);
                // No top margin in the side-by-side row: Ui.row centres
                // vertically, which pushes such a child out of the bottom.
                if (big && i > 0) pl.topMargin = Ui.dp(a, 10);
                if (!big && i == 0) pl.setMarginEnd(Ui.dp(a, 10));
                actions.addView(places[i], pl);
            }
            sky.addView(actions, Art.gap(a, -1, 0, 14, 0));
            showPrevious();
            status = centered(white(a, "", 14, false));
            sky.addView(status, Ui.matchWrap());
            // City heads the hero.
            city = centered(white(a, "", 34, true));
            sky.addView(city, Art.gap(a, -1, 0, 24, 0));
            sky.addView(centered(white(a, tr("title"), 14, false)), Ui.matchWrap());
            body = Ui.column(a);
            sky.addView(body, Ui.matchWrap());

            in.addTextChangedListener(new TextWatcher() {
                public void beforeTextChanged(CharSequence s, int st, int c, int af) {}
                public void onTextChanged(CharSequence s, int st, int b, int c) {}
                public void afterTextChanged(Editable e) { typed(e.toString().trim()); }
            });
            in.setOnEditorActionListener((v, id, ev) -> {
                if (!results.isEmpty()) choose(results.get(0)[0]);
                return true;
            });
            render();
        }

        /** Location pill: height always follows its text, so nothing is cut off. */
        LinearLayout placePill(String label, boolean target, Runnable action) {
            LinearLayout pill = Ui.row(a);
            pill.setGravity(Gravity.CENTER);
            pill.setMinimumHeight(Ui.dp(a, 56));
            pill.setPadding(Ui.dp(a, 16), Ui.dp(a, 10), Ui.dp(a, 16), Ui.dp(a, 10));
            GradientDrawable rim = frost(a, 999);
            rim.setStroke(Math.max(1, Ui.dp(a, 1.5f)), 0x70FFFFFF);
            pill.setBackground(Art.ripple(a, rim, 999));
            if (target) {
                LinearLayout.LayoutParams il = Ui.lp(Ui.dp(a, 20), Ui.dp(a, 20));
                il.setMarginEnd(Ui.dp(a, 8));
                pill.addView(new Art.Glyph(a, Art.LOCATE, true), il);
            }
            TextView text = centered(white(a, label, 15, true));
            pill.addView(text, Ui.lp(-2, -2));
            pill.setClickable(true);
            pill.setFocusable(true);
            pill.setContentDescription(label);
            pill.setOnClickListener(v -> action.run());
            Ui.pressFeedback(pill);
            return pill;
        }
        String previous() {
            return WeatherLogic.pillPlace(a.store.getString(K_PREV, ""), place(a.store));
        }
        /** Relabels the second pill in place; hidden when it would do nothing. */
        void showPrevious() {
            String p = previous();
            prevPill.setVisibility(p == null ? View.GONE : View.VISIBLE);
            if (p == null) return;
            String label = name(p);
            ((TextView) prevPill.getChildAt(prevPill.getChildCount() - 1)).setText(label);
            prevPill.setContentDescription(label);
        }
        Button chip(String label, Runnable action) {
            Button b = Art.pill(a, label, 0x01FFFFFF, WHITE);
            b.setOnClickListener(v -> action.run());
            return b;
        }
        void unit(boolean f) {
            a.store.putString(K_F, f ? "1" : "0");
            render();
        }
        void say(String s) {
            status.setText(s);
            status.setVisibility(s.isEmpty() ? View.GONE : View.VISIBLE);
            status.setPadding(0, Ui.dp(a, 12), 0, 0);
        }

        void load() {
            final String wanted = place(a.store);
            say(tr("loading"));
            fetch(a.store, () -> {
                if (gone) return;
                shown = cached(a.store);
                shownPlace = wanted;
                shownAt = when(a.store);
                say("");
                paint.update(shown);
                render();
                body.setAlpha(0.35f);
                body.animate().alpha(1).setDuration(350).start();
            }, () -> {
                if (!gone) say(name(wanted) + ": " + tr("offline"));
            });
        }

        void choose(String place) {
            String was = place(a.store);
            if (!WeatherLogic.samePlace(was, place)) a.store.putString(K_PREV, was);
            a.store.putString(K_PLACE, place);
            showPrevious();
            in.setText("");
            in.clearFocus();
            InputMethodManager k = (InputMethodManager) a.getSystemService(Context.INPUT_METHOD_SERVICE);
            if (k != null) k.hideSoftInputFromWindow(in.getWindowToken(), 0);
            load();
        }

        /** Search as you type: debounced, and late answers are dropped. */
        void typed(final String q) {
            MAIN.removeCallbacks(pending);
            final int mine = ++seq;
            if (q.length() < 2) {
                results.clear();
                list.removeAllViews();
                list.setVisibility(View.GONE);
                return;
            }
            pending = () -> {
                String enc;
                try { enc = URLEncoder.encode(q, "UTF-8"); }
                catch (java.io.UnsupportedEncodingException e) { return; }
                get("https://geocoding-api.open-meteo.com/v1/search?count=6&name=" + enc
                        + "&language=" + (ar() ? "ar" : "en"), answer -> {
                    if (gone || mine != seq) return;
                    results = answer == null ? new ArrayList<>() : WeatherLogic.cities(answer);
                    suggest(answer == null ? tr("offline") : results.isEmpty() ? tr("none") : null);
                });
            };
            MAIN.postDelayed(pending, 300);
        }
        void suggest(String note) {
            list.removeAllViews();
            list.setVisibility(View.VISIBLE);
            if (note != null) list.addView(centered(white(a, note, 15, false)), Ui.matchWrap());
            for (String[] c : results) {
                LinearLayout row = Ui.column(a);
                row.setPadding(Ui.dp(a, 16), Ui.dp(a, 10), Ui.dp(a, 16), Ui.dp(a, 10));
                row.setMinimumHeight(Ui.dp(a, 56));
                row.setBackground(Art.ripple(a, Ui.shape(0, 22, a), 22));
                row.addView(white(a, c[1], 19, true));
                row.addView(white(a, c[2], 13, false));
                row.setOnClickListener(v -> choose(c[0]));
                list.addView(row, Ui.matchWrap());
            }
        }

        LinearLayout tile(int icon, String label, String value, String note) {
            LinearLayout cell = glass(a);
            LinearLayout top = Ui.row(a);
            top.setGravity(Gravity.CENTER_VERTICAL);
            top.addView(new Art.Glyph(a, icon, true), Ui.lp(Ui.dp(a, 22), Ui.dp(a, 22)));
            TextView l = white(a, label, 13, false);
            l.setPaddingRelative(Ui.dp(a, 6), 0, 0, 0);
            top.addView(l, Ui.weight(1));
            cell.addView(top, Ui.matchWrap());
            TextView v = light(a, value, 40);
            v.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
            v.setGravity(Gravity.START);
            cell.addView(v, Art.gap(a, -1, 0, 8, 0));
            cell.addView(white(a, note, 13, false));
            return cell;
        }

        void render() {
            final boolean far = "1".equals(a.store.getString(K_F, "0"));
            final boolean big = Ui.largeFont(a), wide = Ui.widthDp(a) > 600, arabic = ar();
            city.setText(name(shown == null ? place(a.store) : shownPlace));
            for (Button b : new Button[]{celsius, fahrenheit}) {
                boolean on = (b == fahrenheit) == far;
                b.setSelected(on);
                b.setTextColor(on ? 0xFF10233F : WHITE);
                b.setBackground(Art.ripple(a, Ui.shape(on ? WHITE : 0, 999, a), 999));
            }
            body.removeAllViews();
            WeatherLogic.Forecast f = shown;
            if (f == null) {
                body.addView(chip("↻  " + tr("refresh"), this::load), Art.gap(a, -1, 0, 12, 0));
                return;
            }
            WeatherLogic.Day today = f.days.get(0);
            int kind = WeatherLogic.kind(f.code);

            LinearLayout hero = wide ? Ui.row(a) : Ui.column(a);
            hero.setGravity(Gravity.CENTER);
            hero.setPadding(0, Ui.dp(a, 12), 0, Ui.dp(a, 18));
            // The icon bobs 6dp above its resting place, which is the padding
            // edge: without this the top of the sun is cut off at the peak.
            hero.setClipToPadding(false);
            hero.setClipChildren(false);
            Art.Glyph icon = new Art.Glyph(a, kind, f.day).south(south(a.store));
            floating(icon);
            LinearLayout.LayoutParams il = Ui.lp(Ui.dp(a, 168), Ui.dp(a, 168));
            il.gravity = Gravity.CENTER;
            hero.addView(icon, il);
            LinearLayout reading = Ui.column(a);
            reading.addView(centered(light(a, WeatherLogic.temp(f.temp, far), 120)), Ui.matchWrap());
            reading.addView(centered(white(a, tr("k" + kind), 26, true)), Ui.matchWrap());
            TextView range = white(a, "↑ " + WeatherLogic.temp(today.max, far)
                    + "     ↓ " + WeatherLogic.temp(today.min, far), 17, true);
            range.setBackground(frost(a, 999));
            range.setPadding(Ui.dp(a, 20), Ui.dp(a, 9), Ui.dp(a, 20), Ui.dp(a, 9));
            LinearLayout.LayoutParams rl = Ui.lp(-2, -2);
            rl.gravity = Gravity.CENTER;
            rl.topMargin = Ui.dp(a, 10);
            reading.addView(range, rl);
            hero.addView(reading, wide ? Ui.weight(1) : Ui.matchWrap());
            body.addView(hero, Ui.matchWrap());

            List<WeatherLogic.Hour> hours = WeatherLogic.upcoming(f, System.currentTimeMillis());
            if (!hours.isEmpty()) {
                LinearLayout box = glass(a);
                box.addView(white(a, tr("hourly"), 16, true));
                LinearLayout strip = Ui.row(a);
                strip.setPadding(0, Ui.dp(a, 10), 0, 0);
                for (int i = 0; i < hours.size(); i++) {
                    WeatherLogic.Hour h = hours.get(i);
                    LinearLayout col = Ui.column(a);
                    col.setGravity(Gravity.CENTER_HORIZONTAL);
                    col.setMinimumWidth(Ui.dp(a, 62));
                    col.setPadding(Ui.dp(a, 8), Ui.dp(a, 14), Ui.dp(a, 8), Ui.dp(a, 14));
                    GradientDrawable capsule = Ui.shape(Ui.DARK ? (i == 0 ? 0x40FFFFFF : 0x14FFFFFF)
                            : (i == 0 ? 0x40000000 : 0x1A000000), 999, a);
                    // Light theme: a white rim marks "Now" without paling its background.
                    if (!Ui.DARK && i == 0) capsule.setStroke(Math.max(1, Ui.dp(a, 1.5f)), 0xB3FFFFFF);
                    col.setBackground(capsule);
                    col.addView(white(a, i == 0 ? (arabic ? "الآن" : "Now") : WeatherLogic.clock(h.time), 13, false));
                    Art.Glyph g = new Art.Glyph(a, WeatherLogic.kind(h.code), h.day).south(south(a.store));
                    g.setContentDescription(tr("k" + WeatherLogic.kind(h.code)));
                    LinearLayout.LayoutParams gl = Ui.lp(Ui.dp(a, 38), Ui.dp(a, 38));
                    gl.topMargin = gl.bottomMargin = Ui.dp(a, 8);
                    col.addView(g, gl);
                    col.addView(white(a, WeatherLogic.temp(h.temp, far), 21, true));
                    strip.addView(col, Art.gap(a, -2, 0, 0, 8));
                }
                box.addView(Ui.scrollRow(a, strip));
                body.addView(box);
            }

            double lo = today.min, hi = today.max;
            for (WeatherLogic.Day d : f.days) { lo = Math.min(lo, d.min); hi = Math.max(hi, d.max); }
            float span = (float) Math.max(1, hi - lo);
            LinearLayout week = glass(a);
            week.addView(white(a, tr("week"), 16, true));
            for (int i = 0; i < f.days.size(); i++) {
                WeatherLogic.Day d = f.days.get(i);
                if (i > 0) {
                    View line = new View(a);
                    line.setBackgroundColor(0x24FFFFFF);
                    week.addView(line, Ui.lp(-1, Math.max(1, Ui.dp(a, 1))));
                }
                // One line per day; two at large font or for long names.
                LinearLayout item = big ? Ui.column(a) : Ui.row(a);
                item.setGravity(Gravity.CENTER_VERTICAL);
                item.setPadding(0, Ui.dp(a, 12), 0, Ui.dp(a, 12));
                LinearLayout label = Ui.row(a);
                label.setGravity(Gravity.CENTER_VERTICAL);
                label.addView(white(a, dayName(d.date, i), 16, true), Ui.weight(1));
                Art.Glyph g = new Art.Glyph(a, WeatherLogic.kind(d.code), true);
                g.setContentDescription(tr("k" + WeatherLogic.kind(d.code)));
                label.addView(g, Ui.lp(Ui.dp(a, 30), Ui.dp(a, 30)));
                item.addView(label, big ? Ui.matchWrap() : Ui.lp(Ui.dp(a, 108), -2));
                LinearLayout bar = Ui.row(a);
                bar.setGravity(Gravity.CENTER_VERTICAL);
                TextView low = white(a, WeatherLogic.temp(d.min, far), 16, false);
                low.setGravity(Gravity.END);
                low.setMinWidth(Ui.dp(a, 40));
                bar.addView(low);
                LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(0, Ui.dp(a, 20), 1);
                bl.setMarginStart(Ui.dp(a, 8));
                bl.setMarginEnd(Ui.dp(a, 8));
                bar.addView(new Art.Range(a, (float) (d.min - lo) / span, (float) (d.max - lo) / span, arabic), bl);
                TextView high = white(a, WeatherLogic.temp(d.max, far), 16, true);
                high.setMinWidth(Ui.dp(a, 34));
                bar.addView(high);
                item.addView(bar, big ? Ui.matchWrap() : Ui.weight(1));
                week.addView(item, Ui.matchWrap());
            }
            body.addView(week);

            SimpleDateFormat clock = new SimpleDateFormat("HH:mm", Locale.US);
            clock.setTimeZone(TimeZone.getTimeZone("UTC"));
            int now = minutes(clock.format(new Date(System.currentTimeMillis() + f.offsetSec * 1000L)));
            int rise = minutes(today.sunrise), set = minutes(today.sunset);
            boolean daylight = rise >= 0 && set > rise;
            LinearLayout sun = glass(a);
            if (daylight) {
                int m = set - rise;
                sun.addView(white(a, (arabic ? "ساعات النهار " : "Daylight ")
                        + String.format(Locale.US, "%d:%02d", m / 60, m % 60), 16, true));
            }
            sun.addView(new Art.Arc(a, daylight ? (now - rise) / (float) (set - rise) : -1, arabic),
                    Ui.lp(-1, Ui.dp(a, 128)));
            LinearLayout ends = Ui.row(a);
            ends.addView(white(a, tr("rise") + "\n" + today.sunrise, 16, true), Ui.weight(1));
            TextView down = white(a, tr("set") + "\n" + today.sunset, 16, true);
            down.setGravity(Gravity.END);
            ends.addView(down, Ui.weight(1));
            sun.addView(ends, Ui.matchWrap());
            body.addView(sun);

            double diff = f.feels - f.temp;
            String feel = diff >= 2 ? (arabic ? "أدفأ من الفعلية" : "Warmer than actual")
                    : diff <= -2 ? (arabic ? "أبرد من الفعلية" : "Cooler than actual")
                    : (arabic ? "قريبة من الفعلية" : "Close to actual");
            String wet = f.humidity >= 70 ? (arabic ? "رطب" : "Humid")
                    : f.humidity < 30 ? (arabic ? "جاف" : "Dry") : (arabic ? "مريح" : "Comfortable");
            long uv = Math.round(f.uv);
            String level = Double.isNaN(f.uv) ? "" : uv >= 8 ? (arabic ? "مرتفع جداً" : "Very high")
                    : uv >= 6 ? (arabic ? "مرتفع" : "High") : uv >= 3 ? (arabic ? "متوسط" : "Moderate")
                    : (arabic ? "منخفض" : "Low");
            LinearLayout[] tiles = {
                    tile(Art.FEELS, tr("feels"), WeatherLogic.temp(f.feels, far), feel),
                    tile(Art.HUMID, tr("humid"), WeatherLogic.whole(f.humidity) + "%", wet),
                    tile(Art.WIND, tr("wind"), WeatherLogic.whole(f.wind), arabic ? "كم/س" : "km/h"),
                    tile(Art.UV, tr("uv"), WeatherLogic.whole(f.uv), level)};
            int cols = wide ? (big ? 2 : 4) : (big ? 1 : 2);
            LinearLayout line = null;
            for (int i = 0; i < tiles.length; i++) {
                if (i % cols == 0) {
                    line = Ui.row(a);
                    line.setBaselineAligned(false);
                    body.addView(line, Art.gap(a, -1, 0, 14, 0));
                }
                LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(0, -1, 1);
                tl.setMarginEnd(Ui.dp(a, i % cols == cols - 1 ? 0 : 14));
                line.addView(tiles[i], tl);
            }

            Button again = chip("↻  " + tr("refresh"), this::load);
            again.setBackground(Art.ripple(a, frost(a, 999), 999));
            body.addView(again, Art.gap(a, -1, 0, 20, 0));
            body.addView(centered(white(a, tr("saved") + " " + shownAt, 13, false)), Art.gap(a, -1, 0, 12, 0));
            body.addView(centered(white(a, (arabic ? "بيانات الطقس من Open-Meteo.com (CC BY 4.0) · GeoNames"
                    : "Weather data by Open-Meteo.com (CC BY 4.0) · GeoNames"), 12, false)), Ui.matchWrap());
            body.addView(centered(white(a, "Orbit · Ahmed Rade", 12, false)), Ui.matchWrap());
        }

        String dayName(String iso, int index) {
            if (index == 0) return ar() ? "اليوم" : "Today";
            try {
                Date d = new SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(iso);
                return new SimpleDateFormat(ar() ? "EEEE" : "EEE d", ar() ? new Locale("ar") : Locale.US).format(d);
            } catch (java.text.ParseException e) { return iso; }
        }

        /** Only reached from the "My location" button. Coarse, one-shot. */
        void locate() {
            a.requestPerms(new String[]{Manifest.permission.ACCESS_COARSE_LOCATION}, granted -> {
                if (gone) return;
                if (!granted) { denied(); return; }
                try {
                    LocationManager lm = (LocationManager) a.getSystemService(Context.LOCATION_SERVICE);
                    String provider = LocationManager.NETWORK_PROVIDER;
                    Location last = lm.getLastKnownLocation(provider);
                    if (last != null && System.currentTimeMillis() - last.getTime() < 3_600_000L) {
                        use(last);
                        return;
                    }
                    if (!lm.isProviderEnabled(provider)) { denied(); return; }
                    final LocationListener[] l = new LocationListener[1];
                    final Runnable timeout = () -> {
                        lm.removeUpdates(l[0]);
                        if (!gone) denied();
                    };
                    l[0] = new LocationListener() {
                        public void onLocationChanged(Location x) {
                            MAIN.removeCallbacks(timeout);
                            lm.removeUpdates(this);
                            if (!gone) use(x);
                        }
                        public void onStatusChanged(String s, int i, Bundle b) {}
                        public void onProviderEnabled(String s) {}
                        public void onProviderDisabled(String s) {}
                    };
                    lm.requestSingleUpdate(provider, l[0], Looper.getMainLooper());
                    say(tr("loading"));
                    MAIN.postDelayed(timeout, 15_000);
                } catch (SecurityException | IllegalArgumentException e) { denied(); }
            });
        }
        void use(Location x) { choose(WeatherLogic.place(x.getLatitude(), x.getLongitude(), "*")); }
        void denied() { say(tr("denied")); }
    }
}
