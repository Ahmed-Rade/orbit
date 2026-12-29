package com.ahmed.zenallinone;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.graphics.Typeface;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;

/**
 * Orbit · Ahmed Rade
 *
 * Glass stopwatch dial: one turn of the sweep is one minute. Finished
 * minutes stay as a lit ring, ten segments and a count; laps are marked
 * on the dial with the minute they were taken in. The view only reads the stopwatch; it never changes it. Frames are
 * requested from onDraw, so they stop when the view is not drawn.
 */
final class StopwatchView extends View {

    /** What the dial shows, read once per frame. */
    interface Source {
        long elapsed();
        boolean running();
        int lapCount();
        /** Elapsed time when lap i (0 = oldest) was taken. */
        long lapAt(int i);
    }

    private static final long MINUTE = 60_000L;
    private static final long IDLE_FRAME_MS = 33;
    private static final long SHEEN_MS = 9_000L;
    private static final int MAX_TAGS = 16;

    private final Source src;
    private final boolean ar;
    private final boolean still;

    private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint face = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tickPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint arc = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint hand = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint timeText = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint msText = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint label = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF oval = new RectF();
    private final RectF bezel = new RectF();
    private final Paint tail = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint metal = new Paint(Paint.ANTI_ALIAS_FLAG);
    /** Areas tags must avoid: the readout first, then placed tags. */
    private final RectF[] taken = new RectF[5 + MAX_TAGS];

    private float cx, cy, radius, arcRadius, stroke;
    // Text that changes rarely is built once, not every frame.
    private String[] tags = new String[0];
    private long tagsLast = -1;
    private String doneText;
    private int doneFor = -1;

    StopwatchView(Context c, Source src, boolean ar, boolean still) {
        super(c);
        this.src = src;
        this.ar = ar;
        this.still = still;
        rim.setStyle(Paint.Style.STROKE);
        arc.setStyle(Paint.Style.STROKE);
        tickPaint.setStrokeCap(Paint.Cap.ROUND);
        hand.setStrokeCap(Paint.Cap.ROUND);
        tail.setStyle(Paint.Style.STROKE);
        metal.setStyle(Paint.Style.STROKE);
        for (int i = 0; i < taken.length; i++) taken[i] = new RectF();
        for (Paint p : new Paint[]{timeText, msText, label}) {
            p.setTextAlign(Paint.Align.CENTER);
        }
        Typeface mono = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD);
        timeText.setTypeface(mono);
        msText.setTypeface(mono);
        label.setTypeface(Typeface.DEFAULT_BOLD);
        setFocusable(true);
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int width = MeasureSpec.getSize(widthSpec);
        android.util.DisplayMetrics m = getResources().getDisplayMetrics();
        boolean landscape = m.widthPixels > m.heightPixels;
        // Never so tall that the dial cannot be seen whole.
        int cap = Math.round(m.heightPixels * (landscape ? 0.72f : 0.50f));
        if (Ui.largeFont(getContext())) cap = Math.round(cap * 1.1f);
        int size = Math.min(width, Math.max(cap, Ui.dp(getContext(), 220)));
        setMeasuredDimension(width, size);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        cx = w / 2f;
        cy = h / 2f;
        radius = Math.min(w, h) / 2f * 0.95f;
        stroke = radius * 0.05f;
        arcRadius = radius * 0.89f;
        int teal = Ui.TEAL & 0x00FFFFFF;
        float b = radius * 0.975f;
        bezel.set(cx - b, cy - b, cx + b, cy + b);
        metal.setShader(new SweepGradient(cx, cy, new int[]{
                0x30FFFFFF, 0xB0FFFFFF, 0x18FFFFFF, 0x60808890,
                0x30FFFFFF, 0xE0FFFFFF, 0x18FFFFFF, 0x30FFFFFF}, null));
        tail.setShader(new SweepGradient(cx, cy,
                new int[]{teal, teal, teal | 0xFF000000},
                new float[]{0f, 0.75f, 1f}));
        // Boxes the readout occupies, as fractions of the radius.
        keepOut(0, 0.53f, -0.20f, 0.17f);
        keepOut(1, 0.22f, 0.18f, 0.37f);
        keepOut(2, 0.30f, -0.42f, -0.27f);
        keepOut(3, 0.38f, 0.39f, 0.56f);
        keepOut(4, 0.42f, 0.56f, 0.69f);
        oval.set(cx - arcRadius, cy - arcRadius, cx + arcRadius, cy + arcRadius);

        glow.setShader(new RadialGradient(cx, cy, radius * 1.06f,
                new int[]{teal, teal | (Ui.DARK ? 0x30000000 : 0x24000000), teal},
                new float[]{0.72f, 0.92f, 1f}, Shader.TileMode.CLAMP));
        face.setShader(new RadialGradient(cx - radius * 0.35f, cy - radius * 0.45f,
                radius * 1.7f,
                Ui.DARK ? new int[]{0x2EFFFFFF, 0x0DFFFFFF}
                        : new int[]{0xFFFFFFFF, 0xB0FFFFFF},
                null, Shader.TileMode.CLAMP));
        arc.setShader(new SweepGradient(cx, cy,
                new int[]{Ui.ACCENT_1, Ui.ACCENT_2, Ui.ACCENT_3, Ui.ACCENT_1},
                null));
    }

    @Override
    protected void onDraw(Canvas c) {
        long elapsed = src.elapsed();
        boolean running = src.running();
        boolean idle = !running && elapsed <= 0;
        // Animations off: the sweep steps once a second.
        long shown = still ? elapsed / 1000 * 1000 : elapsed;
        float angle = (shown % MINUTE) * 360f / MINUTE;

        int minutes = (int) (shown / MINUTE);
        drawGlass(c);
        drawTicks(c, idle ? 0f : angle);
        if (idle) drawSheen(c);
        else drawSweep(c, angle, minutes, running);
        drawLaps(c);
        drawReadout(c, elapsed, running, idle, minutes);

        if (running) postInvalidateOnAnimation();
        else if (idle && !still) postInvalidateDelayed(IDLE_FRAME_MS);
    }

    private void keepOut(int i, float halfWidth, float top, float bottom) {
        taken[i].set(cx - radius * halfWidth, cy + radius * top,
                cx + radius * halfWidth, cy + radius * bottom);
    }

    private void drawGlass(Canvas c) {
        c.drawCircle(cx, cy, radius * 1.06f, glow);
        c.drawCircle(cx, cy, radius, face);
        rim.setColor(Ui.STROKE);
        rim.setStrokeWidth(Math.max(1f, Ui.dp(getContext(), 1)));
        c.drawCircle(cx, cy, radius, rim);
        // Bezel: brushed-metal ring with two highlights.
        metal.setStrokeWidth(radius * 0.035f);
        c.drawCircle(cx, cy, radius * 0.975f, metal);
        // Light caught along the upper inside edge of the glass.
        rim.setColor(0x40FFFFFF);
        rim.setStrokeWidth(radius * 0.012f);
        c.drawArc(bezel, 200f, 100f, false, rim);
        rim.setColor(Ui.STROKE);
        // Faint track under the sweep.
        rim.setStrokeWidth(stroke);
        c.drawCircle(cx, cy, arcRadius, rim);
    }

    /** Sixty marks; those the sweep has passed light up. */
    private void drawTicks(Canvas c, float angle) {
        c.save();
        for (int i = 0; i < 60; i++) {
            boolean major = i % 5 == 0;
            boolean passed = angle > 0 && i * 6 <= angle;
            tickPaint.setColor(passed ? Ui.TEAL : Ui.FAINT);
            tickPaint.setAlpha(passed ? 255 : major ? 170 : 80);
            tickPaint.setStrokeWidth(radius * (major ? 0.012f : 0.007f));
            c.drawLine(cx, cy - radius * 0.845f, cx,
                    cy - radius * (major ? 0.795f : 0.82f), tickPaint);
            c.rotate(6f, cx, cy);
        }
        c.restore();
    }

    private void drawSweep(Canvas c, float angle, int minutes,
                           boolean running) {
        c.save();
        c.rotate(-90f, cx, cy); // gradients start at 12 o'clock
        arc.setStrokeWidth(stroke);
        // Finished minutes stay lit, so the ring never looks reset.
        if (minutes > 0) {
            arc.setAlpha(70);
            c.drawArc(oval, 0f, 360f, false, arc);
        }
        arc.setAlpha(running ? 255 : 150);
        c.drawArc(oval, 0f, angle, false, arc);
        // Comet tail: the gradient turns with the head.
        float length = minutes > 0 ? 90f : Math.min(90f, angle);
        c.rotate(angle, cx, cy);
        tail.setStrokeWidth(stroke);
        tail.setAlpha(running ? 255 : 120);
        c.drawArc(oval, -length, length, false, tail);
        c.restore();

        hand.setColor(Ui.TEAL);
        hand.setStrokeWidth(radius * 0.012f);
        c.save();
        c.rotate(angle, cx, cy);
        c.drawLine(cx, cy - radius * 0.80f, cx, cy - radius * 0.95f, hand);
        c.restore();

        // Jewel head: halo, body, white glint.
        dot.setColor(Ui.TEAL);
        dot.setAlpha(55);
        drawDot(c, angle, arcRadius, stroke * 1.3f);
        dot.setAlpha(255);
        drawDot(c, angle, arcRadius, stroke * 0.72f);
        dot.setColor(0xFFFFFFFF);
        drawDot(c, angle, arcRadius, stroke * 0.28f);
    }

    /** Idle: a soft reflection drifts around the glass. */
    private void drawSheen(Canvas c) {
        float turn = still ? 0f : (android.os.SystemClock.uptimeMillis()
                % SHEEN_MS) * 360f / SHEEN_MS;
        c.save();
        c.rotate(turn - 90f, cx, cy);
        tail.setStrokeWidth(stroke);
        tail.setAlpha(170);
        c.drawArc(oval, -90f, 90f, false, tail);
        c.restore();
    }

    /**
     * Every lap gets a mark on the ring. Newest first, each also gets a
     * tag ("L3 m2": lap 3, taken in minute 2) where one fits without
     * covering the readout or another tag.
     */
    private void drawLaps(Canvas c) {
        int count = src.lapCount();
        float scale = Math.min(1.2f, Ui.fontScale(getContext()));
        label.setTextSize(radius * 0.068f * scale);
        float half = label.getTextSize() * 0.75f;
        int used = 5;
        long last = count > 0 ? src.lapAt(count - 1) : -1;
        if (tags.length != count || tagsLast != last) {
            tags = new String[count];
            tagsLast = last;
        }
        for (int i = count - 1; i >= 0; i--) {
            long at = src.lapAt(i);
            float angle = (at % MINUTE) * 360f / MINUTE;
            boolean latest = i == count - 1;
            dot.setColor(latest ? Ui.AMBER : Ui.TEXT);
            drawDot(c, angle, arcRadius, stroke * (latest ? 0.42f : 0.28f));
            if (used >= taken.length) continue;

            String tag = tags[i];
            if (tag == null) {
                tag = tags[i] = (ar ? "ل" : "L") + (i + 1)
                        + (ar ? " د" : " m") + (at / MINUTE + 1);
            }
            float w = label.measureText(tag) / 2f + radius * 0.03f;
            double rad = Math.toRadians(angle);
            for (float lane = 0.68f; lane > 0.50f; lane -= 0.13f) {
                float x = cx + (float) Math.sin(rad) * radius * lane;
                float y = cy - (float) Math.cos(rad) * radius * lane;
                RectF box = taken[used];
                box.set(x - w, y - half, x + w, y + half);
                if (overlaps(box, used)) continue;
                hand.setColor(latest ? Ui.AMBER : Ui.FAINT);
                hand.setStrokeWidth(radius * 0.006f);
                c.drawLine(x, y,
                        cx + (float) Math.sin(rad) * arcRadius,
                        cy - (float) Math.cos(rad) * arcRadius, hand);
                // Opaque backing so the leader line stops at the tag.
                dot.setColor(Ui.DARK ? 0xFF17212B : 0xFFFFFFFF);
                c.drawRoundRect(box, half, half, dot);
                rim.setColor(latest ? Ui.AMBER : Ui.STROKE);
                rim.setStrokeWidth(Math.max(1f, Ui.dp(getContext(), 1)));
                c.drawRoundRect(box, half, half, rim);
                label.setColor(latest ? Ui.AMBER : Ui.TEXT);
                c.drawText(tag, x, y + label.getTextSize() * 0.35f, label);
                used++;
                break;
            }
        }
    }

    private boolean overlaps(RectF box, int used) {
        for (int i = 0; i < used; i++) {
            if (RectF.intersects(box, taken[i])) return true;
        }
        return false;
    }

    /** Ten segments for finished minutes (refilling), plus the total. */
    private void drawMinutes(Canvas c, int minutes, float size) {
        int lit = minutes == 0 ? 0 : (minutes - 1) % 10 + 1;
        float w = radius * 0.052f, gap = radius * 0.018f;
        float x = cx - (10 * w + 9 * gap) / 2f, y = cy + radius * 0.42f;
        for (int i = 0; i < 10; i++, x += w + gap) {
            dot.setColor(i < lit ? Ui.TEAL : Ui.FAINT);
            if (i >= lit) dot.setAlpha(80);
            c.drawRoundRect(x, y, x + w, y + radius * 0.028f,
                    gap, gap, dot);
        }
        if (minutes != doneFor) {
            doneFor = minutes;
            doneText = ar ? "دقائق مكتملة: " + minutes
                    : minutes + (minutes == 1 ? " minute done" : " minutes done");
        }
        String done = doneText;
        label.setColor(Ui.TEXT);
        fit(label, done, size, radius * 0.75f);
        c.drawText(done, cx, cy + radius * 0.54f, label);
    }

    private void drawDot(Canvas c, float angle, float r, float size) {
        double rad = Math.toRadians(angle);
        c.drawCircle(cx + (float) Math.sin(rad) * r,
                cy - (float) Math.cos(rad) * r, size, dot);
    }

    private void drawReadout(Canvas c, long elapsed, boolean running,
                             boolean idle, int minutes) {
        String time = Countdowns.formatStopwatch(elapsed);
        int point = time.lastIndexOf('.');
        String main = point < 0 ? time : time.substring(0, point);
        String ms = point < 0 ? "" : time.substring(point);
        float room = radius * 1.02f;

        timeText.setColor(Ui.TEXT);
        fit(timeText, main, radius * 0.36f, room);
        c.drawText(main, cx, cy + timeText.getTextSize() * 0.30f, timeText);
        msText.setColor(Ui.TEAL);
        fit(msText, ms, radius * 0.19f, room);
        c.drawText(ms, cx, cy + radius * 0.33f, msText);

        float scale = Math.min(1.3f, Ui.fontScale(getContext()));
        float size = radius * 0.088f * scale;
        String state = idle ? (ar ? "جاهزة" : "Ready")
                : running ? (ar ? "تعمل" : "Running")
                : (ar ? "متوقفة مؤقتًا" : "Paused");
        label.setColor(running ? Ui.TEAL : Ui.MUTED);
        fit(label, state, size, radius * 0.58f);
        c.drawText(state, cx, cy - radius * 0.31f, label);

        if (minutes > 0) drawMinutes(c, minutes, size);

        int laps = src.lapCount();
        if (laps > 0) {
            // Time since the last lap: the lap now being timed.
            String current = (ar ? "اللفة " : "Lap ") + (laps + 1) + "  "
                    + Countdowns.formatStopwatch(
                            Math.max(0, elapsed - src.lapAt(laps - 1)));
            label.setColor(Ui.MUTED);
            fit(label, current, size, radius * 0.80f);
            c.drawText(current, cx, cy + radius * 0.65f, label);
        }
    }

    /** Wanted size, shrunk if the text would not fit the width. */
    private static void fit(Paint p, String s, float size, float width) {
        p.setTextSize(size);
        float w = p.measureText(s);
        if (w > width) p.setTextSize(size * width / w);
    }

    @Override
    public void onVisibilityAggregated(boolean visible) {
        super.onVisibilityAggregated(visible);
        if (visible) invalidate(); // back from background: restart frames
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setContentDescription((ar ? "ساعة الإيقاف " : "Stopwatch ")
                + Countdowns.formatStopwatch(src.elapsed())
                + (ar ? "، دقائق مكتملة: " : ", minutes done: ")
                + src.elapsed() / MINUTE
                + (ar ? "، اللفات: " : ", laps: ") + src.lapCount());
    }
}
