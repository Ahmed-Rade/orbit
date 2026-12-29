package com.ahmed.zenallinone;

import java.text.SimpleDateFormat;
import java.util.*;

/** Pure weather rules (JVM-testable): JSON, forecast, units, sky palette, strings. */
public final class WeatherLogic {
    private WeatherLogic() {}

    public static final String AJMAN = "25.41|55.51|";
    public static final long STALE_MS = 30 * 60_000L;

    // ---- Tiny JSON reader: Map, List, String, Double, Boolean, null ----
    public static Object json(String s) {
        int[] p = {0};
        Object o = value(s, p, 0);
        ws(s, p);
        if (p[0] != s.length()) throw new IllegalArgumentException("trailing data");
        return o;
    }
    private static void ws(String s, int[] p) {
        while (p[0] < s.length() && Character.isWhitespace(s.charAt(p[0]))) p[0]++;
    }
    private static Object value(String s, int[] p, int depth) {
        if (depth > 16) throw new IllegalArgumentException("too deep");
        ws(s, p);
        char c = s.charAt(p[0]);
        if (c == '"') return string(s, p);
        if (c == '{' || c == '[') {
            boolean obj = c == '{';
            char end = obj ? '}' : ']';
            Map<String, Object> m = new LinkedHashMap<>();
            List<Object> l = new ArrayList<>();
            p[0]++;
            ws(s, p);
            while (s.charAt(p[0]) != end) {
                if (obj) {
                    ws(s, p);
                    String k = string(s, p);
                    ws(s, p);
                    if (s.charAt(p[0]++) != ':') throw new IllegalArgumentException("colon");
                    m.put(k, value(s, p, depth + 1));
                } else l.add(value(s, p, depth + 1));
                ws(s, p);
                if (s.charAt(p[0]) == ',') p[0]++;
                else if (s.charAt(p[0]) != end) throw new IllegalArgumentException("comma");
            }
            p[0]++;
            return obj ? m : l;
        }
        int a = p[0];
        while (p[0] < s.length() && ",]} \n\r\t".indexOf(s.charAt(p[0])) < 0) p[0]++;
        String w = s.substring(a, p[0]);
        if (w.equals("null")) return null;
        if (w.equals("true") || w.equals("false")) return Boolean.valueOf(w);
        return Double.valueOf(w);
    }
    private static String string(String s, int[] p) {
        if (s.charAt(p[0]++) != '"') throw new IllegalArgumentException("string");
        StringBuilder b = new StringBuilder();
        for (char c; (c = s.charAt(p[0]++)) != '"';) {
            if (c != '\\') { b.append(c); continue; }
            char e = s.charAt(p[0]++);
            if (e == 'u') {
                b.append((char) Integer.parseInt(s.substring(p[0], p[0] + 4), 16));
                p[0] += 4;
            } else b.append(e == 'n' ? '\n' : e == 't' ? '\t' : e);
        }
        return b.toString();
    }
    private static Map<?, ?> map(Object o) {
        return o instanceof Map ? (Map<?, ?>) o : Collections.emptyMap();
    }
    private static List<?> list(Object o) {
        return o instanceof List ? (List<?>) o : Collections.emptyList();
    }
    private static double num(Object o) {
        return o instanceof Double ? (Double) o : Double.NaN;
    }
    private static Object at(Map<?, ?> m, String k, int i) {
        List<?> l = list(m.get(k));
        return i < l.size() ? l.get(i) : null;
    }
    private static String str(Object o) { return o instanceof String ? (String) o : ""; }

    // ---- Forecast ----
    public static final class Hour {
        public String time; public double temp; public int code; public boolean day;
    }
    public static final class Day {
        public String date, sunrise, sunset; public double max, min, uvMax; public int code;
    }
    public static final class Forecast {
        public double temp, feels, humidity, wind, uv;
        public int code, offsetSec;
        public boolean day;
        public final List<Hour> hours = new ArrayList<>();
        public final List<Day> days = new ArrayList<>();
    }

    /** Null when the payload is unusable, so it never replaces a good cache. */
    public static Forecast parse(String body) {
        try {
            Map<?, ?> r = map(json(body));
            Map<?, ?> c = map(r.get("current")), h = map(r.get("hourly")), d = map(r.get("daily"));
            Forecast f = new Forecast();
            f.temp = num(c.get("temperature_2m"));
            f.feels = num(c.get("apparent_temperature"));
            f.humidity = num(c.get("relative_humidity_2m"));
            f.wind = num(c.get("wind_speed_10m"));
            f.uv = num(c.get("uv_index"));
            f.code = (int) num(c.get("weather_code"));
            f.day = num(c.get("is_day")) == 1;
            f.offsetSec = (int) num(r.get("utc_offset_seconds"));
            for (int i = 0; i < list(h.get("time")).size(); i++) {
                Hour x = new Hour();
                x.time = str(at(h, "time", i));
                x.temp = num(at(h, "temperature_2m", i));
                x.code = (int) num(at(h, "weather_code", i));
                x.day = num(at(h, "is_day", i)) == 1;
                if (x.time.length() >= 16) f.hours.add(x);
            }
            for (int i = 0; i < list(d.get("time")).size(); i++) {
                Day x = new Day();
                x.date = str(at(d, "time", i));
                x.sunrise = clock(str(at(d, "sunrise", i)));
                x.sunset = clock(str(at(d, "sunset", i)));
                x.max = num(at(d, "temperature_2m_max", i));
                x.min = num(at(d, "temperature_2m_min", i));
                x.uvMax = num(at(d, "uv_index_max", i));
                x.code = (int) num(at(d, "weather_code", i));
                if (x.date.length() == 10) f.days.add(x);
            }
            return Double.isNaN(f.temp) || f.days.isEmpty() ? null : f;
        } catch (RuntimeException e) {
            return null;
        }
    }

    public static String clock(String iso) {
        return iso.length() >= 16 ? iso.substring(11, 16) : "\u2014";
    }

    /** Up to 24 hours from the city's current hour; empty if the cache is too old. */
    public static List<Hour> upcoming(Forecast f, long now) {
        SimpleDateFormat s = new SimpleDateFormat("yyyy-MM-dd'T'HH", Locale.US);
        s.setTimeZone(TimeZone.getTimeZone("UTC"));
        String key = s.format(new Date(now + f.offsetSec * 1000L));
        List<Hour> out = new ArrayList<>();
        for (Hour h : f.hours)
            if (h.time.substring(0, 13).compareTo(key) >= 0 && out.size() < 24) out.add(h);
        return out;
    }

    public static String temp(double celsius, boolean fahrenheit) {
        if (Double.isNaN(celsius)) return "\u2014";
        return Math.round(fahrenheit ? celsius * 9 / 5 + 32 : celsius) + "\u00b0";
    }
    public static String whole(double v) {
        return Double.isNaN(v) ? "\u2014" : String.valueOf(Math.round(v));
    }

    // ---- City search and saved place "lat|lon|name" ----
    public static List<String[]> cities(String body) {
        List<String[]> out = new ArrayList<>();
        try {
            for (Object o : list(map(json(body)).get("results"))) {
                Map<?, ?> m = map(o);
                double la = num(m.get("latitude")), lo = num(m.get("longitude"));
                String name = str(m.get("name")).replace('|', ' ');
                if (name.isEmpty() || Double.isNaN(la) || Double.isNaN(lo)) continue;
                String where = str(m.get("admin1"));
                where += (where.isEmpty() ? "" : ", ") + str(m.get("country"));
                out.add(new String[]{place(la, lo, name), name, where});
            }
        } catch (RuntimeException ignored) {}
        return out;
    }
    /** Coordinates are rounded to about 1 km before they are stored or sent. */
    public static String place(double lat, double lon, String name) {
        return String.format(Locale.US, "%.2f|%.2f|", lat, lon) + name;
    }
    /** Same spot: equal coordinates, or both "My location" (which drifts). */
    public static boolean samePlace(String a, String b) {
        String[] x = a.split("\\|", 3), y = b.split("\\|", 3);
        if (x[2].equals("*") && y[2].equals("*")) return true;
        return x[0].equals(y[0]) && x[1].equals(y[1]);
    }
    /**
     * Place for the second pill: the previous one, Ajman until there is one,
     * or null when that is the place already on screen.
     */
    public static String pillPlace(String previous, String current) {
        String p = previous.split("\\|", 3).length == 3 ? previous : AJMAN;
        return samePlace(p, current) ? null : p;
    }
    public static String forecastUrl(String place) {
        String[] p = place.split("\\|", 3);
        return "https://api.open-meteo.com/v1/forecast?latitude=" + p[0] + "&longitude=" + p[1]
                + "&current=temperature_2m,relative_humidity_2m,apparent_temperature,is_day,weather_code,wind_speed_10m,uv_index"
                + "&hourly=temperature_2m,weather_code,is_day"
                + "&daily=weather_code,temperature_2m_max,temperature_2m_min,sunrise,sunset,uv_index_max"
                + "&timezone=auto&forecast_days=7";
    }

    // ---- Condition + sky ----
    public static final int CLEAR = 0, CLOUD = 1, FOG = 2, RAIN = 3, SNOW = 4, STORM = 5;

    public static int kind(int code) {
        if (code >= 95) return STORM;
        if ((code >= 71 && code <= 77) || code == 85 || code == 86) return SNOW;
        if (code >= 51 && code <= 82) return RAIN;
        if (code == 45 || code == 48) return FOG;
        return code >= 2 ? CLOUD : CLEAR;
    }

    /** True within 45 minutes of sunrise or sunset ("HH:mm"). */
    public static boolean golden(String now, String rise, String set) {
        int n = minutes(now);
        return n >= 0 && (near(n, minutes(rise)) || near(n, minutes(set)));
    }
    private static boolean near(int a, int b) { return b >= 0 && Math.abs(a - b) <= 45; }
    private static int minutes(String t) {
        try { return Integer.parseInt(t.substring(0, 2)) * 60 + Integer.parseInt(t.substring(3, 5)); }
        catch (RuntimeException e) { return -1; }
    }

    /** Top and bottom sky colours; all dark enough for white text. */
    public static int[] sky(int kind, boolean day, boolean golden) {
        if (kind == STORM) return new int[]{0xFF1B1F3A, 0xFF3B3566};
        if (kind == RAIN) return day ? new int[]{0xFF23425F, 0xFF3D607A} : new int[]{0xFF0E1B2D, 0xFF27405A};
        if (kind == SNOW) return new int[]{0xFF34506E, 0xFF52708C};
        if (kind == FOG) return new int[]{0xFF3F4C59, 0xFF626E79};
        if (golden) return new int[]{0xFF2E2A6B, 0xFFA8481F};
        if (kind == CLOUD) return day ? new int[]{0xFF2F567F, 0xFF52718D} : new int[]{0xFF111A30, 0xFF34425C};
        return day ? new int[]{0xFF0B4FA8, 0xFF1577B8} : new int[]{0xFF050A1F, 0xFF25285E};
    }

    /**
     * Sky for the app's light theme: deep twilight and indigo tones for every
     * condition, day and night, so the white text on it stays readable.
     */
    public static int[] lightSky(int kind, boolean day, boolean golden) {
        if (kind == STORM) return new int[]{0xFF22264A, 0xFF3B3766};
        if (kind == RAIN) return day ? new int[]{0xFF1F3D59, 0xFF33546E} : new int[]{0xFF1C2D47, 0xFF324A66};
        if (kind == SNOW) return day ? new int[]{0xFF2C4663, 0xFF40607D} : new int[]{0xFF283C5E, 0xFF3D5578};
        if (kind == FOG) return day ? new int[]{0xFF384451, 0xFF4F5B67} : new int[]{0xFF303A4E, 0xFF465168};
        if (golden) return new int[]{0xFF2E2A6B, 0xFF8F3C1B};
        if (kind == CLOUD) return day ? new int[]{0xFF284B70, 0xFF3D6080} : new int[]{0xFF212C4C, 0xFF39486A};
        return day ? new int[]{0xFF09407F, 0xFF0C578E} : new int[]{0xFF18214D, 0xFF363F78};
    }

    /**
     * Moon's phase angle in degrees at a UTC instant: 0 new, 90 first quarter,
     * 180 full, 270 last quarter. Low-precision series from Meeus,
     * Astronomical Algorithms, ch. 48.
     */
    public static double moonAngle(long utcMs) {
        double t = (utcMs - 946728000000L) / 86400000.0 / 36525.0;
        double d = Math.toRadians(297.8501921 + 445267.1114034 * t);
        double s = Math.toRadians(357.5291092 + 35999.0502909 * t);
        double m = Math.toRadians(134.9633964 + 477198.8675055 * t);
        double i = 180 - Math.toDegrees(d) - 6.289 * Math.sin(m) + 2.100 * Math.sin(s)
                - 1.274 * Math.sin(2 * d - m) - 0.658 * Math.sin(2 * d)
                - 0.214 * Math.sin(2 * m) - 0.110 * Math.sin(d);
        return ((180 - i) % 360 + 360) % 360;
    }

    // ---- Strings ----
    private static final String[][] T = {
            {"title", "Weather", "الطقس"}, {"ajman", "Ajman", "عجمان"},
            {"mine", "My location", "موقعي"}, {"search", "Search city", "ابحث عن مدينة"},
            {"go", "Search", "بحث"}, {"none", "No city found", "لم يتم العثور على مدينة"},
            {"hourly", "Next 24 hours", "الـ24 ساعة القادمة"}, {"week", "7 days", "7 أيام"},
            {"feels", "Feels like", "الحرارة المحسوسة"}, {"humid", "Humidity", "الرطوبة"},
            {"wind", "Wind (km/h)", "الرياح (كم/س)"}, {"uv", "UV index", "مؤشر الأشعة فوق البنفسجية"},
            {"rise", "Sunrise", "الشروق"}, {"set", "Sunset", "الغروب"},
            {"saved", "Updated", "آخر تحديث"}, {"refresh", "Refresh", "تحديث"},
            {"loading", "Loading…", "جارٍ التحميل…"},
            {"offline", "No connection. Showing saved data if any.", "لا يوجد اتصال. تُعرض البيانات المحفوظة إن وجدت."},
            {"denied", "Location not available. Search for a city instead.", "الموقع غير متاح. ابحث عن مدينة."},
            {"open", "Tap to see the weather", "اضغط لعرض الطقس"},
            {"k0", "Clear", "صافٍ"}, {"k1", "Cloudy", "غائم"}, {"k2", "Fog", "ضباب"},
            {"k3", "Rain", "أمطار"}, {"k4", "Snow", "ثلوج"}, {"k5", "Thunderstorm", "عاصفة رعدية"}};

    public static String tr(boolean ar, String key) {
        for (String[] row : T) if (row[0].equals(key)) return row[ar ? 2 : 1];
        return key;
    }
}
