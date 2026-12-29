package com.ahmed.zenallinone;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.*;
import android.view.Gravity;
import android.view.View;
import android.widget.*;

/** Shared look for Currency and Weather: buttons, flags, icons, sun arc, range bar. */
final class Art {
    private Art() {}

    static Drawable ripple(Context c, Drawable bg, float radius) {
        return new RippleDrawable(ColorStateList.valueOf(Ui.pressedFill()), bg,
                Ui.shape(0xFFFFFFFF, radius, c));
    }
    /** 52dp+ pill. Fill 0 means the theme's primary accent gradient. */
    static Button pill(Context c, String label, int fill, int ink) {
        Button b = Ui.button(c, label, fill == 0);
        Drawable bg = fill == 0 ? Ui.accentGradient(c, 999) : Ui.shape(fill, 999, c);
        b.setBackground(ripple(c, bg, 999));
        if (fill != 0) b.setTextColor(ink);
        int side = Ui.dp(c, 20);
        b.setPadding(side, Ui.dp(c, 12), side, Ui.dp(c, 12));
        return b;
    }
    static LinearLayout.LayoutParams gap(Context c, int w, float weight, int top, int end) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, -2, weight);
        p.topMargin = Ui.dp(c, top);
        p.setMarginEnd(Ui.dp(c, end));
        return p;
    }
    /** Two-letter country flag from the currency code; globe for supranational X codes. */
    static String flag(String code) {
        if (code.length() < 2 || code.charAt(0) == 'X') return "\uD83C\uDF10";
        int a = 0x1F1E6 + code.charAt(0) - 'A', b = 0x1F1E6 + code.charAt(1) - 'A';
        return new String(Character.toChars(a)) + new String(Character.toChars(b));
    }
    static TextView badge(Context c, String code, int sizeDp) {
        TextView t = Ui.text(c, flag(code), sizeDp * 0.5f, Ui.TEXT, false);
        t.setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP, sizeDp * 0.52f);
        t.setGravity(Gravity.CENTER);
        t.setBackground(Ui.shape(Ui.CARD2, 999, c));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(Ui.dp(c, sizeDp), Ui.dp(c, sizeDp));
        p.setMarginEnd(Ui.dp(c, 12));
        t.setLayoutParams(p);
        return t;
    }

    // Glyph kinds 0..5 match WeatherLogic.kind; the rest are stat icons.
    static final int FEELS = 6, HUMID = 7, WIND = 8, UV = 9, LOCATE = 10;

    static final class Glyph extends View {
        private final int kind; private final boolean day;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private boolean south;
        Glyph south(boolean s) { south = s; return this; }
        Glyph(Context c, int kind, boolean day) { super(c); this.kind = kind; this.day = day; }

        private void cloud(Canvas cv, float y) {
            p.setStyle(Paint.Style.FILL);
            p.setShader(new LinearGradient(0, y - 7, 0, y + 6, 0xFFFFFFFF, 0xFFB9CBE6, Shader.TileMode.CLAMP));
            cv.drawCircle(9, y, 4, p);
            cv.drawCircle(14, y - 2, 5, p);
            cv.drawRoundRect(3, y - 1, 21, y + 6, 3.5f, 3.5f, p);
            p.setShader(null);
        }
        private void line(Canvas cv, float a, float b, float c, float d, int color) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeWidth(1.7f);
            p.setColor(color);
            cv.drawLine(a, b, c, d, p);
        }
        private void sun(Canvas cv, float x, float y, float r) {
            p.setStyle(Paint.Style.FILL);
            p.setColor(0x33FFC940);
            cv.drawCircle(x, y, r * 1.3f, p);
            p.setShader(new LinearGradient(x - r, y - r, x + r, y + r, 0xFFFFF0A8, 0xFFFFA928, Shader.TileMode.CLAMP));
            cv.drawCircle(x, y, r, p);
            p.setShader(null);
            for (int i = 0; i < 8; i++) {
                float dx = (float) Math.cos(i * Math.PI / 4), dy = (float) Math.sin(i * Math.PI / 4);
                line(cv, x + dx * r * 1.45f, y + dy * r * 1.45f, x + dx * r * 1.9f, y + dy * r * 1.9f, 0xFFFFD45E);
            }
        }
        /** Tonight's real phase: shaded disc, then the sunlit part over it. */
        private void moon(Canvas cv) {
            double angle = WeatherLogic.moonAngle(System.currentTimeMillis());
            float c = (float) Math.cos(Math.toRadians(angle));
            float r = 8, half = Math.max(0.01f, r * Math.abs(c));
            p.setStyle(Paint.Style.FILL);
            p.setColor(0x26FFFFFF);
            cv.drawCircle(12, 12, r, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(0.35f);
            p.setColor(0x66FFFFFF);
            cv.drawCircle(12, 12, r, p);
            p.setStyle(Paint.Style.FILL);
            if (1 - c < 0.01f) return; // new moon: under 0.5% lit
            Path lit = new Path();
            lit.arcTo(new RectF(12 - r, 12 - r, 12 + r, 12 + r), -90, 180, true);
            // Terminator: bows toward the lit limb for a crescent, away for gibbous.
            lit.arcTo(new RectF(12 - half, 12 - r, 12 + half, 12 + r), 90, c > 0 ? -180 : 180);
            lit.close();
            cv.save();
            // Northern view: waxing is lit on the right, waning on the left.
            if ((angle > 180) != south) cv.scale(-1, 1, 12, 12);
            p.setColor(0xFFE8ECFF);
            if (!Ui.DARK) p.setShader(new LinearGradient(6, 5, 18, 19,
                    0xFFF1ECDD, 0xFFD5D5DA, Shader.TileMode.CLAMP));
            cv.drawPath(lit, p);
            p.setShader(null);
            cv.restore();
        }
        @Override protected void onDraw(Canvas cv) {
            float s = Math.min(getWidth(), getHeight()) / 24f;
            cv.translate((getWidth() - 24 * s) / 2, (getHeight() - 24 * s) / 2);
            cv.scale(s, s);
            p.setStyle(Paint.Style.FILL);
            switch (kind) {
                case 0:
                    if (day) { sun(cv, 12, 12, 5); break; }
                    moon(cv);
                    break;
                case 1:
                    if (day) sun(cv, 16, 7, 3.2f);
                    cloud(cv, 14);
                    break;
                case 2:
                    for (int y = 7; y <= 17; y += 5) line(cv, 4, y, 20, y, 0xFFE3EAF2);
                    break;
                case 3: case 4: case 5:
                    cloud(cv, 10);
                    if (kind == 5) {
                        line(cv, 13, 16, 10, 20, 0xFFFFD45E);
                        line(cv, 10, 20, 13, 20, 0xFFFFD45E);
                        line(cv, 13, 20, 11, 23, 0xFFFFD45E);
                    } else for (int x = 8; x <= 16; x += 4) {
                        if (kind == 3) line(cv, x, 18, x - 1.5f, 22, 0xFF9FD8FF);
                        else { p.setStyle(Paint.Style.FILL); p.setColor(0xFFFFFFFF); cv.drawCircle(x, 20, 1.3f, p); }
                    }
                    break;
                case FEELS:
                    line(cv, 12, 4, 12, 15, 0xFFFFFFFF);
                    p.setStyle(Paint.Style.FILL);
                    cv.drawCircle(12, 17.5f, 3.5f, p);
                    break;
                case HUMID:
                    Path d = new Path();
                    d.moveTo(12, 3);
                    d.cubicTo(22, 14, 19, 21, 12, 21);
                    d.cubicTo(5, 21, 2, 14, 12, 3);
                    p.setColor(0xFF9FD8FF);
                    cv.drawPath(d, p);
                    break;
                case LOCATE:
                    p.setStyle(Paint.Style.STROKE);
                    p.setStrokeWidth(1.7f);
                    p.setColor(0xFFFFFFFF);
                    cv.drawCircle(12, 12, 7, p);
                    line(cv, 12, 2, 12, 5, 0xFFFFFFFF);
                    line(cv, 12, 19, 12, 22, 0xFFFFFFFF);
                    line(cv, 2, 12, 5, 12, 0xFFFFFFFF);
                    line(cv, 19, 12, 22, 12, 0xFFFFFFFF);
                    p.setStyle(Paint.Style.FILL);
                    cv.drawCircle(12, 12, 2.5f, p);
                    break;
                case WIND:
                    line(cv, 3, 8, 16, 8, 0xFFFFFFFF);
                    line(cv, 3, 12, 21, 12, 0xFFFFFFFF);
                    line(cv, 3, 16, 13, 16, 0xFFFFFFFF);
                    break;
                default: sun(cv, 12, 12, 4.5f);
            }
        }
    }

    /** Sun's path from rise to set; progress 0..1, outside that the sun is hidden. */
    static final class Arc extends View {
        private final float progress; private final boolean rtl;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        Arc(Context c, float progress, boolean rtl) { super(c); this.progress = progress; this.rtl = rtl; }
        @Override protected void onDraw(Canvas cv) {
            float u = Ui.dp(getContext(), 1), w = getWidth(), h = getHeight(), pad = 14 * u;
            if (rtl) cv.scale(-1, 1, w / 2, 0);
            RectF o = new RectF(pad, pad, w - pad, 2 * h - 3 * pad);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(3 * u);
            p.setColor(0x55FFFFFF);
            cv.drawArc(o, 180, 180, false, p);
            cv.drawLine(0, o.centerY(), w, o.centerY(), p);
            if (progress < 0 || progress > 1) return;
            p.setColor(0xFFFFD45E);
            cv.drawArc(o, 180, 180 * progress, false, p);
            double a = Math.PI * (1 - progress);
            float x = o.centerX() + (float) Math.cos(a) * o.width() / 2;
            float y = o.centerY() - (float) Math.sin(a) * o.height() / 2;
            p.setStyle(Paint.Style.FILL);
            cv.drawCircle(x, y, 8 * u, p);
            p.setColor(0x44FFD45E);
            cv.drawCircle(x, y, 14 * u, p);
        }
    }

    /** This day's low..high within the week's span. */
    static final class Range extends View {
        private final float from, to; private final boolean rtl;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        Range(Context c, float from, float to, boolean rtl) {
            super(c); this.from = from; this.to = to; this.rtl = rtl;
        }
        @Override protected void onDraw(Canvas cv) {
            float w = getWidth(), h = Ui.dp(getContext(), 7), y = (getHeight() - h) / 2;
            if (rtl) cv.scale(-1, 1, w / 2, 0);
            p.setColor(0x44000000);
            cv.drawRoundRect(0, y, w, y + h, h, h, p);
            p.setShader(new LinearGradient(0, 0, w, 0, 0xFF8FD3FF, 0xFFFFC46B, Shader.TileMode.CLAMP));
            cv.drawRoundRect(from * w, y, Math.max(to * w, from * w + h), y + h, h, h, p);
            p.setShader(null);
        }
    }
}
