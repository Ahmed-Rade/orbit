package com.ahmed.zenallinone;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.text.InputType;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.ViewParent;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Locale;

/**
 * Orbit design system: System A (Obsidian Cobalt), flat fills, one
 * accent. Palette fields are MUTABLE, set by Theme.apply() (dark defaults
 * as plain hex literals so JVM tests can load this class). All v1/v2
 * factory signatures kept; every factory adapts to the current palette.
 * v4: font-scale hardening — chips/buttons are single-line, containers
 * wrap (wrapRow/FlowRow) or scroll (scrollRow); see LayoutLogic.
 */
public final class Ui {
    /** True when the dark palette is active (set by Theme.apply). */
    public static boolean DARK = true;
    /** bg. */
    public static int BG = 0xFF0D1014;
    /** surface. */
    public static int BG2 = 0xFF13171D;
    /** card. */
    public static int CARD = 0xFF191E26;
    /** surface. */
    public static int RAISED = 0xFF212732;
    public static int SUBTLE = 0xFF6E788A;
    public static int CARD2 = 0xFF13171D;
    /** stroke_subtle. */
    public static int STROKE = 0xFF272C33;
    /** Resting card edge: white 6% dark, black 6% light. */
    public static int HAIRLINE = 0x0FFFFFFF;
    /** stroke_strong: control borders. */
    public static int STROKE_STRONG = 0xFF5F6A7D;
    /** accent (name kept for callers). */
    public static int TEAL = 0xFF7399E6;
    /** accent_soft (name kept). */
    public static int TEAL_DARK = 0xFF192338;
    /** accent_soft. */
    public static int ACCENT_SOFT = 0xFF192338;
    /** retired: accent. */
    public static int VIOLET = 0xFF7399E6;
    /** text. */
    public static int TEXT = 0xFFE6E9F0;
    /** muted. */
    public static int MUTED = 0xFF8E99AA;
    /** muted. */
    public static int FAINT = 0xFF8E99AA;
    /** red. */
    public static int RED = 0xFFDF7373;
    /** amber. */
    public static int AMBER = 0xFFD9A85B;
    /** green. */
    public static int GREEN = 0xFF5FBE8C;
    /** retired: muted. */
    public static int PINK = 0xFF8E99AA;
    /** retired: accent. */
    public static int BLUE = 0xFF7399E6;
    /** on_accent. */
    public static int ON_ACCENT = 0xFF0B0F17;
    /** accent. */
    public static int ACCENT_1 = 0xFF7399E6;
    /** accent. */
    public static int ACCENT_2 = 0xFF7399E6;
    /** accent. */
    public static int ACCENT_3 = 0xFF7399E6;
    /** dock selected: accent. */
    public static int DOCK_SELECTED = 0xFF7399E6;
    /** dock unselected: muted. */
    public static int DOCK_UNSELECTED = 0xFF8E99AA;
    /** glass fill: 86% dark, 85% light. */
    public static int WIDGET_GLASS_TINT = 0xE613171D;
    /** glass edge: 14% dark, 12% light. */
    public static int WIDGET_GLASS_BORDER = 0x24FFFFFF;

    /**
     * System A (Obsidian Cobalt). Sets every palette field for the given
     * theme. Theme.apply() must call this after (or instead of) its own
     * assignments, otherwise its values replace these.
     */
    public static void applyPalette(boolean dark) {
        DARK = dark;
        HAIRLINE = dark ? 0x0FFFFFFF : 0x0F000000;
        BG = dark ? 0xFF0D1014 : 0xFFF4F6F9;
        BG2 = dark ? 0xFF13171D : 0xFFEAECEF;
        CARD = dark ? 0xFF191E26 : 0xFFFFFFFF;
        RAISED = dark ? 0xFF212732 : 0xFFFFFFFF;
        SUBTLE = dark ? 0xFF6E788A : 0xFF525B6B;
        CARD2 = dark ? 0xFF13171D : 0xFFEAECEF;
        STROKE = dark ? 0xFF272C33 : 0xFFDCE0E8;
        STROKE_STRONG = dark ? 0xFF5F6A7D : 0xFF7E8696;
        TEAL = dark ? 0xFF7399E6 : 0xFF2457C5;
        TEAL_DARK = dark ? 0xFF192338 : 0xFFE8EFFC;
        ACCENT_SOFT = dark ? 0xFF192338 : 0xFFE8EFFC;
        VIOLET = dark ? 0xFF7399E6 : 0xFF2457C5;
        TEXT = dark ? 0xFFE6E9F0 : 0xFF11141A;
        MUTED = dark ? 0xFF8E99AA : 0xFF525B6B;
        FAINT = dark ? 0xFF8E99AA : 0xFF525B6B;
        RED = dark ? 0xFFDF7373 : 0xFFC53030;
        AMBER = dark ? 0xFFD9A85B : 0xFF945E00;
        GREEN = dark ? 0xFF5FBE8C : 0xFF1E744B;
        PINK = dark ? 0xFF8E99AA : 0xFF525B6B;
        BLUE = dark ? 0xFF7399E6 : 0xFF2457C5;
        ON_ACCENT = dark ? 0xFF0B0F17 : 0xFFFFFFFF;
        ACCENT_1 = dark ? 0xFF7399E6 : 0xFF2457C5;
        ACCENT_2 = dark ? 0xFF7399E6 : 0xFF2457C5;
        ACCENT_3 = dark ? 0xFF7399E6 : 0xFF2457C5;
        DOCK_SELECTED = dark ? 0xFF7399E6 : 0xFF2457C5;
        DOCK_UNSELECTED = dark ? 0xFF8E99AA : 0xFF525B6B;
        WIDGET_GLASS_TINT = dark ? 0xE613171D : 0xE6FFFFFF;
        WIDGET_GLASS_BORDER = dark ? 0x24FFFFFF : 0x1F11141A;
    }

    // Shared corner radii (dp).
    public static final float R_CONTROL = 16;
    public static final float R_CARD = 22;
    public static final float R_DIALOG = 24;

    private Ui() {}

    // ---- Arabic helpers ----
    static int dir() {
        return CurrencyScreen.arabic()
                ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR;
    }

    static Locale dateLocale() {
        return CurrencyScreen.arabic() ? Locale.forLanguageTag("ar-AE") : Locale.ENGLISH;
    }

    static String prettyDate(Calendar c) {
        if (!CurrencyScreen.arabic()) return MainActivity.prettyDate(c);
        return new SimpleDateFormat("EEEE، d MMMM yyyy", dateLocale()).format(c.getTime());
    }

    static String ampm(String s) {
        if (!CurrencyScreen.arabic()) return s;
        return s.replace("AM", "ص").replace("PM", "م");
    }

    /** English "n noun(s)", or the matching Arabic plural form. */
    static String count(int n, String enOne, String enMany, String one,
                        String two, String few, String many, String base) {
        if (!CurrencyScreen.arabic()) return n + " " + (n == 1 ? enOne : enMany);
        if (n == 1) return one;
        if (n == 2) return two;
        int r = n % 100;
        return n + " " + (r >= 3 && r <= 10 ? few : r >= 11 ? many : base);
    }

    static String arDuration(int mins) {
        if (mins % 1440 == 0) return count(mins / 1440, "", "", "يوم", "يومين", "أيام", "يومًا", "يوم");
        if (mins % 60 == 0) return count(mins / 60, "", "", "ساعة", "ساعتين", "ساعات", "ساعة", "ساعة");
        return count(mins, "", "", "دقيقة", "دقيقتين", "دقائق", "دقيقة", "دقيقة");
    }

    public static int dp(Context c, float v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    // ---- Font-scale awareness (v4) ----
    // the owner raised the phone font size and non-wrapping chip rows
    // crushed ("High" wrapping letter-by-letter). Rule: text keeps its
    // scaled size; containers wrap/scroll/stack. Pure decisions live in
    // LayoutLogic; these are the Android-side accessors + containers.

    /** System font scale (1.0 = default), sanitised via LayoutLogic. */
    public static float fontScale(Context c) {
        if (c == null) return 1.0f;
        return LayoutLogic.saneFontScale(
                c.getResources().getConfiguration().fontScale);
    }

    /** True at font scale >= 1.15 — switch to roomy/wrapping layouts. */
    public static boolean largeFont(Context c) {
        return LayoutLogic.isLargeFont(fontScale(c));
    }

    /** Screen width in dp (for LayoutLogic width decisions). */
    public static float widthDp(Context c) {
        android.util.DisplayMetrics m = c.getResources().getDisplayMetrics();
        return m.density > 0 ? m.widthPixels / m.density : m.widthPixels;
    }

    /**
     * Make a TextView strictly one line: never wraps (so never wraps
     * letter-by-letter in a squeezed row); ellipsizes at the end only
     * as a last resort. Use on every chip/button/meta label.
     */
    public static void singleLine(TextView t) {
        t.setSingleLine(true);
        t.setMaxLines(1);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setIncludeFontPadding(false);
    }

    /**
     * Tile/card title treatment (v4.1): strictly one line, and
     * autosize-to-fit shrinking at most ~20% from baseSp before
     * ellipsizing is even considered. Every tile title app-wide
     * goes through here — the surviving "Calculato/r" wrap was a
     * tile builder that allowed 2-3 lines instead (see
     * LayoutLogic tile-title notes). Call AFTER setTextSize(base).
     */
    public static void tileTitle(TextView t, float baseSp) {
        singleLine(t);
        // Autosize in dp (baseSp x fontScale) with 1dp steps:
        // finer than whole-sp steps at large font, floor at 80%
        // of the scaled base, never above the scaled base.
        float baseDp = baseSp * fontScale(t.getContext());
        int maxDp = Math.max(9, (int) Math.floor(baseDp));
        int minDp = Math.max(8, (int) Math.ceil(
                LayoutLogic.tileTitleFloorSp(baseDp)));
        t.setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP, baseDp);
        t.setAutoSizeTextTypeUniformWithConfiguration(
                minDp, maxDp, 1,
                android.util.TypedValue.COMPLEX_UNIT_DIP);
    }

    /**
     * Horizontally scrollable row: chips keep natural width and the
     * overflow is reachable by scrolling instead of crushing. No
     * scrollbar, no clipping of press-scale/glass shadows.
     */
    public static HorizontalScrollView scrollRow(Context c, LinearLayout row) {
        HorizontalScrollView sv = new HorizontalScrollView(c);
        sv.setHorizontalScrollBarEnabled(false);
        sv.setVerticalScrollBarEnabled(false);
        sv.setClipToPadding(false);
        sv.setClipChildren(false);
        sv.setFillViewport(false);
        sv.setLayoutParams(matchWrap());
        if (row.getParent() == null) {
            sv.addView(row, new HorizontalScrollView.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        return sv;
    }

    /**
     * Wrapping chip container: children flow left-to-right and wrap to
     * the next line when they run out of width (real FlowRow, not a
     * scroll row). Returned as LinearLayout so existing call sites can
     * treat it like any row; cast to FlowRow for setGapsDp().
     */
    public static LinearLayout wrapRow(Context c) {
        FlowRow f = new FlowRow(c);
        f.setLayoutParams(matchWrap());
        return f;
    }

    /**
     * Flow layout: measures children at natural width (capped at the
     * row width, where single-line children ellipsize as last resort),
     * breaks into lines, centers children vertically within each line.
     * Honours child margins. Extends LinearLayout only so wrapRow()
     * can hand it out as one — orientation/weight are ignored.
     */
    public static class FlowRow extends LinearLayout {
        private int hGap;
        private int vGap;

        public FlowRow(Context c) {
            super(c);
            setOrientation(HORIZONTAL);
            hGap = dp(c, 8);
            vGap = dp(c, 8);
            setClipChildren(false);
            setClipToPadding(false);
        }

        public void setGapsDp(float horizontalDp, float verticalDp) {
            hGap = dp(getContext(), horizontalDp);
            vGap = dp(getContext(), verticalDp);
            requestLayout();
        }

        @Override
        protected boolean checkLayoutParams(ViewGroup.LayoutParams p) {
            return p instanceof LinearLayout.LayoutParams;
        }

        @Override
        protected LinearLayout.LayoutParams generateDefaultLayoutParams() {
            return new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
        }

        @Override
        public LinearLayout.LayoutParams generateLayoutParams(AttributeSet attrs) {
            return new LinearLayout.LayoutParams(getContext(), attrs);
        }

        @Override
        protected LinearLayout.LayoutParams generateLayoutParams(
                ViewGroup.LayoutParams p) {
            if (p instanceof LinearLayout.LayoutParams) {
                return new LinearLayout.LayoutParams((LinearLayout.LayoutParams) p);
            }
            if (p instanceof MarginLayoutParams) {
                return new LinearLayout.LayoutParams((MarginLayoutParams) p);
            }
            return new LinearLayout.LayoutParams(p);
        }

        private static int marginW(View v) {
            ViewGroup.LayoutParams p = v.getLayoutParams();
            return p instanceof MarginLayoutParams
                    ? ((MarginLayoutParams) p).leftMargin
                            + ((MarginLayoutParams) p).rightMargin : 0;
        }

        private static int marginH(View v) {
            ViewGroup.LayoutParams p = v.getLayoutParams();
            return p instanceof MarginLayoutParams
                    ? ((MarginLayoutParams) p).topMargin
                            + ((MarginLayoutParams) p).bottomMargin : 0;
        }

        private static int marginLeft(View v) {
            ViewGroup.LayoutParams p = v.getLayoutParams();
            return p instanceof MarginLayoutParams
                    ? ((MarginLayoutParams) p).leftMargin : 0;
        }

        private static int marginTop(View v) {
            ViewGroup.LayoutParams p = v.getLayoutParams();
            return p instanceof MarginLayoutParams
                    ? ((MarginLayoutParams) p).topMargin : 0;
        }

        @Override
        protected void onMeasure(int widthSpec, int heightSpec) {
            int widthMode = MeasureSpec.getMode(widthSpec);
            int avail = widthMode == MeasureSpec.UNSPECIFIED
                    ? Integer.MAX_VALUE / 2
                    : MeasureSpec.getSize(widthSpec)
                            - getPaddingLeft() - getPaddingRight();
            int x = 0, lineH = 0, widest = 0, totalH = 0;
            boolean lineEmpty = true;
            for (int i = 0; i < getChildCount(); i++) {
                View child = getChildAt(i);
                if (child.getVisibility() == GONE) continue;
                // Cap each child at the row width: a too-wide single-line
                // chip ellipsizes inside itself instead of overflowing.
                int childWidthSpec = MeasureSpec.makeMeasureSpec(
                        Math.max(0, avail - marginW(child)),
                        widthMode == MeasureSpec.UNSPECIFIED
                                ? MeasureSpec.UNSPECIFIED : MeasureSpec.AT_MOST);
                int childHeightSpec = MeasureSpec.makeMeasureSpec(0,
                        MeasureSpec.UNSPECIFIED);
                ViewGroup.LayoutParams lp = child.getLayoutParams();
                if (lp != null && lp.width >= 0) {
                    childWidthSpec = MeasureSpec.makeMeasureSpec(
                            Math.min(lp.width, Math.max(0, avail - marginW(child))),
                            MeasureSpec.EXACTLY);
                }
                if (lp != null && lp.height >= 0) {
                    childHeightSpec = MeasureSpec.makeMeasureSpec(
                            lp.height, MeasureSpec.EXACTLY);
                }
                child.measure(childWidthSpec, childHeightSpec);
                int cw = child.getMeasuredWidth() + marginW(child);
                int ch = child.getMeasuredHeight() + marginH(child);
                if (!lineEmpty && x + hGap + cw > avail) {
                    totalH += lineH + vGap;
                    widest = Math.max(widest, x);
                    x = 0;
                    lineH = 0;
                    lineEmpty = true;
                }
                x += (lineEmpty ? 0 : hGap) + cw;
                lineH = Math.max(lineH, ch);
                lineEmpty = false;
            }
            totalH += lineH;
            widest = Math.max(widest, x);
            int w = widest + getPaddingLeft() + getPaddingRight();
            int h = totalH + getPaddingTop() + getPaddingBottom();
            setMeasuredDimension(resolveSize(w, widthSpec),
                    resolveSize(h, heightSpec));
        }

        @Override
        protected void onLayout(boolean changed, int l, int t, int r, int b) {
            int avail = (r - l) - getPaddingLeft() - getPaddingRight();
            int x = getPaddingLeft();
            int y = getPaddingTop();
            int lineH = 0;
            boolean lineEmpty = true;
            // First pass per line is folded into layout: children are
            // already measured, so line height = max child height on
            // the line; collect the line, then place it centered.
            int i = 0;
            while (i < getChildCount()) {
                int lineStart = i;
                int lineWidth = 0;
                lineH = 0;
                lineEmpty = true;
                while (i < getChildCount()) {
                    View child = getChildAt(i);
                    if (child.getVisibility() == GONE) { i++; continue; }
                    int cw = child.getMeasuredWidth() + marginW(child);
                    int ch = child.getMeasuredHeight() + marginH(child);
                    if (!lineEmpty && lineWidth + hGap + cw > avail) break;
                    lineWidth += (lineEmpty ? 0 : hGap) + cw;
                    lineH = Math.max(lineH, ch);
                    lineEmpty = false;
                    i++;
                }
                int cx = x;
                // FlowRow places its own children, so it mirrors them itself.
                boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
                for (int j = lineStart; j < i; j++) {
                    View child = getChildAt(j);
                    if (child.getVisibility() == GONE) continue;
                    int cw = child.getMeasuredWidth();
                    int ch = child.getMeasuredHeight();
                    ViewGroup.LayoutParams p = child.getLayoutParams();
                    int lead = rtl && p instanceof MarginLayoutParams
                            ? ((MarginLayoutParams) p).rightMargin : marginLeft(child);
                    int left = cx + lead;
                    int top = y + (lineH - ch - marginH(child)) / 2
                            + marginTop(child);
                    if (rtl) left = (r - l) - left - cw;
                    child.layout(left, top, left + cw, top + ch);
                    cx += cw + marginW(child) + hGap;
                }
                y += lineH + vGap;
            }
        }
    }

    /** Flat page colour (name kept for callers). */
    public static GradientDrawable bgGradient() {
        GradientDrawable g = new GradientDrawable();
        g.setColor(BG);
        return g;
    }

    /** Flat primary shape (name kept for callers). */
    public static GradientDrawable accentGradient(Context c, float radiusDp) {
        return shape(TEAL, radiusDp, c);
    }

    public static GradientDrawable shape(int fill, float radiusDp, Context c) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(c, radiusDp));
        return g;
    }

    /**
     * OKLCH-locked tool tint: {icon, well}. Hex values come from
     * REPORT-orbit-tools-colors.md section 4. Keyed by icon name.
     */
    public static int[] toolTint(String icon) {
        switch (icon) {
            case "clock":
            case "alarm":
            case "timer":
            case "calendar":
            case "today":
                return pick(0xFF8EABE1, 0xFF29303D, 0xFF385790, 0xFFEBEEF4);
            case "weather":
                return pick(0xFF66B9CC, 0xFF24313B, 0xFF00657B, 0xFFE6F0F2);
            case "tasks":
            case "check":
            case "currency":
                return pick(0xFF7ABC98, 0xFF263235, 0xFF0C6944, 0xFFE7F0EC);
            case "notes":
            case "quote":
                return pick(0xFFC9A46C, 0xFF302F2F, 0xFF764F00, 0xFFF1EDE6);
            default: // calc, device, orbit (tour): neutral steel
                return pick(0xFFA1ACBB, 0xFF2B3039, 0xFF4F5966, 0xFFEDEEF0);
        }
    }

    private static int[] pick(int darkFg, int darkWell, int lightFg, int lightWell) {
        return DARK ? new int[]{darkFg, darkWell} : new int[]{lightFg, lightWell};
    }

    public static GradientDrawable cardBg(Context c) { return glassBg(c, R_CARD); }

    public static GradientDrawable glassBg(Context c, float radiusDp) {
        GradientDrawable g = shape(surfaceFill(radiusDp), cardRadius(radiusDp), c);
        g.setStroke(Math.max(1, dp(c, 1)), HAIRLINE);
        return g;
    }

    public static GradientDrawable glassTint(Context c, float radiusDp, int tint) {
        // Resting tile: no coloured outline. Circles get a soft tint fill.
        if (radiusDp >= 999) {
            return shape((tint & 0x00FFFFFF) | 0x24000000, radiusDp, c);
        }
        return glassBg(c, radiusDp);
    }

    /** Selected or active state: the only coloured outline. */
    public static GradientDrawable selectedBg(Context c, float radiusDp, int tint) {
        GradientDrawable g = shape(surfaceFill(radiusDp), cardRadius(radiusDp), c);
        g.setStroke(Math.max(1, dp(c, 1.5f)), tint);
        return g;
    }

    /** Inputs and checkboxes keep a visible border. */
    public static GradientDrawable controlBg(Context c, float radiusDp) {
        GradientDrawable g = glassBg(c, radiusDp);
        g.setStroke(Math.max(1, dp(c, 1)), STROKE_STRONG);
        return g;
    }

    /** One radius for every card-sized surface. */
    private static float cardRadius(float r) {
        return r >= 18 && r <= 28 ? R_CARD : r;
    }

    /** Dark tiles sit one tier up; controls and pills keep CARD. */
    private static int surfaceFill(float radiusDp) {
        return DARK && radiusDp >= 18 && radiusDp < 999 ? RAISED : CARD;
    }

    // ---- Soft tile shadow ----

    static final float SHADOW_DP = 2;
    /** Scales the platform shadow (spot 19% by default) to about 9.5%. */
    static final float SHADOW_ALPHA = 0.5f;

    /**
     * The background's own shape with a fixed shadow strength. Needed
     * because a GradientDrawable with a translucent stroke (HAIRLINE)
     * reports outline alpha 0, which casts no shadow at all.
     */
    private static final ViewOutlineProvider SOFT_OUTLINE = new ViewOutlineProvider() {
        @Override public void getOutline(View v, Outline o) {
            Drawable bg = v.getBackground();
            if (bg == null) return;
            bg.getOutline(o);
            if (!o.isEmpty()) o.setAlpha(SHADOW_ALPHA);
        }
    };

    /**
     * Resting soft shadow for a tile or card: static, light theme only.
     * The shape follows later setBackground() calls by itself.
     */
    public static <T extends View> T raise(T v) {
        v.setOutlineProvider(SOFT_OUTLINE);
        v.setElevation(DARK ? 0 : dp(v.getContext(), SHADOW_DP));
        if (!DARK) {
            v.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
                @Override public void onViewAttachedToWindow(View x) { roomForShadow(x); }
                @Override public void onViewDetachedFromWindow(View x) {}
            });
        }
        return v;
    }

    /**
     * For a tile built without card(): call after setBackground().
     * Lifts the fill to the raised tier in dark, then adds the shadow.
     */
    public static <T extends View> T tile(T v) {
        if (DARK && v.getBackground() instanceof GradientDrawable) {
            ((GradientDrawable) v.getBackground()).setColor(RAISED);
        }
        return raise(v);
    }

    /** Stop tight wrappers (no side padding) from cutting the shadow off. */
    private static void roomForShadow(View v) {
        ViewParent p = v.getParent();
        while (p instanceof LinearLayout && ((View) p).getPaddingLeft() == 0
                && ((View) p).getPaddingRight() == 0
                && p.getParent() instanceof ViewGroup) {
            ((ViewGroup) p.getParent()).setClipChildren(false);
            p = p.getParent();
        }
    }

    public static StateListDrawable pressable(Context c, int fill, int pressed,
                                              float radiusDp) {
        StateListDrawable s = new StateListDrawable();
        GradientDrawable p = shape(pressed, radiusDp, c);
        p.setStroke(Math.max(1, dp(c, 1)), HAIRLINE);
        GradientDrawable n = shape(fill, radiusDp, c);
        n.setStroke(Math.max(1, dp(c, 1)), HAIRLINE);
        s.addState(new int[]{android.R.attr.state_pressed}, p);
        s.addState(new int[]{}, n);
        return s;
    }

    /**
     * V4.4.3 quote action buttons: ICONS only (the owner), solid glass
     * circle so the glyph keeps nice contrast on the tinted quote
     * card in BOTH themes — near-opaque fill (dark navy / white),
     * firm 1.5dp tinted stroke, vivid theme tint glyph. 52dp touch
     * target, contentDescription + tooltip carry the label.
     * Tag = the IconView (spin/pop target).
     */
    public static StateListDrawable iconButtonBg(Context c, int tint,
                                                 float radiusDp) {
        int r = Color.red(tint), g = Color.green(tint), b = Color.blue(tint);
        int fill = CARD;
        int pressed = pressedFill();
        GradientDrawable n = shape(fill, radiusDp, c);
        n.setStroke(Math.max(1, dp(c, 1)), HAIRLINE);
        GradientDrawable pr = shape(pressed, radiusDp, c);
        pr.setStroke(Math.max(2, dp(c, 1.5f)),
                Color.argb(255, r, g, b));
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[]{android.R.attr.state_pressed}, pr);
        s.addState(new int[]{}, n);
        return s;
    }

    public static FrameLayout quoteIconButton(Context c, String icon,
                                              String label, int tint) {
        FrameLayout btn = new FrameLayout(c);
        btn.setBackground(iconButtonBg(c, tint, 999));
        btn.setClickable(true);
        btn.setFocusable(true);
        btn.setContentDescription(label);
        btn.setTooltipText(label);
        btn.setMinimumWidth(dp(c, 52));
        btn.setMinimumHeight(dp(c, 52));
        View iv = Icons.make(c, icon, tint, 24);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                dp(c, 24), dp(c, 24), Gravity.CENTER);
        iv.setLayoutParams(lp);
        btn.addView(iv);
        btn.setTag(iv);
        pressFeedback(btn);
        return btn;
    }

    /** Pressed-state fill that reads correctly in the current theme.
     *  V4.3: a touch deeper, matching the weightier press scale so
     *  the finger-down state is unmistakable on glass. */
    static int pressedFill() { return ACCENT_SOFT; }

    // ---- Animation helpers (V4.2: all delegate to Motion) ----

    public static void enter(View v, long delayMs) {
        Motion.enter(v, delayMs);
    }

    /**
     * Run add(0..total-1): the first screens' worth now, the rest a few
     * per frame. A newer call on the same parent cancels the older one.
     */
    static void inChunks(final ViewGroup parent, final int total, boolean all,
                         final java.util.function.IntConsumer add) {
        final Object token = new Object();
        parent.setTag(token);
        int first = all ? total : Math.min(total, 40);
        for (int i = 0; i < first; i++) add.accept(i);
        if (first >= total) return;
        final int[] next = {first};
        parent.post(new Runnable() {
            @Override public void run() {
                if (parent.getTag() != token) return;
                int end = Math.min(total, next[0] + 30);
                while (next[0] < end) add.accept(next[0]++);
                if (next[0] < total) parent.postOnAnimation(this);
            }
        });
    }

    public static void stagger(ViewGroup parent) {
        Motion.stagger(parent);
    }

    /** Press feedback (V4.3: deeper dip, weighted release via
     *  Motion.press — every button/chip/icon factory routes here);
     *  does not consume the click. */
    public static void pressFeedback(final View v) {
        pressFeedback(v, null);
    }

    /**
     * Press feedback plus a touch observer (e.g. Notes long-press popup
     * anchoring at the finger). The observer sees every event; clicks
     * and long-clicks still fire normally.
     */
    public static void pressFeedback(final View v,
                                     final java.util.function.Consumer<MotionEvent> observer) {
        Motion.press(v, observer);
    }

    public static void bounce(View v) {
        Motion.pop(v);
    }

    /**
     * Crossfade ONLY the given views: fade/slide out, run swap (changes
     * their text/content), fade/slide back in. No rebuild, no page flash.
     * dir: +1 forward, -1 back, 0 plain fade.
     */
    public static void crossfade(final Runnable swap, final int dir,
                                 final View... views) {
        Motion.crossfade(swap, dir, views);
    }

    /** Zero a view's margins (FlowRow gaps replace chip right-margins). */
    public static <T extends View> T noMargins(T v) {
        ViewGroup.LayoutParams p = v.getLayoutParams();
        if (p instanceof ViewGroup.MarginLayoutParams) {
            ViewGroup.MarginLayoutParams m = (ViewGroup.MarginLayoutParams) p;
            m.leftMargin = m.topMargin = m.rightMargin = m.bottomMargin = 0;
            v.setLayoutParams(p);
        }
        return v;
    }

    public static LinearLayout.LayoutParams lp(int w, int h) {
        return new LinearLayout.LayoutParams(w, h);
    }

    public static LinearLayout.LayoutParams matchWrap() {
        return lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    public static LinearLayout.LayoutParams weight(float w) {
        LinearLayout.LayoutParams p = lp(0, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.weight = w;
        return p;
    }

    public static LinearLayout column(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    public static LinearLayout row(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    /** Settings card: the standard card on a tinted, stroked surface. */
    public static LinearLayout settingsCard(Context c, int tint) {
        LinearLayout l = card(c);
        l.setBackground(glassTint(c, R_CARD, tint));
        return l;
    }

    /**
     * Shared Settings card header: 54dp icon circle, title, muted
     * subtitle. Title and subtitle wrap freely — never truncated, so
     * large font shows the full text (Backup/Widgets subtitles run
     * past two lines). Returns the row so callers can append a
     * trailing edit icon or chevron. Mirrors in RTL (end margin).
     */
    public static LinearLayout settingsHeader(Context c, String icon, int tint,
                                              String title, String subtitle) {
        LinearLayout head = row(c);
        LinearLayout circle = column(c);
        circle.setGravity(Gravity.CENTER);
        int[] t = toolTint(icon);
        circle.setBackground(shape(t[1], 999, c));
        circle.addView(Icons.make(c, icon, t[0], 26));
        LinearLayout.LayoutParams clp = lp(dp(c, 54), dp(c, 54));
        clp.setMarginEnd(dp(c, 16));
        head.addView(circle, clp);
        LinearLayout mid = column(c);
        TextView name = text(c, title, 16, TEXT, true);
        mid.addView(name);
        TextView body = text(c, subtitle, 14, MUTED, false);
        body.setPadding(0, dp(c, 3), 0, 0);
        mid.addView(body);
        head.addView(mid, weight(1f));
        return head;
    }

    /** The icon view inside a {@link #settingsHeader} row. */
    public static View headerIcon(LinearLayout head) {
        return ((ViewGroup) head.getChildAt(0)).getChildAt(0);
    }

    /** Padded glass card. */
    public static LinearLayout card(Context c) {
        LinearLayout l = column(c);
        l.setBackground(cardBg(c));
        raise(l);
        int p = dp(c, 18);
        l.setPadding(p, p, p, p);
        LinearLayout.LayoutParams lp = matchWrap();
        lp.bottomMargin = dp(c, 14);
        l.setLayoutParams(lp);
        return l;
    }

    public static TextView text(Context c, String s, float sizeSp, int color,
                                boolean bold) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sizeSp);
        t.setTextColor(color);
        t.setIncludeFontPadding(false);
        t.setLineSpacing(dp(c, 3), 1.05f);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    public static TextView title(Context c, String s) {
        TextView t = text(c, s, 30, TEXT, true);
        t.setLetterSpacing(CurrencyScreen.arabic() ? 0f : -0.01f);
        LinearLayout.LayoutParams lp = matchWrap();
        lp.bottomMargin = dp(c, 4);
        t.setLayoutParams(lp);
        return t;
    }

    public static TextView subtitle(Context c, String s) {
        TextView t = text(c, s, 14, MUTED, false);
        LinearLayout.LayoutParams lp = matchWrap();
        lp.bottomMargin = dp(c, 18);
        t.setLayoutParams(lp);
        return t;
    }

    public static TextView sectionLabel(Context c, String s) {
        TextView t = text(c, s.toUpperCase(), 12, MUTED, true);
        t.setLetterSpacing(CurrencyScreen.arabic() ? 0f : 0.14f);
        LinearLayout.LayoutParams lp = matchWrap();
        lp.topMargin = dp(c, 8);
        lp.bottomMargin = dp(c, 10);
        t.setLayoutParams(lp);
        return t;
    }

    public static Button button(Context c, String label, boolean primary) {
        Button b = new Button(c);
        b.setText(label);
        b.setTextSize(15);
        b.setAllCaps(false);
        singleLine(b);   // one line always; ellipsize only as last resort
        b.setMinWidth(0);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setTextColor(primary ? ON_ACCENT : TEXT);
        if (primary) {
            StateListDrawable s = new StateListDrawable();
            s.addState(new int[]{android.R.attr.state_pressed},
                    shape(ACCENT_1, 16, c));
            s.addState(new int[]{}, accentGradient(c, 16));
            b.setBackground(s);
        } else {
            b.setBackground(pressable(c, CARD2, pressedFill(), 16));
        }
        // Slightly tighter sides at large font so labels keep room;
        // minHeight (never fixed height) grows with the text.
        int side = dp(c, largeFont(c) ? 13 : 16);
        b.setPadding(side, dp(c, 12), side, dp(c, 12));
        b.setMinHeight(dp(c, Math.max(52,
                LayoutLogic.minControlHeightDp(fontScale(c)) + 8)));
        b.setStateListAnimator(null);
        pressFeedback(b);
        return b;
    }

    public static Button chip(Context c, String label, boolean selected) {
        Button b = new Button(c);
        b.setText(label);
        styleChip(b, selected);
        b.setTextSize(13);
        b.setAllCaps(false);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        singleLine(b);   // the v4 fix: a chip label can never wrap/crush
        int side = dp(c, largeFont(c) ? 12 : 15);
        b.setPadding(side, dp(c, 7), side, dp(c, 7));
        b.setMinHeight(dp(c, LayoutLogic.minControlHeightDp(fontScale(c))));
        b.setMinWidth(0);
        b.setStateListAnimator(null);
        LinearLayout.LayoutParams lp = lp(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMarginEnd(dp(c, 8));
        b.setLayoutParams(lp);
        pressFeedback(b);
        return b;
    }

    /** (Re)paint a chip's selected state in place — no rebuild needed. */
    public static void styleChip(Button b, boolean selected) {
        Context c = b.getContext();
        b.setTextColor(selected ? ON_ACCENT : MUTED);
        if (selected) {
            StateListDrawable s = new StateListDrawable();
            s.addState(new int[]{android.R.attr.state_pressed},
                    shape(ACCENT_1, 999, c));
            s.addState(new int[]{}, accentGradient(c, 999));
            b.setBackground(s);
        } else {
            b.setBackground(chipIdle(c));
        }
    }

    public static Button iconBtn(Context c, String glyph, int color) {
        Button b = new Button(c);
        b.setText(glyph);
        b.setTextSize(17);
        b.setAllCaps(false);
        singleLine(b);
        b.setTextColor(color);
        b.setBackground(pressable(c, CARD, pressedFill(), R_CONTROL));
        b.setPadding(0, 0, 0, 0);
        b.setMinWidth(dp(c, 44));
        b.setMinHeight(dp(c, 44));
        b.setStateListAnimator(null);
        pressFeedback(b);
        return b;
    }

    public static EditText input(Context c, String hint, boolean multiline) {
        EditText e = new EditText(c);
        e.setHint(hint);
        e.setHintTextColor(FAINT);
        e.setTextColor(TEXT);
        e.setTextSize(16);
        e.setIncludeFontPadding(false);
        e.setMinWidth(0);   // may shrink beside a button; text scrolls
        GradientDrawable box = glassBg(c, R_CONTROL);
        box.setStroke(Math.max(1, dp(c, 1)), STROKE_STRONG);
        e.setBackground(box);
        tintEditText(e);
        int p = dp(c, 14);
        e.setPadding(p, dp(c, 12), p, dp(c, 12));
        if (multiline) {
            e.setInputType(InputType.TYPE_CLASS_TEXT
                    | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                    | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
            e.setGravity(Gravity.TOP | Gravity.START);
            e.setMinLines(6);
        } else {
            e.setInputType(InputType.TYPE_CLASS_TEXT
                    | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
            e.setSingleLine(true);
        }
        return e;
    }

    /** Themed cursor, selection highlight and handles. */
    public static void tintEditText(EditText e) {
        e.setHighlightColor((TEAL & 0x00FFFFFF) | 0x59000000);
        if (android.os.Build.VERSION.SDK_INT < 29) return;
        android.graphics.drawable.Drawable[] d = {e.getTextCursorDrawable(),
                e.getTextSelectHandle(), e.getTextSelectHandleLeft(),
                e.getTextSelectHandleRight()};
        for (int i = 0; i < d.length; i++) {
            if (d[i] == null) continue;
            d[i] = d[i].mutate();
            d[i].setTint(TEAL);
        }
        if (d[0] != null) e.setTextCursorDrawable(d[0]);
        if (d[1] != null) e.setTextSelectHandle(d[1]);
        if (d[2] != null) e.setTextSelectHandleLeft(d[2]);
        if (d[3] != null) e.setTextSelectHandleRight(d[3]);
    }

    // ---- Sliding selection (segmented controls) ----
    // Screens rebuild on rerender, so the last selected rect is kept
    // per key and the pill slides from it inside the new row.
    private static final java.util.HashMap<String, android.graphics.Rect>
            SEL_RECT = new java.util.HashMap<>();
    private static final java.util.HashMap<String, android.animation.ValueAnimator>
            SEL_ANIM = new java.util.HashMap<>();
    private static final java.util.HashMap<String, Long>
            SEL_ARMED = new java.util.HashMap<>();

    /** Call from the tap handler; only tapped changes slide. */
    public static void armSelector(String key) {
        SEL_ARMED.put(key, android.os.SystemClock.uptimeMillis());
    }

    /**
     * Slide {@code sel}'s own background from the previous selection to
     * {@code sel}; {@code idle} is shown under it meanwhile. 200ms
     * ease-out, retargets from the current position on rapid taps.
     */
    public static void slideSelector(final ViewGroup row, final String key,
            final View sel, final android.graphics.drawable.Drawable idle) {
        row.getViewTreeObserver().addOnPreDrawListener(
                new android.view.ViewTreeObserver.OnPreDrawListener() {
            @Override public boolean onPreDraw() {
                row.getViewTreeObserver().removeOnPreDrawListener(this);
                runSlide(row, key, sel, idle);
                return true;
            }
        });
        row.invalidate();
    }

    private static void runSlide(final ViewGroup row, final String key,
            final View sel, final android.graphics.drawable.Drawable idle) {
        android.animation.ValueAnimator old = SEL_ANIM.remove(key);
        if (old != null) old.cancel();
        final android.graphics.Rect to = new android.graphics.Rect(
                sel.getLeft(), sel.getTop(), sel.getRight(), sel.getBottom());
        android.graphics.Rect prev = SEL_RECT.get(key);
        final android.graphics.Rect cur = new android.graphics.Rect(
                prev == null ? to : prev);
        SEL_RECT.put(key, cur);
        Long armed = SEL_ARMED.remove(key);
        final android.graphics.drawable.Drawable pill = sel.getBackground();
        if (armed == null || pill == null || cur.equals(to)
                || android.os.SystemClock.uptimeMillis() - armed > 600L
                || Motion.reducedMotion(row.getContext())) {
            cur.set(to);
            return;
        }
        final android.graphics.Rect from = new android.graphics.Rect(cur);
        final android.graphics.drawable.Drawable base = row.getBackground();
        final android.graphics.drawable.Drawable slide =
                new android.graphics.drawable.Drawable() {
            @Override public void draw(android.graphics.Canvas cv) {
                if (base != null) {
                    base.setBounds(getBounds());
                    base.draw(cv);
                }
                pill.setBounds(cur);
                pill.draw(cv);
            }
            @Override public void setAlpha(int a) {}
            @Override public void setColorFilter(android.graphics.ColorFilter f) {}
            @Override public int getOpacity() {
                return android.graphics.PixelFormat.TRANSLUCENT;
            }
        };
        final TextView label = sel instanceof TextView ? (TextView) sel : null;
        final int color = label != null ? label.getCurrentTextColor() : 0;
        sel.setBackground(idle);
        row.setBackground(slide);
        final android.animation.ValueAnimator va =
                android.animation.ValueAnimator.ofFloat(0f, 1f);
        va.setDuration(200L);
        va.setInterpolator(new android.view.animation.DecelerateInterpolator(1.8f));
        va.addUpdateListener(an -> {
            float f = (Float) an.getAnimatedValue();
            cur.set(Math.round(from.left + (to.left - from.left) * f),
                    Math.round(from.top + (to.top - from.top) * f),
                    Math.round(from.right + (to.right - from.right) * f),
                    Math.round(from.bottom + (to.bottom - from.bottom) * f));
            // Stay readable until the pill is underneath.
            if (label != null && sel.getBackground() == idle) {
                label.setTextColor(f < 0.5f ? TEXT : color);
            }
            slide.invalidateSelf();
            row.invalidate();
        });
        va.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator an) {
                if (row.getBackground() == slide) row.setBackground(base);
                // Untouched since we swapped it: hand the pill back.
                if (sel.getBackground() == idle) {
                    sel.setBackground(pill);
                    if (label != null) label.setTextColor(color);
                }
            }
        });
        SEL_ANIM.put(key, va);
        va.start();
    }

    /** Unselected chip look, for slideSelector. */
    public static android.graphics.drawable.Drawable chipIdle(Context c) {
        StateListDrawable s = new StateListDrawable();
        GradientDrawable p = shape(pressedFill(), 999, c);
        p.setStroke(Math.max(1, dp(c, 1)), STROKE_STRONG);
        GradientDrawable n = shape(CARD, 999, c);
        n.setStroke(Math.max(1, dp(c, 1)), STROKE_STRONG);
        s.addState(new int[]{android.R.attr.state_pressed}, p);
        s.addState(new int[]{}, n);
        return s;
    }

    public static View spacer(Context c, int heightDp) {
        View v = new View(c);
        v.setLayoutParams(lp(ViewGroup.LayoutParams.MATCH_PARENT, dp(c, heightDp)));
        return v;
    }

    /**
     * Horizontal flex spacer for a row (pushes siblings apart).
     * Height is pinned to 1dp on purpose: a plain View with
     * WRAP_CONTENT height measures to the full AT_MOST spec size
     * (View.getDefaultSize), so `new View(c)` + weight() in a row
     * silently expands the row to the whole viewport height and
     * pushes everything below it off-screen — the V4.4.3 task
     * editor bug (header chips centred mid-screen, body below
     * the fold). Never use a bare View with weight() in a row.
     */
    public static View flexSpacer(Context c) {
        View v = new View(c);
        v.setLayoutParams(new LinearLayout.LayoutParams(0, dp(c, 1), 1f));
        return v;
    }

    public static View divider(Context c) {
        View v = new View(c);
        v.setBackgroundColor(STROKE);
        LinearLayout.LayoutParams lp = lp(ViewGroup.LayoutParams.MATCH_PARENT,
                Math.max(1, dp(c, 1)));
        lp.topMargin = dp(c, 12);
        lp.bottomMargin = dp(c, 12);
        v.setLayoutParams(lp);
        return v;
    }

    /**
     * Vertical flex spacer: pinned 0 height + weight, so in a
     * viewport-height LinearLayout it absorbs spare height and
     * collapses to exactly 0 when content is taller (plain-flow
     * stacks then scroll; children can never overlap). Never use
     * a bare View with WRAP_CONTENT height as a spacer — it claims
     * the full AT_MOST spec (task-editor bug, V4.4.4).
     */
    public static View vFlexSpacer(Context c) {
        View v = new View(c);
        v.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        return v;
    }


    /** Space between the Back circle and the screen title, on every tool. */
    static final int BACK_GAP_DP = 16;

    /**
     * Header space for the floating Back button (BackButtonOverlay),
     * which is drawn over this spot and stays put while the page scrolls.
     */
    static View backButton(final MainActivity a, boolean onSky) {
        View space = new View(a);
        LinearLayout.LayoutParams lp = lp(dp(a, 44), dp(a, 44));
        lp.gravity = Gravity.TOP;
        space.setLayoutParams(lp);
        space.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return space;
    }

    /** Back button + screen title on one line. */
    /** 40dp tinted icon well that sits between Back and a screen title. */
    static View headerWell(Context c, String icon) {
        int[] t = toolTint(icon);
        LinearLayout well = column(c);
        well.setGravity(Gravity.CENTER);
        well.setBackground(shape(t[1], 12, c));
        well.addView(Icons.make(c, icon, t[0], 22));
        LinearLayout.LayoutParams lp = lp(dp(c, 40), dp(c, 40));
        lp.setMarginStart(dp(c, BACK_GAP_DP));
        well.setLayoutParams(lp);
        return well;
    }

    static LinearLayout toolHeader(MainActivity a, String icon, View title) {
        LinearLayout head = row(a);
        head.setClipChildren(false);
        // Back sits on the side its arrow points to, on any screen.
        head.setLayoutDirection(CurrencyScreen.arabic()
                ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        head.addView(backButton(a, false));
        head.addView(headerWell(a, icon));
        title.setPaddingRelative(dp(a, 12), 0, 0, 0);
        head.addView(title, weight(1f));
        LinearLayout.LayoutParams lp = matchWrap();
        lp.bottomMargin = dp(a, 10);
        head.setLayoutParams(lp);
        return head;
    }

    /** Scroll page over the gradient with standard padding. */
    public static ScrollView page(Context c, LinearLayout inner) {
        ScrollView sv = new ScrollView(c);
        sv.setFillViewport(true);
        sv.setBackground(bgGradient());
        sv.setVerticalScrollBarEnabled(false);
        sv.setClipChildren(false);
        inner.setClipChildren(false);
        inner.setPadding(dp(c, 20), dp(c, 22), dp(c, 20), dp(c, 30));
        sv.addView(inner, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        return sv;
    }

    /** Designed empty state: tinted icon circle + centred line. */
    public static LinearLayout emptyState(Context c, String icon, String msg) {
        LinearLayout box = column(c);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setPadding(dp(c, 16), dp(c, 24), dp(c, 16), dp(c, 24));
        box.setLayoutParams(matchWrap());
        LinearLayout circle = column(c);
        circle.setGravity(Gravity.CENTER);
        int[] t = toolTint(icon);
        circle.setBackground(shape(t[1], 999, c));
        circle.addView(Icons.make(c, icon, t[0], 30));
        LinearLayout.LayoutParams clp = lp(dp(c, 68), dp(c, 68));
        clp.bottomMargin = dp(c, 14);
        box.addView(circle, clp);
        TextView tv = text(c, msg, 15, MUTED, false);
        tv.setGravity(Gravity.CENTER);
        box.addView(tv, matchWrap());
        return box;
    }
}
