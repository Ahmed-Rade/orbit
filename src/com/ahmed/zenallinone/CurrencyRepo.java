package com.ahmed.zenallinone;

import android.os.Handler;
import android.os.Looper;
import android.view.View;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** The only code in Orbit that opens a connection, and only after opt-in. */
final class CurrencyRepo {
    private CurrencyRepo() {}

    static final String K_ONLINE = "currency_online";
    static final String K_CACHE = "currency_cache";
    private static final String FX = "https://api.frankfurter.dev/v2/rates";
    private static final String ER = "https://open.er-api.com/v6/latest/USD";

    private static final ExecutorService IO = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static long lastTry, blockedUntil;
    private static boolean busy;
    private static final List<Runnable> waiting = new ArrayList<>();

    private static final Set<Runnable> watchers = new LinkedHashSet<>();

    /** Runs update after each new save, for as long as view is on screen. */
    static void watch(View view, final Runnable update) {
        view.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View v) {
                watchers.add(update);
                update.run();
            }
            @Override public void onViewDetachedFromWindow(View v) {
                watchers.remove(update);
            }
        });
        if (view.isAttachedToWindow()) watchers.add(update);
    }

    interface SeriesCallback { void done(List<Double> points); }

    static boolean online(Store s) { return "1".equals(s.getString(K_ONLINE, "0")); }

    static CurrencyLogic.Table cached(Store s) {
        return CurrencyLogic.Table.decode(s.getString(K_CACHE, null));
    }

    static boolean busy() { return busy; }

    /**
     * Main thread only. Returns false when nothing will be fetched (opted
     * out or too soon); otherwise done runs on the main thread.
     */
    static boolean refresh(final Store store, Runnable done) {
        if (!online(store)) return false;
        if (busy) { waiting.add(done); return true; }
        long now = System.currentTimeMillis();
        if (!CurrencyLogic.manualAllowed(lastTry, blockedUntil, now)) return false;
        busy = true;
        lastTry = now;
        waiting.add(done);
        IO.execute(() -> {
            final CurrencyLogic.Table t = new CurrencyLogic.Table();
            try { CurrencyLogic.parseFrankfurter(get(FX + "?base=USD"), t); }
            catch (Exception ignored) {}
            {   // Second source adds the currencies the first one lacks.
                try { CurrencyLogic.parseErApi(get(ER), t); }
                catch (Exception ignored) {}
            }
            MAIN.post(() -> {
                busy = false;
                // A failed or empty answer never replaces the saved copy,
                // and nothing is saved if the user opted out meanwhile.
                if (!t.rates.isEmpty() && online(store)) {
                    t.fetchedAt = System.currentTimeMillis();
                    store.putString(K_CACHE, t.encode());
                    for (Runnable w : new ArrayList<>(watchers)) w.run();
                }
                List<Runnable> run = new ArrayList<>(waiting);
                waiting.clear();
                for (Runnable r : run) if (r != null) r.run();
            });
        });
        return true;
    }

    static void series(Store store, final String from, final String to,
                       final SeriesCallback cb) {
        if (!online(store) || !CurrencyLogic.chartable(from, to)) return;
        final String since = CurrencyLogic.isoDay(
                System.currentTimeMillis() - 30L * 86_400_000L);
        IO.execute(() -> {
            List<Double> points = new ArrayList<>();
            try {
                points = CurrencyLogic.parseSeries(get(FX + "?from=" + since
                        + "&base=" + from + "&quotes=" + to), to);
            } catch (Exception ignored) {}
            final List<Double> out = points;
            MAIN.post(() -> cb.done(out));
        });
    }

    private static String get(String url) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        try {
            c.setConnectTimeout(8000);
            c.setReadTimeout(8000);
            c.setRequestProperty("Accept", "application/json");
            int code = c.getResponseCode();
            if (code == 429) {
                blockedUntil = System.currentTimeMillis() + CurrencyLogic.BACKOFF_429_MS;
            }
            if (code != 200) throw new IOException("HTTP " + code);
            try (InputStream in = c.getInputStream()) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) {
                    out.write(buf, 0, n);
                    if (out.size() > 2_000_000) throw new IOException("too large");
                }
                return out.toString("UTF-8");
            }
        } finally {
            c.disconnect();
        }
    }
}
