package com.ahmed.zenallinone;

import android.content.Context;
import android.content.res.Configuration;

/**
 * Orbit v3 theme: Follow phone / Light / Dark.
 *
 * Palette constants are plain hex int literals (no Color.parseColor), and
 * resolveDark()/contrastRatio() are pure, so tests/DesignTest.java can load
 * and exercise this class on a plain JVM. apply() pushes the resolved
 * palette into Ui's mutable fields; every Ui factory then adapts.
 *
 * Contrast (WCAG): body TEXT and MUTED are >= 4.5:1 against BG in both
 * themes (dark ~17.8 / ~9.1, light ~15.5 / ~7.3); FAINT also clears 4.5.
 */
public final class Theme {
    public static final int MODE_FOLLOW = 0;
    public static final int MODE_LIGHT = 1;
    public static final int MODE_DARK = 2;

    private static final String KEY = "theme_mode";

    // ---- Dark palette (deep navy glass, teal/violet accents) ----
    public static final int DARK_BG = 0xFF0A0F1E;
    public static final int DARK_BG2 = 0xFF0C1322;
    public static final int DARK_CARD = 0x18FFFFFF;   // ~9% white glass
    public static final int DARK_CARD2 = 0x24FFFFFF;  // ~14% white glass
    public static final int DARK_STROKE = 0x34FFFFFF; // hairline light
    public static final int DARK_TEAL = 0xFF2DD4BF;
    public static final int DARK_TEAL_DARK = 0xFF0B2E2A;
    public static final int DARK_VIOLET = 0xFFA78BFA;
    public static final int DARK_TEXT = 0xFFF4F7FA;
    public static final int DARK_MUTED = 0xFFA7B4C4;
    public static final int DARK_FAINT = 0xFF95A5BA;
    public static final int DARK_RED = 0xFFF87171;
    public static final int DARK_AMBER = 0xFFFBBF24;
    public static final int DARK_GREEN = 0xFF34D399;
    public static final int DARK_PINK = 0xFFF472B6;
    public static final int DARK_BLUE = 0xFF60A5FA;
    public static final int DARK_ON_ACCENT = 0xFF04211C;
    public static final int DARK_ACCENT_1 = 0xFF14B8A6;
    public static final int DARK_ACCENT_2 = 0xFF2DD4BF;
    public static final int DARK_ACCENT_3 = 0xFF818CF8;
    // V4.3.2 dock selected icon: brighter than TEAL so it pops
    // inside the capsule over busy content scrolling behind the
    // frosted dock (the owner: selected colours washed out). Same
    // value as WidgetStyleLogic.accentArgb(true), proven there.
    public static final int DARK_DOCK_SELECTED = 0xFF99F6E4;
    // V4.3.5: dock unselected, bolder than MUTED. (V4.3.6:
    // washed selected icon was draw order — capsule elevation
    // composited it over the icon; see MainActivity navBar.)
    public static final int DARK_DOCK_UNSELECTED = 0xFFD7E3F0;

    // ---- Light palette (soft off-white, white glass, deep accents) ----
    public static final int LIGHT_BG = 0xFFF4F7F5;
    public static final int LIGHT_BG2 = 0xFFEDF3F0;
    public static final int LIGHT_CARD = 0xC7FFFFFF;   // white glass
    public static final int LIGHT_CARD2 = 0xE8FFFFFF;  // near-opaque white
    public static final int LIGHT_STROKE = 0x2414201D; // hairline dark
    public static final int LIGHT_TEAL = 0xFF0F766E;
    public static final int LIGHT_TEAL_DARK = 0xFFCCFBF1;
    public static final int LIGHT_VIOLET = 0xFF6D28D9;
    public static final int LIGHT_TEXT = 0xFF14201D;
    public static final int LIGHT_MUTED = 0xFF43554F;
    public static final int LIGHT_FAINT = 0xFF5C6E68;
    public static final int LIGHT_RED = 0xFFB91C1C;
    public static final int LIGHT_AMBER = 0xFF92400E;
    public static final int LIGHT_GREEN = 0xFF047857;
    public static final int LIGHT_PINK = 0xFFBE185D;
    public static final int LIGHT_BLUE = 0xFF1D4ED8;
    public static final int LIGHT_ON_ACCENT = 0xFFFFFFFF;
    public static final int LIGHT_ACCENT_1 = 0xFF0F766E;
    public static final int LIGHT_ACCENT_2 = 0xFF0E7490;
    public static final int LIGHT_ACCENT_3 = 0xFF6D28D9;
    // V4.3.2 dock selected icon (light): deeper than TEAL, same
    // value as WidgetStyleLogic.accentArgb(false).
    public static final int LIGHT_DOCK_SELECTED = 0xFF022C22;
    public static final int LIGHT_DOCK_UNSELECTED = 0xFF1E332C;

    // Destructive fill: white label stays >= 4.5:1 in both themes.
    public static final int DANGER = 0xFFDC2626;
    public static final int DANGER_PRESSED = 0xFFB91C1C;
    public static final int ON_DANGER = 0xFFFFFFFF;
    public static final int DARK_DIVIDER = 0x1FFFFFFF;
    public static final int LIGHT_DIVIDER = 0x1A14201D;

    private Theme() {}

    /** Stored mode; defaults to MODE_FOLLOW, clamped to a valid value. */
    public static int mode(Context c) {
        try {
            int m = Integer.parseInt(new Store(c).getString(KEY, "0"));
            return (m == MODE_LIGHT || m == MODE_DARK) ? m : MODE_FOLLOW;
        } catch (Exception e) {
            return MODE_FOLLOW;
        }
    }

    public static void setMode(Context c, int mode) {
        int m = (mode == MODE_LIGHT || mode == MODE_DARK) ? mode : MODE_FOLLOW;
        new Store(c).putString(KEY, Integer.toString(m));
    }

    /** Pure resolution: explicit Light/Dark win, Follow uses the system. */
    public static boolean resolveDark(int mode, boolean systemDark) {
        if (mode == MODE_DARK) return true;
        if (mode == MODE_LIGHT) return false;
        return systemDark;
    }

    public static boolean isDark(Context c) {
        int night = c.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK;
        return resolveDark(mode(c), night == Configuration.UI_MODE_NIGHT_YES);
    }

    /**
     * Push the resolved palette into Ui's mutable fields.
     * Returns true if the dark palette was applied. Call before building
     * any views (MainActivity.onCreate / applyTheme).
     */
    public static boolean apply(Context c) {
        boolean dark = isDark(c);
        Ui.DARK = dark;
        if (dark) {
            Ui.BG = DARK_BG;           Ui.BG2 = DARK_BG2;
            Ui.CARD = DARK_CARD;       Ui.CARD2 = DARK_CARD2;
            Ui.STROKE = DARK_STROKE;   Ui.TEAL = DARK_TEAL;
            Ui.TEAL_DARK = DARK_TEAL_DARK; Ui.VIOLET = DARK_VIOLET;
            Ui.TEXT = DARK_TEXT;       Ui.MUTED = DARK_MUTED;
            Ui.FAINT = DARK_FAINT;     Ui.RED = DARK_RED;
            Ui.AMBER = DARK_AMBER;     Ui.GREEN = DARK_GREEN;
            Ui.PINK = DARK_PINK;       Ui.BLUE = DARK_BLUE;
            Ui.ON_ACCENT = DARK_ON_ACCENT;
            Ui.ACCENT_1 = DARK_ACCENT_1;
            Ui.ACCENT_2 = DARK_ACCENT_2;
            Ui.ACCENT_3 = DARK_ACCENT_3;
            Ui.DOCK_SELECTED = DARK_DOCK_SELECTED;
            Ui.DOCK_UNSELECTED = DARK_DOCK_UNSELECTED;
        } else {
            Ui.BG = LIGHT_BG;          Ui.BG2 = LIGHT_BG2;
            Ui.CARD = LIGHT_CARD;      Ui.CARD2 = LIGHT_CARD2;
            Ui.STROKE = LIGHT_STROKE;  Ui.TEAL = LIGHT_TEAL;
            Ui.TEAL_DARK = LIGHT_TEAL_DARK; Ui.VIOLET = LIGHT_VIOLET;
            Ui.TEXT = LIGHT_TEXT;      Ui.MUTED = LIGHT_MUTED;
            Ui.FAINT = LIGHT_FAINT;    Ui.RED = LIGHT_RED;
            Ui.AMBER = LIGHT_AMBER;    Ui.GREEN = LIGHT_GREEN;
            Ui.PINK = LIGHT_PINK;      Ui.BLUE = LIGHT_BLUE;
            Ui.ON_ACCENT = LIGHT_ON_ACCENT;
            Ui.ACCENT_1 = LIGHT_ACCENT_1;
            Ui.ACCENT_2 = LIGHT_ACCENT_2;
            Ui.ACCENT_3 = LIGHT_ACCENT_3;
            Ui.DOCK_SELECTED = LIGHT_DOCK_SELECTED;
            Ui.DOCK_UNSELECTED = LIGHT_DOCK_UNSELECTED;
        }
        return dark;
    }

    /** WCAG 2.x contrast ratio between two ARGB colors (alpha ignored). Pure. */
    public static double contrastRatio(int fg, int bg) {
        double l1 = luminance(fg), l2 = luminance(bg);
        double hi = Math.max(l1, l2), lo = Math.min(l1, l2);
        return (hi + 0.05) / (lo + 0.05);
    }

    private static double luminance(int argb) {
        return 0.2126 * linear((argb >> 16) & 0xFF)
                + 0.7152 * linear((argb >> 8) & 0xFF)
                + 0.0722 * linear(argb & 0xFF);
    }

    private static double linear(int channel8) {
        double s = channel8 / 255.0;
        return s <= 0.03928 ? s / 12.92 : Math.pow((s + 0.055) / 1.055, 2.4);
    }
}
