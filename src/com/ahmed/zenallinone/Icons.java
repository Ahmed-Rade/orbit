package com.ahmed.zenallinone;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.graphics.RectF;
import android.os.SystemClock;
import android.view.View;

/**
 * Custom Canvas-drawn line icons (no unicode glyphs). v3: thin elegant
 * strokes — the owner found v2 way too bold. (v2 also set the stroke width in
 * device px BEFORE scaling the canvas, multiplying it again; here the
 * width is in 24-grid units on the already-scaled canvas.) Drawing is
 * inset ~1 grid unit so nothing clips at the view edges.
 */
public final class Icons {
    /** Stroke width in 24x24 grid units. 2dp on the 24dp grid (icon rules). */
    public static final float STROKE_UNITS = 2.0f;

    /**
     * Shuffle geometry (24-grid): two crossing arrows whose heads point
     * outward to the right — top-left shaft ends bottom-right, bottom-left
     * shaft ends top-right. {startX, startY, tipX, tipY} per arrow; the
     * barbs sit SHUFFLE_BARB units left of the tip, +/- SHUFFLE_BARB in Y,
     * so each tip is the rightmost point of its arrow. Pure constants so
     * JVM tests can sanity-check the glyph without a Canvas.
     */
    public static final float[] SHUFFLE_A = {4.2f, 6.8f, 19.8f, 17.2f};
    public static final float[] SHUFFLE_B = {4.2f, 17.2f, 19.8f, 6.8f};
    public static final float SHUFFLE_BARB = 3.1f;

    /**
     * Reset/refresh geometry (24-grid, Orbit v4.1 redraw). The old
     * glyph drew an arc ending at lower-left with a detached
     * arrowhead floating at top-right, pointing nowhere along the
     * arc — the owner's "weird reset arrow". Now: one clean clockwise
     * circular arrow. The arc (centre 12,12, radius RESET_RADIUS)
     * starts at RESET_START_DEG (upper right, Android canvas angles
     * run clockwise) and sweeps RESET_SWEEP_DEG clockwise, ending
     * just left of top; the arrowhead tip sits one step beyond the
     * arc end along the clockwise tangent there (pointing right),
     * with barbs symmetric about that tangent. Pure constants so
     * JVM tests can verify the geometry without a Canvas.
     */
    public static final float RESET_RADIUS = 7.4f;
    public static final float RESET_START_DEG = -55f;
    public static final float RESET_SWEEP_DEG = 320f;
    /** Arrowhead tip {x, y}: arc end + 3.0 along the clockwise tangent. */
    public static final float[] RESET_TIP = {14.34f, 4.37f};
    /** Arrowhead barbs {x, y}, symmetric about the tangent line. */
    public static final float[] RESET_BARB_A = {10.55f, 2.39f};
    public static final float[] RESET_BARB_B = {10.95f, 6.97f};

    /**
     * Task priority glyphs (V4.3, replaces Low/Normal/High text):
     * one chevron-down (Low), equals bars (Normal), double
     * chevron-up (High) — direction + count both escalate, same
     * thin stroke as every other icon. Pure mapping so JVM tests
     * can pin it; out-of-range priorities clamp to the ends
     * (data model stays 0/1/2).
     */
    public static String priorityKind(int priority) {
        if (priority <= 0) return "prioLow";
        if (priority >= 2) return "prioHigh";
        return "prioNormal";
    }

    private Icons() {}

    public static View make(Context c, String kind, int color, float sizeDp) {
        IconView v = new IconView(c, kind, color);
        int s = Ui.dp(c, sizeDp);
        v.setLayoutParams(new android.widget.LinearLayout.LayoutParams(s, s));
        return v;
    }

    public static final class IconView extends View {
        private String kind;
        private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);

        public IconView(Context c, String kind, int color) {
            super(c);
            this.kind = kind;
            stroke.setStyle(Paint.Style.STROKE);
            stroke.setStrokeCap(Paint.Cap.ROUND);
            stroke.setStrokeJoin(Paint.Join.ROUND);
            stroke.setStrokeWidth(STROKE_UNITS);
            stroke.setColor(color);
            fill.setStyle(Paint.Style.FILL);
            fill.setColor(color);
        }

        public void setColor(int color) {
            stroke.setColor(color);
            fill.setColor(color);
            invalidate();
        }

        /** Stroke width in 24-grid units (dock selected icon). */
        public void setStrokeUnits(float units) {
            stroke.setStrokeWidth(units);
            invalidate();
        }

        /** Swap the glyph in place (e.g. heart <-> heartFill), no rebuild. */
        public void setKind(String kind) {
            this.kind = kind;
            invalidate();
        }

        private boolean active;

        /** Filled = selected (dock). */
        public void setActive(boolean on) {
            if (on != active) { active = on; invalidate(); }
        }

        public String getKind() { return kind; }

        // Tap animation: clock-driven, so no per-frame allocations.
        private long startMs;
        private boolean fadeOnly, fresh = true;
        private float t, w, draw = 1f;
        private final Path scratch = new Path(), segment = new Path();
        private final RectF rect = new RectF();
        private final PathMeasure measure = new PathMeasure();
        private final int[] where = new int[2];
        // Carries motion onto a rebuilt button at the same spot.
        private static long lastStart;
        private static int lastX, lastY;
        private static String lastKind = "";

        /** Start (or cleanly restart) this glyph's tap animation. */
        public void play() {
            startMs = SystemClock.uptimeMillis();
            fadeOnly = Motion.reducedMotion(getContext());
            fresh = false;
            getLocationOnScreen(where);
            lastStart = startMs;
            lastX = where[0];
            lastY = where[1];
            lastKind = family(kind);
            invalidate();
        }

        private static String family(String k) {
            if (k == null) return "";
            return "pause".equals(k) ? "play" : k;
        }

        private void adopt() {
            fresh = false;
            if (SystemClock.uptimeMillis() - lastStart >= duration(kind)
                    || !lastKind.equals(family(kind))) return;
            getLocationOnScreen(where);
            int slop = Ui.dp(getContext(), 6);
            if (Math.abs(where[0] - lastX) > slop || Math.abs(where[1] - lastY) > slop) return;
            startMs = lastStart;
            fadeOnly = Motion.reducedMotion(getContext());
        }

        private static int duration(String k) {
            switch (k == null ? "" : k) {
                case "today": case "tools": case "settings": return 420;
                default: return 200;
            }
        }

        private static float dockSpring(float x) {
            return 2f * (float) (Math.exp(-3 * x) * Math.sin(2.5 * Math.PI * x)) * (1 - x);
        }

        private static float easeOut(float x) { float r = 1 - x; return 1 - r * r * r; }
        private static float smooth(float x) { return x * x * (3 - 2 * x); }

        /** 0 -> 1 -> 0 with a soft turnaround at 40%. */
        private static float outAndBack(float x) {
            return x < 0.4f ? smooth(x / 0.4f) : 1 - smooth((x - 0.4f) / 0.6f);
        }

        /** Dip, then 1% overshoot. */
        private static float heartScale(float x) {
            return x < 0.35f ? 1 - 0.14f * (float) Math.sin(Math.PI * x / 0.35f)
                    : 1 + 0.01f * (float) Math.sin(Math.PI * (x - 0.35f) / 0.65f);
        }

        private Path scratch() { scratch.reset(); return scratch; }

        private RectF rf(float l, float t, float r, float b) {
            rect.set(l, t, r, b);
            return rect;
        }

        private void drawOn(Canvas cv, Path p) {
            if (draw >= 1f) { cv.drawPath(p, stroke); return; }
            measure.setPath(p, false);
            segment.reset();
            measure.getSegment(0, measure.getLength() * draw, segment, true);
            cv.drawPath(segment, stroke);
        }

        private void wave(Canvas cv, RectF oval, float delay) {
            int alpha = stroke.getAlpha();
            if (t > 0) {
                float k = Math.max(0f, Math.min(1f, (t - delay) / 0.5f));
                stroke.setAlpha(Math.round(alpha * k));
            }
            cv.drawArc(oval, -55, 110, false, stroke);
            stroke.setAlpha(alpha);
        }

        private void arrow(Canvas cv, float[] s, float dx, float dy) {
            cv.save();
            cv.translate(dx, dy);
            Path p = scratch();
            p.moveTo(s[0], s[1]);
            p.cubicTo(10.5f, s[1], 13.5f, s[3], s[2] - 1.2f, s[3]);
            p.lineTo(s[2], s[3]);
            cv.drawPath(p, stroke);
            path(cv, false, s[2] - SHUFFLE_BARB, s[3] - SHUFFLE_BARB, s[2], s[3],
                    s[2] - SHUFFLE_BARB, s[3] + SHUFFLE_BARB);
            cv.restore();
        }

        // Fixed-arity overloads win over varargs: no array per frame.
        private void path(Canvas cv, boolean filled, float a, float b,
                          float c, float d, float e, float f) {
            Path p = scratch();
            p.moveTo(a, b); p.lineTo(c, d); p.lineTo(e, f);
            cv.drawPath(p, filled ? fill : stroke);
        }

        private void path(Canvas cv, boolean filled, float a, float b, float c, float d,
                          float e, float f, float g, float h) {
            Path p = scratch();
            p.moveTo(a, b); p.lineTo(c, d); p.lineTo(e, f); p.lineTo(g, h);
            cv.drawPath(p, filled ? fill : stroke);
        }

        private void path(Canvas cv, boolean filled, float a, float b, float c, float d,
                          float e, float f, float g, float h, float i, float j) {
            Path p = scratch();
            p.moveTo(a, b); p.lineTo(c, d); p.lineTo(e, f); p.lineTo(g, h); p.lineTo(i, j);
            cv.drawPath(p, filled ? fill : stroke);
        }

        @Override
        protected void onDraw(Canvas cv) {
            float vw = getWidth(), h = getHeight();
            float u = Math.min(vw, h) / 24f;
            if (fresh) adopt();
            t = 0f;
            if (startMs != 0) {
                float k = (SystemClock.uptimeMillis() - startMs) / (float) duration(kind);
                if (k >= 1f) startMs = 0; else t = Math.max(0.001f, k);
            }
            float fade = fadeOnly ? (float) Math.sin(Math.PI * t) : 0f;
            boolean moving = t > 0 && !fadeOnly;
            float pose = moving ? t : 0f;
            int strokeAlpha = stroke.getAlpha(), fillAlpha = fill.getAlpha();
            if (fade > 0) {
                stroke.setAlpha(Math.round(strokeAlpha * (1 - 0.45f * fade)));
                fill.setAlpha(Math.round(fillAlpha * (1 - 0.45f * fade)));
            }
            t = pose;
            w = moving ? outAndBack(pose) : 0f;
            draw = moving ? easeOut(pose) : 1f;
            cv.save();
            cv.translate(vw / 2f, h / 2f);
            cv.scale(u, u); // true 24 grid: 2 units = 2dp at 24dp
            // Only directional glyphs mirror. Chevrons are already swapped by callers.
            if (CurrencyScreen.arabic() && ("back".equals(kind) || "sound".equals(kind)))
                cv.scale(-1f, 1f);
            cv.translate(-12f, -12f);
            drawIcon(cv);
            cv.restore();
            stroke.setAlpha(strokeAlpha);
            fill.setAlpha(fillAlpha);
            if (startMs != 0) postInvalidateOnAnimation();
        }

        private void line(Canvas cv, float x1, float y1, float x2, float y2) {
            cv.drawLine(x1, y1, x2, y2, stroke);
        }

        private void circle(Canvas cv, float cx, float cy, float r, boolean filled) {
            cv.drawCircle(cx, cy, r, filled ? fill : stroke);
        }

        private void rrect(Canvas cv, float l, float t, float r, float b,
                           float rad, boolean filled) {
            cv.drawRoundRect(rf(l, t, r, b), rad, rad,
                    filled ? fill : stroke);
        }

        private void drawIcon(Canvas cv) {
            switch (kind == null ? "" : kind) {
                case "today": case "sun": {
                    // Dock select: turn 30 degrees while the rays grow, then spring back.
                    float s = dockSpring(t);
                    cv.rotate(30f * s, 12, 12);
                    circle(cv, 12, 12, 4f, false);
                    if (active) circle(cv, 12, 12, 4f, true);
                    float ray = 9f + 1.3f * s;
                    for (int i = 0; i < 8; i++) {
                        double a = i * Math.PI / 4;
                        line(cv, 12 + (float) Math.cos(a) * 6.8f,
                                12 + (float) Math.sin(a) * 6.8f,
                                12 + (float) Math.cos(a) * ray,
                                12 + (float) Math.sin(a) * ray);
                    }
                    break;
                }
                case "moon": {
                    cv.rotate(-8f * w, 12, 12);
                    Path p = scratch();
                    p.moveTo(19.5f, 14.5f);
                    p.cubicTo(17.5f, 17.8f, 14.6f, 19.8f, 11.2f, 19.8f);
                    p.cubicTo(6.8f, 19.8f, 3.8f, 16.2f, 3.8f, 11.8f);
                    p.cubicTo(3.8f, 7.4f, 6.8f, 4.2f, 11.2f, 4.2f);
                    p.cubicTo(9.8f, 6.2f, 9.2f, 8.6f, 9.8f, 11f);
                    p.cubicTo(10.6f, 14.4f, 14.2f, 16.4f, 19.5f, 14.5f);
                    p.close();
                    cv.drawPath(p, stroke);
                    break;
                }
                case "notes": case "note": {
                    Path p = scratch();
                    p.moveTo(6, 3.5f); p.lineTo(14.5f, 3.5f); p.lineTo(18.5f, 7.5f);
                    p.lineTo(18.5f, 20.5f); p.lineTo(6, 20.5f); p.close();
                    cv.drawPath(p, stroke);
                    line(cv, 14.5f, 3.5f, 14.5f, 7.5f);
                    line(cv, 14.5f, 7.5f, 18.5f, 7.5f);
                    line(cv, 9, 12.5f, 15.5f - 1.2f * w, 12.5f);
                    line(cv, 9, 16f, 15.5f - 2f * w, 16f);
                    break;
                }
                case "calendar": {
                    rrect(cv, 3.8f, 5.2f, 20.2f, 20.2f, 2.5f, false);
                    line(cv, 3.8f, 9.8f, 20.2f, 9.8f);
                    line(cv, 8, 3.2f, 8, 6.8f); line(cv, 16, 3.2f, 16, 6.8f);
                    cv.translate(0, -0.6f * w);
                    circle(cv, 8, 13.8f, 0.85f, true);
                    circle(cv, 12, 13.8f, 0.85f, true);
                    circle(cv, 16, 13.8f, 0.85f, true);
                    circle(cv, 8, 17.2f, 0.85f, true);
                    circle(cv, 12, 17.2f, 0.85f, true);
                    break;
                }
                case "tasks": {
                    circle(cv, 12, 12, 8.6f, false);
                    cv.translate(0, -0.6f * w);
                    path(cv, false, 8.2f, 12.4f, 11, 15.2f, 16.2f, 9.2f);
                    break;
                }
                case "tools": {
                    for (int i = 0; i < 4; i++) {
                        float x = (i % 2 == 0) ? 4.2f : 13.6f, y = i < 2 ? 4.2f : 13.6f;
                        float k = Math.max(0f, Math.min(1f, (t - i * 0.12f) / 0.64f));
                        y -= 2.2f * dockSpring(k);
                        rrect(cv, x, y, x + 6.2f, y + 6.2f, 2, false);
                        if (active) rrect(cv, x, y, x + 6.2f, y + 6.2f, 2, true);
                    }
                    break;
                }
                case "weather": {
                    circle(cv, 9, 9, 3.6f, false);
                    line(cv, 9, 2.6f, 9, 3.8f);
                    line(cv, 2.6f, 9, 3.8f, 9);
                    rrect(cv, 8, 13, 20.5f, 19.5f, 3.2f, false);
                    break;
                }
                case "currency": {
                    line(cv, 4.5f, 8.5f, 19f, 8.5f);
                    line(cv, 15.5f, 5f, 19f, 8.5f);
                    line(cv, 15.5f, 12f, 19f, 8.5f);
                    line(cv, 5f, 15.5f, 19.5f, 15.5f);
                    line(cv, 8.5f, 12f, 5f, 15.5f);
                    line(cv, 8.5f, 19f, 5f, 15.5f);
                    break;
                }
                case "calc": case "calculator": {
                    rrect(cv, 5.8f, 3.5f, 18.2f, 20.5f, 2.5f, false);
                    line(cv, 8.8f, 7.8f, 15.2f, 7.8f);
                    cv.translate(0, 0.6f * w);
                    for (int i = 0; i < 9; i++) {
                        circle(cv, 8.8f + 3.2f * (i % 3), 11.8f + 3f * (i / 3), 0.8f, true);
                    }
                    break;
                }
                case "timer": {
                    circle(cv, 12, 13.2f, 7.6f, false);
                    line(cv, 9.8f, 3f, 14.2f, 3f); line(cv, 12, 3f, 12, 5.6f);
                    line(cv, 12, 13.2f, 15, 15.2f);
                    cv.rotate(30f * w, 12, 13.2f);
                    line(cv, 12, 9.4f, 12, 13.2f);
                    break;
                }
                case "clock": {
                    circle(cv, 12, 12, 8.6f, false);
                    line(cv, 12, 12, 15.4f, 14);
                    cv.rotate(30f * w, 12, 12);
                    line(cv, 12, 7.4f, 12, 12);
                    break;
                }
                case "quote": { // outline quote marks, no heavy fill
                    cv.translate(0, -0.8f * w);
                    Path p = scratch();
                    p.moveTo(5.2f, 17.5f);
                    p.cubicTo(4.4f, 12.5f, 6.2f, 8.6f, 10f, 7);
                    p.lineTo(10.8f, 9.4f);
                    p.cubicTo(8.9f, 10.2f, 8.2f, 11.4f, 8.2f, 12.8f);
                    p.lineTo(10.4f, 12.8f); p.lineTo(10.4f, 17.5f); p.close();
                    cv.drawPath(p, stroke);
                    Path q = scratch();
                    q.moveTo(13.8f, 17.5f);
                    q.cubicTo(13f, 12.5f, 14.8f, 8.6f, 18.6f, 7);
                    q.lineTo(19.4f, 9.4f);
                    q.cubicTo(17.5f, 10.2f, 16.8f, 11.4f, 16.8f, 12.8f);
                    q.lineTo(19f, 12.8f); q.lineTo(19f, 17.5f); q.close();
                    cv.drawPath(q, stroke);
                    break;
                }
                case "globe": { // circle, equator, meridian, two parallels
                    circle(cv, 12, 12, 8.6f, false);
                    line(cv, 3.4f, 12, 20.6f, 12);
                    float half = 3.9f - 1.6f * w;
                    cv.drawOval(rf(12 - half, 3.4f, 12 + half, 20.6f), stroke);
                    Path p = scratch();
                    p.moveTo(5f, 7.3f);
                    p.quadTo(12, 9.7f, 19f, 7.3f);
                    p.moveTo(5f, 16.7f);
                    p.quadTo(12, 14.3f, 19f, 16.7f);
                    cv.drawPath(p, stroke);
                    break;
                }
                case "device": {
                    rrect(cv, 7.2f, 3f, 16.8f, 21f, 2.5f, false);
                    line(cv, 10.6f - w, 18.4f, 13.4f + w, 18.4f);
                    break;
                }
                case "name": {
                    circle(cv, 12, 8.6f + 0.7f * w, 3.6f, false);
                    Path p = scratch();
                    p.moveTo(4.8f, 20.2f);
                    p.cubicTo(5.8f, 16.2f, 8.6f, 14.8f, 12, 14.8f);
                    p.cubicTo(15.4f, 14.8f, 18.2f, 16.2f, 19.2f, 20.2f);
                    cv.drawPath(p, stroke);
                    break;
                }
                case "settings": { // gear: toothed ring + hub hole
                    // V4.4.1: the old ring+6-ticks read as a sun
                    // next to the Today sun icon. A real gear:
                    // outer ring, 8 short teeth bridging ring to
                    // rim, small hub circle.
                    cv.rotate(60f * dockSpring(t), 12, 12);
                    circle(cv, 12, 12, 6.9f, false);
                    circle(cv, 12, 12, 2.7f, false);
                    if (active) { // solid ring, hub hole stays open
                        float sw = stroke.getStrokeWidth();
                        stroke.setStrokeWidth(4.2f);
                        circle(cv, 12, 12, 4.8f, false);
                        stroke.setStrokeWidth(sw);
                    }
                    for (int i = 0; i < 8; i++) {
                        double a = i * Math.PI / 4 + Math.PI / 8;
                        line(cv, 12 + (float) Math.cos(a) * 6.9f,
                                12 + (float) Math.sin(a) * 6.9f,
                                12 + (float) Math.cos(a) * 9f,
                                12 + (float) Math.sin(a) * 9f);
                    }
                    break;
                }
                case "grip": { // drag handle: 2x3 dots
                    for (int col = 0; col < 2; col++) {
                        for (int row = 0; row < 3; row++) {
                            circle(cv, 9.4f + col * 5.2f,
                                    6.8f + row * 5.2f, 1.35f, true);
                        }
                    }
                    break;
                }
                case "plus":
                    float arm = 6.5f + 1.4f * w;
                    line(cv, 12, 12 - arm, 12, 12 + arm);
                    line(cv, 12 - arm, 12, 12 + arm, 12);
                    break;
                case "search": {
                    double sweep = 2 * Math.PI * smooth(t);
                    cv.translate(1.1f * (float) Math.sin(sweep),
                            0.6f * (float) (Math.cos(sweep) - 1));
                    circle(cv, 10.6f, 10.6f, 6.2f, false);
                    line(cv, 15.3f, 15.3f, 20f, 20f);
                    break;
                }
                case "trash":
                    cv.save(); // lid, hinged at left
                    cv.translate(0, -1.3f * w);
                    cv.rotate(-7f * w, 4.8f, 6.8f);
                    line(cv, 4.8f, 6.8f, 19.2f, 6.8f);
                    line(cv, 9.8f, 6.8f, 9.8f, 4.2f);
                    line(cv, 14.2f, 6.8f, 14.2f, 4.2f);
                    line(cv, 9.8f, 4.2f, 14.2f, 4.2f);
                    cv.restore();
                    path(cv, false, 6.8f, 6.8f, 7.7f, 19.8f, 16.3f, 19.8f,
                            17.2f, 6.8f);
                    line(cv, 10.2f, 10.4f, 10.5f, 16.2f);
                    line(cv, 13.8f, 10.4f, 13.5f, 16.2f);
                    break;
                case "pin": {
                    cv.translate(0, 1.3f * w);
                    cv.rotate(8f * w, 12, 20.2f);
                    Path pp = scratch();
                    pp.moveTo(9.2f, 3.8f); pp.lineTo(14.8f, 3.8f);
                    pp.lineTo(14.8f, 9.8f); pp.lineTo(17.6f, 13.2f);
                    pp.lineTo(6.4f, 13.2f); pp.lineTo(9.2f, 9.8f); pp.close();
                    cv.drawPath(pp, stroke);
                    line(cv, 12, 13.2f, 12, 20.2f);
                    break;
                }
                case "share":
                    float o = w; // outer nodes pulse outward
                    circle(cv, 6.2f - 0.4f * o, 12, 2.4f, false);
                    circle(cv, 17.4f + o, 5.8f - 0.6f * o, 2.4f, false);
                    circle(cv, 17.4f + o, 18.2f + 0.6f * o, 2.4f, false);
                    line(cv, 8.4f - 0.4f * o, 10.9f, 15.3f + o, 7f - 0.6f * o);
                    line(cv, 8.4f - 0.4f * o, 13.1f, 15.3f + o, 17f + 0.6f * o);
                    break;
                case "copy":
                    rrect(cv, 8.8f + w, 8.8f + w, 19.8f + w, 19.8f + w, 2, false);
                    Path cp = scratch();
                    cp.moveTo(15.2f, 8.8f); cp.lineTo(15.2f, 6.2f);
                    cp.quadTo(15.2f, 4.2f, 13.2f, 4.2f); cp.lineTo(6.2f, 4.2f);
                    cp.quadTo(4.2f, 4.2f, 4.2f, 6.2f); cp.lineTo(4.2f, 13.2f);
                    cp.quadTo(4.2f, 15.2f, 6.2f, 15.2f); cp.lineTo(8.8f, 15.2f);
                    cv.drawPath(cp, stroke);
                    break;
                case "heart": case "heartFill": {
                    Path hp = scratch();
                    if (t > 0) { float hs = heartScale(t); cv.scale(hs, hs, 12, 12); }
                    hp.moveTo(12, 19.6f);
                    hp.cubicTo(5.6f, 15.4f, 4.2f, 11.8f, 4.2f, 9.2f);
                    hp.cubicTo(4.2f, 6.4f, 6.2f, 4.6f, 8.5f, 4.6f);
                    hp.cubicTo(10.1f, 4.6f, 11.3f, 5.4f, 12, 6.6f);
                    hp.cubicTo(12.7f, 5.4f, 13.9f, 4.6f, 15.5f, 4.6f);
                    hp.cubicTo(17.8f, 4.6f, 19.8f, 6.4f, 19.8f, 9.2f);
                    hp.cubicTo(19.8f, 11.8f, 18.4f, 15.4f, 12, 19.6f);
                    cv.drawPath(hp, kind.equals("heartFill") ? fill : stroke);
                    break;
                }
                case "check":
                    Path ck = scratch();
                    ck.moveTo(4.8f, 12.6f); ck.lineTo(9.6f, 17.2f); ck.lineTo(19.2f, 7f);
                    drawOn(cv, ck);
                    break;
                case "x":
                    float a1 = t > 0 ? easeOut(Math.min(1f, t / 0.65f)) : 1f;
                    float a2 = t > 0 ? easeOut(Math.max(0f, (t - 0.35f) / 0.65f)) : 1f;
                    line(cv, 6.2f, 6.2f, 6.2f + 11.6f * a1, 6.2f + 11.6f * a1);
                    if (a2 > 0) line(cv, 17.8f, 6.2f, 17.8f - 11.6f * a2, 6.2f + 11.6f * a2);
                    break;
                case "back":
                    cv.translate(-1.4f * w, 0);
                    line(cv, 19.5f, 12, 5.5f, 12);
                    path(cv, false, 11f, 6f, 5.2f, 12f, 11f, 18f);
                    break;
                case "chevL": case "chevronL":
                    cv.translate(-1.4f * w, 0);
                    path(cv, false, 14.8f, 5f, 8.4f, 12f, 14.8f, 19f);
                    break;
                case "chevR": case "chevronR":
                    cv.translate(1.4f * w, 0);
                    path(cv, false, 9.2f, 5f, 15.6f, 12f, 9.2f, 19f);
                    break;
                case "play": {
                    cv.scale(1 - 0.14f * w, 1 - 0.14f * w, 12, 12);
                    Path p = scratch();
                    p.moveTo(8.6f, 5.4f); p.lineTo(18.6f, 12f);
                    p.lineTo(8.6f, 18.6f); p.close();
                    cv.drawPath(p, stroke);
                    break;
                }
                case "pause":
                    cv.scale(1 - 0.14f * w, 1 - 0.14f * w, 12, 12);
                    line(cv, 8.8f, 5.5f, 8.8f, 18.5f);
                    line(cv, 15.2f, 5.5f, 15.2f, 18.5f);
                    break;
                case "stop":
                    cv.scale(1 - 0.14f * w, 1 - 0.14f * w, 12, 12);
                    rrect(cv, 6.2f, 6.2f, 17.8f, 17.8f, 2.5f, false);
                    break;
                case "equals":
                    cv.scale(1 - 0.14f * w, 1, 12, 12);
                    line(cv, 5.5f, 9.5f, 18.5f, 9.5f);
                    line(cv, 5.5f, 14.5f, 18.5f, 14.5f);
                    break;
                case "prioLow": // single chevron-down, centred
                    cv.translate(0, 1.2f * w);
                    path(cv, false, 6f, 9.2f, 12f, 14.8f, 18f, 9.2f);
                    break;
                case "prioNormal": // equals bars, matched width
                    line(cv, 6f, 9.6f - 0.8f * w, 18f, 9.6f - 0.8f * w);
                    line(cv, 6f, 14.4f + 0.8f * w, 18f, 14.4f + 0.8f * w);
                    break;
                case "prioHigh": // double chevron-up
                    cv.translate(0, -1.2f * w);
                    path(cv, false, 6f, 12.4f, 12f, 6.8f, 18f, 12.4f);
                    path(cv, false, 6f, 17.4f, 12f, 11.8f, 18f, 17.4f);
                    break;
                case "sound": {
                    Path p = scratch();
                    p.moveTo(4.5f, 9.8f); p.lineTo(8.2f, 9.8f);
                    p.lineTo(13.5f, 5.2f); p.lineTo(13.5f, 18.8f);
                    p.lineTo(8.2f, 14.2f); p.lineTo(4.5f, 14.2f); p.close();
                    cv.drawPath(p, stroke);
                    wave(cv, rf(13.5f, 8.2f, 19.5f, 15.8f), 0f);
                    wave(cv, rf(14.5f, 5.8f, 21f, 18.2f), 0.3f);
                    break;
                }
                case "reset": case "refresh": {
                    // Clockwise circular arrow (see RESET_* constants):
                    // arc ends just left of top, arrowhead on its
                    // tangent pointing right, gap at upper right.
                    float r = RESET_RADIUS;
                    cv.drawArc(rf(12f - r, 12f - r, 12f + r, 12f + r),
                            RESET_START_DEG, RESET_SWEEP_DEG * draw, false, stroke);
                    // Arrowhead rides the drawing end.
                    cv.rotate(-RESET_SWEEP_DEG * (1 - draw), 12, 12);
                    path(cv, false,
                            RESET_BARB_A[0], RESET_BARB_A[1],
                            RESET_TIP[0], RESET_TIP[1],
                            RESET_BARB_B[0], RESET_BARB_B[1]);
                    break;
                }
                case "alarm": {
                    if (t > 0) { // same two damped swings as the bell
                        cv.rotate(9f * (float) Math.sin(t * 4 * Math.PI) * (1 - t), 12, 13);
                    }
                    circle(cv, 12, 13, 7f, false);
                    line(cv, 12, 9.4f, 12, 13);
                    line(cv, 12, 13, 14.6f, 14.6f);
                    line(cv, 3.8f, 7.2f, 7.4f, 4f);
                    line(cv, 16.6f, 4f, 20.2f, 7.2f);
                    line(cv, 7f, 18.2f, 5.4f, 20.4f);
                    line(cv, 17f, 18.2f, 18.6f, 20.4f);
                    break;
                }
                case "bell": {
                    if (t > 0) { // two damped swings
                        cv.rotate(11f * (float) Math.sin(t * 4 * Math.PI) * (1 - t), 12, 4);
                    }
                    Path bp = scratch();
                    bp.moveTo(6.4f, 16.2f);
                    bp.cubicTo(6.4f, 10.2f, 7.9f, 6.4f, 12, 6.4f);
                    bp.cubicTo(16.1f, 6.4f, 17.6f, 10.2f, 17.6f, 16.2f);
                    bp.lineTo(19f, 18.6f); bp.lineTo(5f, 18.6f); bp.close();
                    cv.drawPath(bp, stroke);
                    line(cv, 10.2f, 21f, 13.8f, 21f);
                    circle(cv, 12, 4f, 1f, true);
                    break;
                }
                case "graph":
                    line(cv, 4.5f, 4f, 4.5f, 19.5f);
                    line(cv, 4.5f, 19.5f, 20f, 19.5f);
                    Path gp = scratch();
                    gp.moveTo(4.5f, 15.8f);
                    gp.cubicTo(8f, 15.8f, 9.2f, 6.4f, 13f, 6.4f);
                    gp.cubicTo(15.8f, 6.4f, 16.8f, 11.8f, 20f, 9.2f);
                    drawOn(cv, gp);
                    break;
                case "sigma":
                    Path sg = scratch();
                    sg.moveTo(17.2f, 5f); sg.lineTo(7.2f, 5f); sg.lineTo(13.4f, 12f);
                    sg.lineTo(7.2f, 19f); sg.lineTo(17.2f, 19f);
                    drawOn(cv, sg);
                    break;
                case "edit": case "pen": {
                    cv.translate(-1.1f * w, 1.1f * w);
                    Path p = scratch();
                    p.moveTo(14.6f, 4.8f); p.lineTo(19.2f, 9.4f);
                    p.lineTo(9.4f, 19.2f); p.lineTo(4.8f, 19.2f);
                    p.lineTo(4.8f, 14.6f); p.close();
                    cv.drawPath(p, stroke);
                    line(cv, 12.6f, 6.8f, 17.2f, 11.4f);
                    break;
                }
                case "star": {
                    cv.scale(1 + 0.07f * w, 1 + 0.07f * w, 12, 12);
                    Path p = scratch();
                    for (int i = 0; i < 10; i++) {
                        double a = -Math.PI / 2 + i * Math.PI / 5;
                        float r = (i % 2 == 0) ? 8.4f : 3.7f;
                        float x = 12 + (float) Math.cos(a) * r;
                        float y = 12 + (float) Math.sin(a) * r;
                        if (i == 0) p.moveTo(x, y); else p.lineTo(x, y);
                    }
                    p.close();
                    cv.drawPath(p, stroke);
                    break;
                }
                case "image":
                    rrect(cv, 3.8f, 5.2f, 20.2f, 18.8f, 2.5f, false);
                    cv.translate(0, -w);
                    circle(cv, 8.6f, 10f, 1.4f, false);
                    path(cv, false, 4.4f, 16.8f, 9.6f, 12.2f, 13f, 15f,
                            15.8f, 12.7f, 19.6f, 16.4f);
                    break;
                case "orbit": {
                    circle(cv, 12, 12, 2.9f, false);
                    cv.save();
                    cv.rotate(-24, 12, 12);
                    cv.drawOval(rf(3.2f, 7.8f, 20.8f, 16.2f), stroke);
                    cv.restore();
                    cv.rotate(18f * w, 12, 12);
                    circle(cv, 19.2f, 7.8f, 1.4f, true);
                    break;
                }
                case "shuffle": {
                    // Two crossing S-curves, arrowheads outward (right).
                    arrow(cv, SHUFFLE_A, 1.4f * w, 0.5f * w);
                    arrow(cv, SHUFFLE_B, 1.4f * w, -0.5f * w);
                    break;
                }
                default:
                    circle(cv, 12, 12, 6.8f, false);
                    break;
            }
        }
    }
}
