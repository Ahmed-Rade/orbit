package com.ahmed.zenallinone;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;

import java.util.Locale;

/**
 * Function plotter (Orbit v3): y auto-fit (percentile-clipped so poles
 * don't flatten the curve), axes/gridlines/nice tick labels, NaN gaps,
 * theme-aware colours read from {@link Ui} on every draw.
 *
 * Gestures:
 *  - Pinch (Orbit v4, anisotropic): horizontal finger spread scales X,
 *    vertical spread scales Y, independently; the world point under the
 *    previous focal point lands under the new one (zoom + two-finger
 *    pan), and finger add/remove re-anchors so the view never jumps.
 *    Pinching locks the y range; Reset/double-tap restores y auto-fit.
 *  - Zoom slider (in CalcScreen, via setZoomScale): log-scale equal-axis
 *    zoom about the centre, 10^-6..10^6 relative to the default view.
 *  - One-finger drag pans; pointer up/down transitions re-anchor to the
 *    remaining finger so the view never jumps when a finger lifts.
 *  - Fling inertia after a fast drag, decaying smoothly; touching stops it.
 *  - Tap (no drag, no pinch) sets the trace crosshair; double-tap resets
 *    the view. A drag or pinch never moves the trace.
 */
public final class GraphView extends View {

    private String expr = "sin(x)";
    private boolean degrees = true;
    private double xMin = -10, xMax = 10;
    private double yMin = -5, yMax = 5;
    private boolean yAuto = true;
    private double traceX = Double.NaN;

    private final Paint gridPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint axisPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint curvePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint labelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tracePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint chipPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF chipRect = new RectF();
    private final Path curvePath = new Path();

    private final float touchSlop;

    /** Notified after any view-range change (zoom slider sync). */
    public interface OnViewChangedListener { void onViewChanged(GraphView g); }
    private OnViewChangedListener viewChangedListener;
    public void setOnViewChangedListener(OnViewChangedListener l) {
        viewChangedListener = l;
    }
    private void notifyViewChanged() {
        if (viewChangedListener != null) viewChangedListener.onViewChanged(this);
    }

    // Gesture state.
    private int activePointerId = MotionEvent.INVALID_POINTER_ID;
    private float lastX, lastY, downX, downY, cumDx, cumDy;
    private long downTime;
    private boolean dragging;
    private boolean multiTouch;      // a second finger touched during this gesture
    private boolean pinchHappened;   // pinch ran during this gesture
    // Anisotropic pinch state: the two tracked pointers and their
    // previous positions/spans (re-anchored on finger add/remove).
    private int pinchId0 = MotionEvent.INVALID_POINTER_ID;
    private int pinchId1 = MotionEvent.INVALID_POINTER_ID;
    private float pinchPrevX0, pinchPrevY0, pinchPrevX1, pinchPrevY1;
    private VelocityTracker velocity;
    private float lastTapX, lastTapY;
    private long lastTapTime;
    // Fling inertia (pixels/second, decaying).
    private double flingVx, flingVy;
    private long flingLastMs;
    private boolean flinging;

    // Sample cache: redraws that don't change expr/range/size reuse samples.
    private double[] cachedYs;
    private String cachedExpr;
    private boolean cachedDegrees;
    private double cachedXMin, cachedXMax;
    private int cachedN;

    public GraphView(Context c) {
        super(c);
        float d = c.getResources().getDisplayMetrics().density;
        gridPaint.setStrokeWidth(Math.max(1f, d * 0.7f));
        axisPaint.setStrokeWidth(Math.max(1f, d * 1.1f));
        curvePaint.setStyle(Paint.Style.STROKE);
        curvePaint.setStrokeCap(Paint.Cap.ROUND);
        curvePaint.setStrokeJoin(Paint.Join.ROUND);
        curvePaint.setStrokeWidth(d * 2.5f);
        glowPaint.setStyle(Paint.Style.STROKE);
        glowPaint.setStrokeCap(Paint.Cap.ROUND);
        glowPaint.setStrokeJoin(Paint.Join.ROUND);
        glowPaint.setStrokeWidth(d * 7f);
        labelPaint.setTextSize(d * 11f);
        tracePaint.setStrokeWidth(Math.max(1f, d * 1.2f));
        touchSlop = ViewConfiguration.get(c).getScaledTouchSlop();
        setContentDescription("Graph of f(x). Pinch to zoom, drag to pan, "
                + "tap to trace, double-tap to reset.");
    }

    /** Theme-aware colours, refreshed every draw (light/dark safe). */
    private void refreshColors() {
        gridPaint.setColor(withAlpha(Ui.TEXT, 26));
        axisPaint.setColor(withAlpha(Ui.TEXT, 105));
        curvePaint.setColor(Ui.TEAL);
        glowPaint.setColor(withAlpha(Ui.TEAL, 52));
        labelPaint.setColor(Ui.MUTED);
        tracePaint.setColor(Ui.VIOLET);
        chipPaint.setColor(withAlpha(Ui.BG2, 222));
    }

    private static int withAlpha(int color, int alpha) {
        return Color.argb(alpha, Color.red(color), Color.green(color),
                Color.blue(color));
    }

    public void setFunction(String expr, boolean degrees) {
        String e = (expr == null || expr.trim().isEmpty()) ? "0" : expr.trim();
        if (!e.equals(this.expr) || degrees != this.degrees) {
            this.expr = e;
            this.degrees = degrees;
            this.traceX = Double.NaN;
            cachedYs = null;
        }
        invalidate();
    }

    public String function() { return expr; }
    public boolean degrees() { return degrees; }
    public double xMin() { return xMin; }
    public double xMax() { return xMax; }
    public double yMin() { return yMin; }
    public double yMax() { return yMax; }
    public boolean yAuto() { return yAuto; }

    public void setXRange(double min, double max) {
        if (!(max - min >= 1e-9) || Double.isInfinite(min)
                || Double.isInfinite(max)) return;
        xMin = min;
        xMax = max;
        yAuto = true;
        invalidate();
        notifyViewChanged();
    }

    /** Full view state (fullscreen ↔ inline sync). */
    public void setView(double xMin, double xMax,
                        double yMin, double yMax, boolean yAuto) {
        if (!(xMax - xMin >= 1e-9) || !(yMax - yMin >= 1e-12)
                || Double.isInfinite(xMin) || Double.isInfinite(xMax)
                || Double.isInfinite(yMin) || Double.isInfinite(yMax)) {
            return;
        }
        this.xMin = xMin;
        this.xMax = xMax;
        this.yMin = yMin;
        this.yMax = yMax;
        this.yAuto = yAuto;
        invalidate();
        notifyViewChanged();
    }

    public void resetView() {
        stopFling();
        xMin = -10;
        xMax = 10;
        yAuto = true;
        traceX = Double.NaN;
        invalidate();
        notifyViewChanged();
    }

    /** Current zoom scale relative to the default view (1 = reset). */
    public double zoomScale() {
        return GraphTransform.scaleForXRange(xMax - xMin);
    }

    /**
     * Zoom-slider entry point: equal-axis zoom about the centre to the
     * given scale (10^-6..10^6), preserving any pinch-set axis ratio.
     * Locks the y range like a pinch does.
     */
    public void setZoomScale(double scale) {
        double[][] r = GraphTransform.zoomToScaleAboutCentre(
                xMin, xMax, yMin, yMax, scale);
        xMin = r[0][0]; xMax = r[0][1];
        yMin = r[1][0]; yMax = r[1][1];
        yAuto = false;
        stopFling();
        invalidate();
        notifyViewChanged();
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        // Honest measure: exact spec wins, AT_MOST caps the desired
        // size, unspecified gets the desired size. Never report a
        // height larger than the parent offered.
        int w = MeasureSpec.getMode(wSpec) == MeasureSpec.UNSPECIFIED
                ? Ui.dp(getContext(), 320)
                : MeasureSpec.getSize(wSpec);
        int desiredH = Ui.dp(getContext(), 320);
        int h;
        switch (MeasureSpec.getMode(hSpec)) {
            case MeasureSpec.EXACTLY:
                h = MeasureSpec.getSize(hSpec);
                break;
            case MeasureSpec.AT_MOST:
                h = Math.min(desiredH, MeasureSpec.getSize(hSpec));
                break;
            default:
                h = desiredH;
        }
        setMeasuredDimension(w, h);
    }

    @Override
    protected void onDetachedFromWindow() {
        stopFling();
        if (velocity != null) {
            velocity.recycle();
            velocity = null;
        }
        super.onDetachedFromWindow();
    }

    // ---- coordinate helpers (delegate to pure transform) ----
    private float px(double x, int w) {
        return (float) GraphTransform.worldToScreenX(x, w, xMin, xMax);
    }

    private float py(double y, int h) {
        return (float) GraphTransform.worldToScreenY(y, h, yMin, yMax);
    }

    private double dataX(float px, int w) {
        return GraphTransform.screenToWorldX(px, w, xMin, xMax);
    }

    private static String tickLabel(double v, double step) {
        if (v == 0) return "0";
        double av = Math.abs(v);
        if (av >= 10000 || av < 0.001) {
            return String.format(Locale.US, "%.1e", v).replace("e+", "e");
        }
        int decimals = step >= 1 ? 0 : (int) Math.ceil(-Math.log10(step));
        String s = String.format(Locale.US, "%." + Math.min(decimals, 6) + "f", v);
        if (s.contains(".")) s = s.replaceAll("0+$", "").replaceAll("\\.$", "");
        return s.equals("-0") ? "0" : s;
    }

    private void autoFitY(double[] ys) {
        double[] r = GraphTransform.autoFitRange(ys);
        yMin = r[0];
        yMax = r[1];
    }

    private double[] sample(int w) {
        int n = Math.max(2, Math.min(w / 2 + 1, 700));
        if (cachedYs != null && cachedN == n && expr.equals(cachedExpr)
                && degrees == cachedDegrees
                && cachedXMin == xMin && cachedXMax == xMax) {
            return cachedYs;
        }
        double[] ys = new double[n];
        for (int i = 0; i < n; i++) {
            double x = xMin + (xMax - xMin) * i / (double) (n - 1);
            ys[i] = Calc.evaluateRaw(expr, x, degrees);
        }
        cachedYs = ys;
        cachedExpr = expr;
        cachedDegrees = degrees;
        cachedXMin = xMin;
        cachedXMax = xMax;
        cachedN = n;
        return ys;
    }

    @Override
    protected void onDraw(Canvas cv) {
        super.onDraw(cv);
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        // Grid, labels, axes, curve, trace: all clipped to the plot
        // bounds (previously only the curve was).
        cv.clipRect(0, 0, w, h);
        float d = getResources().getDisplayMetrics().density;
        refreshColors();

        double[] ys = sample(w);
        int n = ys.length;
        if (yAuto) autoFitY(ys);
        double yRange = yMax - yMin;

        double xStep = GraphTransform.tickStep(xMax - xMin, 8);
        labelPaint.setTextAlign(Paint.Align.CENTER);
        for (double gx : GraphTransform.tickPositions(xMin, xMax, 8)) {
            float sx = px(gx, w);
            cv.drawLine(sx, 0, sx, h, gridPaint);
            String label = tickLabel(gx, xStep);
            float ly = (yMin < 0 && yMax > 0)
                    ? Math.min(h - d * 4, py(0, h) + d * 15) : h - d * 5;
            cv.drawText(label, clamp(sx, d * 16, w - d * 16), ly, labelPaint);
        }
        double yStep = GraphTransform.tickStep(yRange, 6);
        labelPaint.setTextAlign(Paint.Align.LEFT);
        for (double gy : GraphTransform.tickPositions(yMin, yMax, 6)) {
            float sy = py(gy, h);
            cv.drawLine(0, sy, w, sy, gridPaint);
            if (Math.abs(gy) > yStep * 0.01) {
                cv.drawText(tickLabel(gy, yStep), d * 6,
                        clamp(sy - d * 4, d * 12, h - d * 4), labelPaint);
            }
        }
        if (xMin < 0 && xMax > 0) cv.drawLine(px(0, w), 0, px(0, w), h, axisPaint);
        if (yMin < 0 && yMax > 0) cv.drawLine(0, py(0, h), w, py(0, h), axisPaint);

        curvePath.reset();
        boolean pen = false;
        double prevY = Double.NaN;
        for (int i = 0; i < n; i++) {
            double y = ys[i];
            float sx = (float) i / (n - 1) * w;
            boolean ok = !Double.isNaN(y)
                    && y > yMin - yRange && y < yMax + yRange;
            if (ok && pen && Math.abs(y - prevY) > 2 * yRange) ok = false;
            if (!ok) {
                pen = false;
                prevY = Double.NaN;
                continue;
            }
            float sy = py(y, h);
            if (!pen) { curvePath.moveTo(sx, sy); pen = true; }
            else curvePath.lineTo(sx, sy);
            prevY = y;
        }
        cv.save();
        cv.clipRect(0, 0, w, h);
        cv.drawPath(curvePath, glowPaint);
        cv.drawPath(curvePath, curvePaint);
        cv.restore();

        drawTrace(cv, w, h, d);
    }

    private void drawTrace(Canvas cv, int w, int h, float d) {
        if (Double.isNaN(traceX) || traceX < xMin || traceX > xMax) return;
        double y = Calc.evaluateRaw(expr, traceX, degrees);
        float sx = px(traceX, w);
        cv.drawLine(sx, 0, sx, h, tracePaint);
        String label = Double.isNaN(y)
                ? "(" + Calc.format(round4(traceX)) + ", undefined)"
                : "(" + Calc.format(round4(traceX)) + ", "
                        + Calc.format(round4(y)) + ")";
        if (!Double.isNaN(y) && y >= yMin && y <= yMax) {
            float sy = py(y, h);
            cv.drawLine(0, sy, w, sy, tracePaint);
            dotPaint.setColor(Ui.VIOLET);
            cv.drawCircle(sx, sy, d * 5, dotPaint);
            dotPaint.setColor(Ui.BG);
            cv.drawCircle(sx, sy, d * 2, dotPaint);
        }
        labelPaint.setTextAlign(Paint.Align.LEFT);
        labelPaint.setColor(Ui.TEXT);
        float tw = labelPaint.measureText(label);
        float bx = clamp(sx + d * 10, d * 6, Math.max(d * 6, w - tw - d * 18));
        float by = d * 8;
        chipRect.set(bx, by, bx + tw + d * 16, by + d * 26);
        cv.drawRoundRect(chipRect,
                d * 8, d * 8, chipPaint);
        cv.drawText(label, bx + d * 8, by + d * 18, labelPaint);
        labelPaint.setColor(Ui.MUTED);
    }

    private static double round4(double v) {
        return Math.round(v * 10000) / 10000.0;
    }

    private static float clamp(float v, float lo, float hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    // ---- touch: pinch zoom, drag pan + inertia, tap trace, double-tap reset ----

    /**
     * One anisotropic pinch step: X scales by the horizontal finger
     * spread, Y by the vertical spread; the world point under the
     * previous focal point lands under the new focal point.
     */
    private void pinchStep(float prevFocusX, float prevFocusY,
                           float newFocusX, float newFocusY,
                           double factorX, double factorY) {
        int w = Math.max(1, getWidth());
        int h = Math.max(1, getHeight());
        double[][] r = GraphTransform.anisotropicPinch(
                xMin, xMax, yMin, yMax, w, h,
                prevFocusX, prevFocusY, newFocusX, newFocusY,
                factorX, factorY);
        xMin = r[0][0]; xMax = r[0][1];
        yMin = r[1][0]; yMax = r[1][1];
        yAuto = false;
        invalidate();
        notifyViewChanged();
    }

    /** (Re-)anchor pinch tracking on the first two pointers present. */
    private void anchorPinch(MotionEvent ev, int excludeIndex) {
        pinchId0 = pinchId1 = MotionEvent.INVALID_POINTER_ID;
        for (int i = 0; i < ev.getPointerCount(); i++) {
            if (i == excludeIndex) continue;
            if (pinchId0 == MotionEvent.INVALID_POINTER_ID) {
                pinchId0 = ev.getPointerId(i);
                pinchPrevX0 = ev.getX(i);
                pinchPrevY0 = ev.getY(i);
            } else if (pinchId1 == MotionEvent.INVALID_POINTER_ID) {
                pinchId1 = ev.getPointerId(i);
                pinchPrevX1 = ev.getX(i);
                pinchPrevY1 = ev.getY(i);
                break;
            }
        }
    }

    private void panBy(float dxPx, float dyPx) {
        int w = Math.max(1, getWidth());
        int h = Math.max(1, getHeight());
        double xShift = -dxPx / (double) w * (xMax - xMin);
        double[] xr = GraphTransform.panRange(xMin, xMax, xShift);
        xMin = xr[0];
        xMax = xr[1];
        if (!yAuto) {
            double yShift = dyPx / (double) h * (yMax - yMin);
            double[] yr = GraphTransform.panRange(yMin, yMax, yShift);
            yMin = yr[0];
            yMax = yr[1];
        }
        invalidate();
        notifyViewChanged();
    }

    private void stopFling() {
        flinging = false;
        flingVx = flingVy = 0;
    }

    private void startFling(double vxPxPerSec, double vyPxPerSec) {
        // Inertia is motion: honour reduced motion, and cap the
        // launch velocity so a wild flick can't pan to infinity.
        // (Decay/touch-stop/detach-stop were already correct.)
        if (Motion.reducedMotion(getContext())) return;
        double cap = 4200.0 * getResources().getDisplayMetrics().density;
        vxPxPerSec = Math.max(-cap, Math.min(cap, vxPxPerSec));
        vyPxPerSec = Math.max(-cap, Math.min(cap, vyPxPerSec));
        if (Math.hypot(vxPxPerSec, vyPxPerSec) < 120) return;
        flingVx = vxPxPerSec;
        flingVy = yAuto ? 0 : vyPxPerSec;
        flinging = true;
        flingLastMs = System.currentTimeMillis();
        postOnAnimation(flingStep);
    }

    private final Runnable flingStep = new Runnable() {
        @Override
        public void run() {
            if (!flinging) return;
            long now = System.currentTimeMillis();
            double dt = Math.min(0.05, (now - flingLastMs) / 1000.0);
            flingLastMs = now;
            if (dt > 0) {
                panBy((float) (flingVx * dt), (float) (flingVy * dt));
                double decay = Math.exp(-3.2 * dt);
                flingVx *= decay;
                flingVy *= decay;
            }
            if (Math.hypot(flingVx, flingVy) < 30) {
                stopFling();
                return;
            }
            postOnAnimation(this);
        }
    };

    @Override
    public boolean onTouchEvent(MotionEvent ev) {
        int action = ev.getActionMasked();
        switch (action) {
            case MotionEvent.ACTION_DOWN: {
                if (getParent() != null) {
                    getParent().requestDisallowInterceptTouchEvent(true);
                }
                stopFling();
                activePointerId = ev.getPointerId(0);
                downX = lastX = ev.getX();
                downY = lastY = ev.getY();
                downTime = ev.getEventTime();
                cumDx = cumDy = 0;
                dragging = false;
                multiTouch = false;
                pinchHappened = false;
                pinchId0 = pinchId1 = MotionEvent.INVALID_POINTER_ID;
                if (velocity == null) velocity = VelocityTracker.obtain();
                else velocity.clear();
                velocity.addMovement(ev);
                return true;
            }
            case MotionEvent.ACTION_POINTER_DOWN: {
                // Second finger: cancel pan/trace cleanly and anchor the
                // pinch spans/focus on the fingers as they are now, so
                // the first pinch move has zero delta (no jump).
                multiTouch = true;
                dragging = false;
                stopFling();
                anchorPinch(ev, -1);
                if (velocity != null) velocity.clear();
                return true;
            }
            case MotionEvent.ACTION_MOVE: {
                if (velocity != null) velocity.addMovement(ev);
                if (ev.getPointerCount() > 1) {
                    // Anisotropic pinch owns the gesture.
                    int i0 = ev.findPointerIndex(pinchId0);
                    int i1 = ev.findPointerIndex(pinchId1);
                    if (i0 < 0 || i1 < 0) {
                        anchorPinch(ev, -1); // tracked finger vanished
                        return true;
                    }
                    float x0 = ev.getX(i0), y0 = ev.getY(i0);
                    float x1 = ev.getX(i1), y1 = ev.getY(i1);
                    double[] factors = GraphTransform.pinchFactors(
                            Math.abs(pinchPrevX1 - pinchPrevX0),
                            Math.abs(pinchPrevY1 - pinchPrevY0),
                            Math.abs(x1 - x0), Math.abs(y1 - y0));
                    pinchHappened = true;
                    pinchStep(0.5f * (pinchPrevX0 + pinchPrevX1),
                            0.5f * (pinchPrevY0 + pinchPrevY1),
                            0.5f * (x0 + x1), 0.5f * (y0 + y1),
                            factors[0], factors[1]);
                    pinchPrevX0 = x0; pinchPrevY0 = y0;
                    pinchPrevX1 = x1; pinchPrevY1 = y1;
                    return true;
                }
                int idx = ev.findPointerIndex(activePointerId);
                if (idx < 0) return true;
                float x = ev.getX(idx), y = ev.getY(idx);
                if (!dragging
                        && Math.hypot(x - downX, y - downY) > touchSlop) {
                    dragging = true;
                    // Re-anchor at the slop crossing so the pan starts
                    // from here instead of jumping by the slop distance.
                    lastX = x;
                    lastY = y;
                    return true;
                }
                if (dragging) {
                    cumDx += Math.abs(x - lastX);
                    cumDy += Math.abs(y - lastY);
                    // A clearly vertical drag locks y (pan both axes);
                    // mostly-horizontal drags keep y auto-fit alive.
                    if (yAuto && cumDy > cumDx * 1.6f
                            && cumDy > touchSlop * 2) {
                        yAuto = false;
                    }
                    panBy(x - lastX, y - lastY);
                }
                lastX = x;
                lastY = y;
                return true;
            }
            case MotionEvent.ACTION_POINTER_UP: {
                // A finger lifts: hand over to a remaining finger and
                // re-anchor on it so the next move has zero delta.
                int upIdx = ev.getActionIndex();
                int upId = ev.getPointerId(upIdx);
                if (upId == activePointerId) {
                    int newIdx = upIdx == 0 ? 1 : 0;
                    if (newIdx < ev.getPointerCount()) {
                        activePointerId = ev.getPointerId(newIdx);
                        lastX = downX = ev.getX(newIdx);
                        lastY = downY = ev.getY(newIdx);
                    }
                } else {
                    int idx = ev.findPointerIndex(activePointerId);
                    if (idx >= 0) {
                        lastX = downX = ev.getX(idx);
                        lastY = downY = ev.getY(idx);
                    }
                }
                dragging = false;
                // If fingers remain, re-anchor the pinch on them at
                // their current positions: no span/focus jump.
                if (ev.getPointerCount() - 1 >= 2) anchorPinch(ev, upIdx);
                else pinchId0 = pinchId1 = MotionEvent.INVALID_POINTER_ID;
                if (velocity != null) velocity.clear();
                return true;
            }
            case MotionEvent.ACTION_UP: {
                if (velocity != null) velocity.addMovement(ev);
                boolean wasDrag = dragging;
                boolean wasPinch = pinchHappened || multiTouch;
                dragging = false;
                activePointerId = MotionEvent.INVALID_POINTER_ID;
                if (getParent() != null) {
                    getParent().requestDisallowInterceptTouchEvent(false);
                }
                if (wasDrag && !wasPinch && velocity != null) {
                    velocity.computeCurrentVelocity(1000);
                    startFling(velocity.getXVelocity(), velocity.getYVelocity());
                } else if (!wasDrag && !wasPinch
                        && ev.getEventTime() - downTime < 400) {
                    onTap(ev.getX(), ev.getY(), ev.getEventTime());
                }
                return true;
            }
            case MotionEvent.ACTION_CANCEL: {
                dragging = false;
                pinchId0 = pinchId1 = MotionEvent.INVALID_POINTER_ID;
                activePointerId = MotionEvent.INVALID_POINTER_ID;
                stopFling();
                if (getParent() != null) {
                    getParent().requestDisallowInterceptTouchEvent(false);
                }
                return true;
            }
            default:
                return true;
        }
    }

    /** Tap traces; a second tap nearby within 320ms resets the view. */
    private void onTap(float x, float y, long time) {
        float d = getResources().getDisplayMetrics().density;
        if (time - lastTapTime < 320
                && Math.hypot(x - lastTapX, y - lastTapY) < d * 56) {
            lastTapTime = 0;
            resetView();
            performClick();
            return;
        }
        lastTapX = x;
        lastTapY = y;
        lastTapTime = time;
        traceX = dataX(x, Math.max(1, getWidth()));
        invalidate();
        performClick();
    }

    @Override
    public boolean performClick() {
        super.performClick();
        return true;
    }
}
