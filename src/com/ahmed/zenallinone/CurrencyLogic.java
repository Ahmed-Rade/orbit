package com.ahmed.zenallinone;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.ArrayList;
import java.util.Currency;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Currency rules with no Android dependencies, so JVM tests can pin them. */
public final class CurrencyLogic {
    private CurrencyLogic() {}

    public static final String[] DEFAULT_FAVS =
            {"AED", "USD", "EUR", "GBP", "SAR", "SYP", "JOD"};

    /** Never listed, saved or shown (owner decision). */
    public static boolean excluded(String code) { return "ILS".equals(code); }
    public static final String SRC_FRANKFURTER = "Frankfurter";
    public static final String SRC_ER = "ExchangeRate-API";
    public static final long AUTO_REFRESH_MS = 5 * 3600_000L;
    public static final long MANUAL_GAP_MS = 60_000L;
    public static final long BACKOFF_429_MS = 20 * 60_000L;
    public static final long STALE_MS = 48 * 3600_000L;

    /** Units of a currency per 1 USD, with where it came from. */
    public static final class Rate {
        public final double perUsd;
        public final String source, date;
        public final boolean oldUnit; // SYP converted from pre-2026 pounds
        Rate(double perUsd, String source, String date, boolean oldUnit) {
            this.perUsd = perUsd; this.source = source;
            this.date = date; this.oldUnit = oldUnit;
        }
    }

    public static final class Table {
        public final Map<String, Rate> rates = new TreeMap<>();
        public long fetchedAt;

        public double cross(String from, String to) {
            Rate f = rates.get(from), t = rates.get(to);
            if (f == null || t == null) return Double.NaN;
            return t.perUsd / f.perUsd;
        }

        /** Add a rate; the first source to supply a code wins. */
        void put(String code, double v, String source, String date) {
            if (!code.matches("[A-Z]{3}") || !(v > 0) || Double.isInfinite(v)
                    || rates.containsKey(code) || excluded(code)) return;
            boolean old = false;
            // 1 Jan 2026: 100 old SYP = 1 new SYP. New rates are in the
            // low hundreds per USD, old ones above ten thousand.
            if ("SYP".equals(code) && v > 1000) { v /= 100; old = true; }
            rates.put(code, new Rate(v, source, date, old));
        }

        public boolean hasAll(String[] codes) {
            for (String c : codes) if (!rates.containsKey(c)) return false;
            return true;
        }

        public String encode() {
            StringBuilder b = new StringBuilder("v1\n").append(fetchedAt);
            for (Map.Entry<String, Rate> e : rates.entrySet()) {
                Rate r = e.getValue();
                b.append('\n').append(e.getKey()).append(',').append(r.perUsd)
                        .append(',').append(r.source).append(',').append(r.date)
                        .append(',').append(r.oldUnit ? 1 : 0);
            }
            return b.toString();
        }

        /** Null for missing or damaged data. */
        public static Table decode(String raw) {
            if (raw == null || !raw.startsWith("v1\n")) return null;
            try {
                String[] lines = raw.split("\n");
                Table t = new Table();
                t.fetchedAt = Long.parseLong(lines[1]);
                for (int i = 2; i < lines.length; i++) {
                    String[] p = lines[i].split(",", -1);
                    if (excluded(p[0])) continue;
                    t.rates.put(p[0], new Rate(Double.parseDouble(p[1]), p[2],
                            p[3], "1".equals(p[4])));
                }
                return t.rates.isEmpty() ? null : t;
            } catch (Exception e) {
                return null;
            }
        }
    }

    private static final Pattern OBJECT = Pattern.compile("\\{[^{}]*\\}");

    private static String str(String json, String key) {
        Matcher m = Pattern.compile("\"" + key + "\"\\s*:\\s*\"([^\"]*)\"").matcher(json);
        return m.find() ? m.group(1) : "";
    }

    private static double num(String json, String key) {
        Matcher m = Pattern.compile("\"" + key
                + "\"\\s*:\\s*(-?[0-9.]+(?:[eE][+-]?[0-9]+)?)").matcher(json);
        try {
            return m.find() ? Double.parseDouble(m.group(1)) : Double.NaN;
        } catch (NumberFormatException e) {
            return Double.NaN;
        }
    }

    /** Frankfurter v2 /rates?base=USD: flat array of {date,base,quote,rate}. */
    public static void parseFrankfurter(String json, Table into) {
        if (json == null) return;
        Matcher m = OBJECT.matcher(json);
        boolean any = false;
        while (m.find()) {
            String o = m.group();
            if (!"USD".equals(str(o, "base"))) continue;
            into.put(str(o, "quote"), num(o, "rate"), SRC_FRANKFURTER, str(o, "date"));
            any = true;
        }
        if (any) into.put("USD", 1, SRC_FRANKFURTER, "");
    }

    /** open.er-api.com/v6/latest/USD. Fills only codes still missing. */
    public static void parseErApi(String json, Table into) {
        if (json == null || !"success".equals(str(json, "result"))
                || !"USD".equals(str(json, "base_code"))) return;
        int at = json.indexOf("\"rates\"");
        if (at < 0) return;
        Matcher body = OBJECT.matcher(json.substring(at));
        if (!body.find()) return;
        String date = isoDay((long) (num(json, "time_last_update_unix") * 1000));
        Matcher m = Pattern.compile(
                "\"([A-Z]{3})\"\\s*:\\s*([0-9.]+(?:[eE][+-]?[0-9]+)?)").matcher(body.group());
        while (m.find()) {
            into.put(m.group(1), Double.parseDouble(m.group(2)), SRC_ER, date);
        }
    }

    static String isoDay(long ms) {
        if (ms <= 0) return "";
        java.text.SimpleDateFormat f =
                new java.text.SimpleDateFormat("yyyy-MM-dd", Locale.US);
        f.setTimeZone(java.util.TimeZone.getTimeZone("UTC"));
        return f.format(new java.util.Date(ms));
    }

    /** Daily series for one pair from a Frankfurter date-range answer. */
    public static List<Double> parseSeries(String json, String quote) {
        TreeMap<String, Double> byDate = new TreeMap<>();
        Matcher m = OBJECT.matcher(json == null ? "" : json);
        while (m.find()) {
            String o = m.group();
            double v = num(o, "rate");
            if (quote.equals(str(o, "quote")) && v > 0) byDate.put(str(o, "date"), v);
        }
        return new ArrayList<>(byDate.values());
    }

    /** SYP history mixes units and is flat in feeds, so it is never charted. */
    public static boolean chartable(String from, String to) {
        return !from.equals(to) && !"SYP".equals(from) && !"SYP".equals(to);
    }

    public static boolean needsAutoRefresh(Table t, long now) {
        return t == null || now - t.fetchedAt >= AUTO_REFRESH_MS || now < t.fetchedAt;
    }

    public static boolean isStale(Table t, long now) {
        return t != null && now - t.fetchedAt >= STALE_MS;
    }

    public static boolean manualAllowed(long lastTry, long blockedUntil, long now) {
        return now >= blockedUntil && (now - lastTry >= MANUAL_GAP_MS || now < lastTry);
    }

    /** Accepts Arabic and Persian digits. NaN when empty or not a number. */
    public static double parseAmount(String in) {
        if (in == null) return Double.NaN;
        StringBuilder b = new StringBuilder();
        for (char c : in.trim().toCharArray()) {
            if (c >= '\u0660' && c <= '\u0669') b.append((char) ('0' + c - '\u0660'));
            else if (c >= '\u06F0' && c <= '\u06F9') b.append((char) ('0' + c - '\u06F0'));
            else if (c == '\u066B') b.append('.');
            else if (c == '\u066C' || c == ' ') continue;
            else b.append(c);
        }
        String s = b.toString();
        // "1,5" is a decimal comma; "1,500" and "1,000.5" are grouping.
        if (s.matches("\\d*,\\d{1,2}")) s = s.replace(',', '.');
        else s = s.replace(",", "");
        if (!s.matches("\\d+(\\.\\d*)?|\\.\\d+")) return Double.NaN;
        double v = Double.parseDouble(s);
        return v <= 1e15 ? v : Double.NaN;
    }

    public static String format(double v) {
        if (Double.isNaN(v) || Double.isInfinite(v)) return "\u2014";
        DecimalFormat f = new DecimalFormat("#,##0.00",
                DecimalFormatSymbols.getInstance(Locale.US));
        if (v != 0 && Math.abs(v) < 1) {
            BigDecimal d = new BigDecimal(v).round(
                    new java.math.MathContext(4, RoundingMode.HALF_UP));
            return d.stripTrailingZeros().toPlainString();
        }
        return f.format(v);
    }

    /** Feed codes that the platform may not know, so Arabic never shows a bare code. */
    private static final String[][] AR_EXTRA = {
            {"CNH", "يوان صيني (خارج البر الرئيسي)"}, {"FOK", "كرونة فاروية"},
            {"GGP", "جنيه غيرنزي"}, {"IMP", "جنيه جزيرة مان"}, {"JEP", "جنيه جيرزي"},
            {"KID", "دولار كيريباتي"}, {"TVD", "دولار توفالو"},
            {"XCG", "غيلدر كاريبي"}, {"ZWG", "ذهب زيمبابوي"}};

    public static String name(String code, boolean ar) {
        if (ar) for (String[] x : AR_EXTRA) if (x[0].equals(code)) return x[1];
        try {
            return Currency.getInstance(code).getDisplayName(
                    ar ? new Locale("ar") : Locale.ENGLISH);
        } catch (Exception e) {
            return code;
        }
    }

    /** Match on ISO code or English/Arabic name; favorites first. */
    public static List<String> search(Iterable<String> codes, String q, List<String> favs) {
        String n = q == null ? "" : q.trim().toLowerCase(Locale.ROOT);
        List<String> top = new ArrayList<>(), rest = new ArrayList<>();
        for (String c : codes) {
            if (n.isEmpty() || c.toLowerCase(Locale.ROOT).contains(n)
                    || name(c, false).toLowerCase(Locale.ROOT).contains(n)
                    || name(c, true).contains(n)) {
                (favs.contains(c) ? top : rest).add(c);
            }
        }
        top.addAll(rest);
        return top;
    }

    /** A saved pair side, or the fallback if it is no longer offered. */
    public static String allowed(String code, String fallback) {
        return excluded(code) ? fallback : code;
    }

    public static List<String> favorites(String raw) {
        List<String> out = new ArrayList<>();
        if (raw != null) {
            for (String c : raw.split(",")) {
                if (c.matches("[A-Z]{3}") && !excluded(c) && !out.contains(c)) out.add(c);
            }
        }
        if (raw == null) java.util.Collections.addAll(out, DEFAULT_FAVS);
        return out;
    }

    // ---- EN / AR copy for this feature ----
    private static final Map<String, String[]> S = new LinkedHashMap<>();
    private static void s(String k, String en, String ar) { S.put(k, new String[]{en, ar}); }
    static {
        s("title", "Currency", "العملات");
        s("sub", "Daily reference rates. Not a bank or exchange-office quote.",
                "أسعار مرجعية يومية، وليست سعر مصرف أو صرّاف.");
        s("from", "From", "من");
        s("to", "To", "إلى");
        s("amount", "Amount", "المبلغ");
        s("swap", "Swap currencies", "تبديل العملتين");
        s("favorites", "Favorites", "المفضلة");
        s("refresh", "Refresh rates", "تحديث الأسعار");
        s("refreshing", "Getting rates…", "جارٍ جلب الأسعار…");
        s("enable", "Turn on live rates", "تفعيل الأسعار المباشرة");
        s("disable", "Turn off live rates", "إيقاف الأسعار المباشرة");
        s("optin", "Orbit stays offline until you turn this on. It then asks Frankfurter and ExchangeRate-API for rates. Your amounts are never sent.",
                "يبقى Orbit دون اتصال حتى تفعّل هذا الخيار. بعدها يطلب الأسعار من Frankfurter وExchangeRate-API. لا تُرسل المبالغ التي تكتبها.");
        s("none", "No saved rates yet.", "لا توجد أسعار محفوظة بعد.");
        s("saved", "Saved", "آخر حفظ:");
        s("stale", "These rates are more than 2 days old.", "مضى على هذه الأسعار أكثر من يومين.");
        s("failed", "Couldn't get new rates. Check your connection and try again.",
                "تعذّر جلب أسعار جديدة. تحقّق من الاتصال وحاول مجدداً.");
        s("wait", "Just checked. Try again in a little while.", "تم التحقق للتو. حاول بعد قليل.");
        s("cadence", "Sources publish about once a day. Orbit checks every 5 hours while this is on (Android may delay it in the background), or when you tap Refresh.",
                "تنشر المصادر الأسعار نحو مرة يومياً. يتحقق Orbit كل 5 ساعات ما دام هذا الخيار مفعّلاً (وقد يؤخّر Android ذلك في الخلفية)، أو عند الضغط على تحديث.");
        s("syp", "Syrian pound: low reliability. Free feeds can differ from the official and street rates by more than 10%. Check a local source before exchanging. Shown in new pounds (100 old = 1 new).",
                "الليرة السورية: موثوقية منخفضة. قد تختلف الأسعار المجانية عن السعر الرسمي وسعر السوق بأكثر من 10%. راجع مصدراً محلياً قبل الصرف. الأسعار بالليرة الجديدة (100 قديمة = 1 جديدة).");
        s("sypOld", "This source sent old pounds; Orbit divided by 100.",
                "أرسل المصدر السعر بالليرة القديمة، فقسمه Orbit على 100.");
        s("chart", "Last 30 days", "آخر 30 يوماً");
        s("nochart", "No chart for this pair.", "لا يوجد رسم بياني لهذا الزوج.");
        s("loading", "Loading chart…", "جارٍ تحميل الرسم…");
        s("search", "Search code or name", "ابحث بالرمز أو الاسم");
        s("noMatch", "No currency matches.", "لا توجد عملة مطابقة.");
        s("addFav", "Add to favorites", "إضافة إلى المفضلة");
        s("delFav", "Remove from favorites", "إزالة من المفضلة");
        s("open", "Open to set up rates", "افتح لإعداد الأسعار");
    }

    public static String tr(boolean ar, String key) {
        String[] v = S.get(key);
        return v == null ? key : v[ar ? 1 : 0];
    }
}
