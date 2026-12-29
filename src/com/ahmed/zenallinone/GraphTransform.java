package com.ahmed.zenallinone;

import java.util.Locale;

/**
 * Pure screen/world + gesture + sonification math for the graph
 * (Orbit v4). No Android imports: fully JVM-testable.
 *
 * <p>A range is {min, max}. Zooming keeps the world point under the
 * anchor fraction fixed unless a range clamp engages.
 *
 * <p>Zoom slider: position t in [-1, 1] maps log-scale to a zoom factor
 * 10^(6t), i.e. 10^-6 .. 10^6 relative to the default view (x range
 * {@link #DEFAULT_X_RANGE}), with a detent at t=0 (exactly 1x). The
 * slider scale is derived from the current x range; applying a slider
 * scale zooms BOTH axes by the same ratio about the centre, preserving
 * any anisotropic (pinch-stretched) axis ratio.
 *
 * <p>Anisotropic pinch: horizontal finger spread scales X, vertical
 * spread scales Y, independently. The world point under the previous
 * focal point lands under the new focal point (zoom + two-finger pan
 * in one transform), so adding/lifting a finger (which re-anchors the
 * previous span/focus) never jumps the view.
 *
 * <p>Sonification maps the CURRENTLY DISPLAYED viewport: visible
 * x-range -> time across the sweep, visible y-range -> pitch
 * (log scale, clamped at the viewport edges).
 */
final class GraphTransform {
    private GraphTransform() {}

    static final double MIN_X_RANGE = 1e-10;
    static final double MAX_X_RANGE = 1e13;
    static final double MIN_Y_RANGE = 1e-10;
    static final double MAX_Y_RANGE = 1e13;

    /** Default (reset) view spans; slider scale 1x means these ranges. */
    static final double DEFAULT_X_RANGE = 20.0;
    static final double DEFAULT_Y_RANGE = 10.0;

    // ---- screen <-> world ----

    static double screenToWorldX(double px, double width, double min, double max) {
        return min + (px / width) * (max - min);
    }

    static double worldToScreenX(double x, double width, double min, double max) {
        return (x - min) / (max - min) * width;
    }

    /** Y axis is flipped: screen 0 is the top (max). */
    static double screenToWorldY(double py, double height, double min, double max) {
        return max - (py / height) * (max - min);
    }

    static double worldToScreenY(double y, double height, double min, double max) {
        return height - (y - min) / (max - min) * height;
    }

    /**
     * Zoom a range by {@code factor} (>1 zooms in) around the anchor.
     * {@code anchorWorld} is the world value under the focal point and
     * {@code anchorFrac} its fraction along the axis (0..1 from min side;
     * for Y pass 1 - py/height). The anchor world point stays at the same
     * fraction afterwards, unless the new range hits the clamp.
     */
    static double[] zoomRange(double min, double max, double anchorWorld,
                              double anchorFrac, double factor,
                              double minRange, double maxRange) {
        double f = (factor > 0 && !Double.isNaN(factor)
                && !Double.isInfinite(factor)) ? factor : 1.0;
        double range = (max - min) / f;
        range = Math.max(minRange, Math.min(maxRange, range));
        double frac = Math.max(0, Math.min(1, anchorFrac));
        double anchor = Double.isNaN(anchorWorld) ? 0.0 : anchorWorld;
        double centre = clampCentre(anchor + (0.5 - frac) * range);
        return new double[]{centre - range / 2, centre + range / 2};
    }

    /** Hard bound on range centres: past this, double ulp exceeds
     *  plausible tick steps and grid loops could fail to progress. */
    static final double MAX_CENTRE = 1e12;

    static double clampCentre(double centre) {
        if (Double.isNaN(centre)) return 0.0;
        return Math.max(-MAX_CENTRE, Math.min(MAX_CENTRE, centre));
    }

    /** Shift a range by a world-space delta (pan), centre-clamped. */
    static double[] panRange(double min, double max, double deltaWorld) {
        double range = max - min;
        if (!(range > 0) || Double.isInfinite(range)) {
            return new double[]{min, max};
        }
        double d = Double.isNaN(deltaWorld) ? 0.0 : deltaWorld;
        double centre = clampCentre(0.5 * (min + max) + d);
        return new double[]{centre - range / 2, centre + range / 2};
    }

    /**
     * Grid tick positions for [min,max], index-iterated and capped.
     * The old GraphView loops advanced `gx += step`, which never
     * progresses when step < ulp(gx) (zoomed-in far from origin, or
     * auto-fit around a huge constant) — an infinite loop on the UI
     * thread inside onDraw. Here the count is bounded by
     * construction and every position is computed from its index.
     */
    static double[] tickPositions(double min, double max, int target) {
        if (!(max > min) || Double.isInfinite(min)
                || Double.isInfinite(max) || target <= 0) {
            return new double[0];
        }
        double range = max - min;
        double raw = range / target;
        double mag = Math.pow(10, Math.floor(Math.log10(raw)));
        double norm = raw / mag;
        double step = (norm < 1.5 ? 1 : norm < 3.5 ? 2
                : norm < 7.5 ? 5 : 10) * mag;
        if (!(step > 0) || Double.isInfinite(step)) return new double[0];
        double first = Math.ceil(min / step) * step;
        if (Double.isNaN(first) || Double.isInfinite(first)) {
            return new double[0];
        }
        int cap = target * 4 + 8;
        double[] buf = new double[cap];
        int n = 0;
        for (int i = 0; i < cap; i++) {
            double v = first + i * step;
            if (!(v <= max)) break;
            if (i > 0 && !(v > buf[n - 1])) break; // no-progress guard
            buf[n++] = v;
        }
        double[] out = new double[n];
        System.arraycopy(buf, 0, out, 0, n);
        return out;
    }

    /** Nice step for a range (tick label precision); 0 if degenerate. */
    static double tickStep(double range, int target) {
        if (!(range > 0) || Double.isInfinite(range) || target <= 0) {
            return 0.0;
        }
        double raw = range / target;
        double mag = Math.pow(10, Math.floor(Math.log10(raw)));
        double norm = raw / mag;
        double step = (norm < 1.5 ? 1 : norm < 3.5 ? 2
                : norm < 7.5 ? 5 : 10) * mag;
        return (step > 0 && !Double.isInfinite(step)) ? step : 0.0;
    }

    /**
     * Percentile-clipped y auto-fit. Guarantees a range wide enough
     * that tick steps progress in double arithmetic even around huge
     * constants (f(x)=1e16 previously produced yRange=0 / step=0).
     */
    static double[] autoFitRange(double[] ys) {
        int count = 0;
        for (double y : ys) {
            if (!Double.isNaN(y) && !Double.isInfinite(y)) count++;
        }
        if (count == 0) return new double[]{-5, 5};
        double[] finite = new double[count];
        int i = 0;
        for (double y : ys) {
            if (!Double.isNaN(y) && !Double.isInfinite(y)) {
                finite[i++] = y;
            }
        }
        java.util.Arrays.sort(finite);
        double lo = finite[(int) Math.floor(0.02 * (count - 1))];
        double hi = finite[(int) Math.ceil(0.98 * (count - 1))];
        // No centre clamp here: tickPositions is capped, so a huge
        // constant stays visible instead of being clamped away.
        double centre = 0.5 * (lo + hi);
        double span = (hi - lo < 1e-12)
                ? Math.max(2.0, Math.abs(centre) * 1e-9)
                : Math.max(hi - lo, Math.abs(centre) * 1e-9);
        lo = centre - span / 2;
        hi = centre + span / 2;
        double pad = span * 0.12;
        lo -= pad;
        hi += pad;
        if (lo > 0 && lo < (hi - lo)) lo = Math.min(0, lo);
        if (hi < 0 && -hi < (hi - lo)) hi = Math.max(0, hi);
        if (!(hi > lo)) { lo = centre - 1; hi = centre + 1; }
        return new double[]{lo, hi};
    }

    // ---- zoom slider (log scale, centred detent at 1x) ----

    /** Slider exponent span: scale = 10^(SLIDER_EXPONENT * t), t in [-1,1]. */
    static final double SLIDER_EXPONENT = 6.0;
    /** |t| below this snaps to exactly 1x (the centre detent). */
    static final double SLIDER_DETENT = 0.02;
    /** SeekBar progress range used by the UI; centre = MAX/2 = 1x. */
    static final int SLIDER_MAX_PROGRESS = 1200;

    static double sliderToScale(double t) {
        double c = Math.max(-1.0, Math.min(1.0, t));
        if (Math.abs(c) < SLIDER_DETENT) return 1.0;
        return Math.pow(10.0, SLIDER_EXPONENT * c);
    }

    static double scaleToSlider(double scale) {
        if (!(scale > 0) || Double.isNaN(scale)) return 0.0;
        double t = Math.log10(scale) / SLIDER_EXPONENT;
        return Math.max(-1.0, Math.min(1.0, t));
    }

    static double sliderProgressToScale(int progress) {
        double t = (progress - SLIDER_MAX_PROGRESS / 2.0)
                / (SLIDER_MAX_PROGRESS / 2.0);
        return sliderToScale(t);
    }

    static int scaleToSliderProgress(double scale) {
        double t = scaleToSlider(scale);
        int p = (int) Math.round(SLIDER_MAX_PROGRESS / 2.0
                + t * (SLIDER_MAX_PROGRESS / 2.0));
        return Math.max(0, Math.min(SLIDER_MAX_PROGRESS, p));
    }

    /** Snap a progress value into the centre detent when close to it. */
    static int snapSliderProgress(int progress) {
        int centre = SLIDER_MAX_PROGRESS / 2;
        int detentPx = (int) Math.round(SLIDER_DETENT * centre);
        return Math.abs(progress - centre) <= detentPx ? centre : progress;
    }

    /** Zoom scale implied by an x range (1x = default x range). */
    static double scaleForXRange(double xRange) {
        if (!(xRange > 0) || Double.isNaN(xRange)) return 1.0;
        return DEFAULT_X_RANGE / xRange;
    }

    /** Human label for a zoom scale: 1x, 2.5x, 0.1x, 1.0e6x, ... */
    static String scaleLabel(double scale) {
        if (!(scale > 0) || Double.isNaN(scale)) return "1\u00d7";
        if (scale >= 10000 || scale < 0.001) {
            String s = String.format(Locale.US, "%.1e", scale)
                    .replace("e+", "e").replace("e0", "e")
                    .replace("e-0", "e-");
            return s + "\u00d7";
        }
        String s;
        if (scale >= 100) s = String.format(Locale.US, "%.0f", scale);
        else if (scale >= 10) s = String.format(Locale.US, "%.1f", scale);
        else s = String.format(Locale.US, "%.2f", scale);
        if (s.contains(".")) {
            s = s.replaceAll("0+$", "").replaceAll("\\.$", "");
        }
        return s + "\u00d7";
    }

    /**
     * Equal-axis zoom about the viewport centre to reach
     * {@code targetScale} (as defined by the x range). Both ranges are
     * divided by the same ratio, so an anisotropic axis ratio set by
     * pinch is preserved. Returns {{xMin,xMax},{yMin,yMax}}.
     */
    static double[][] zoomToScaleAboutCentre(double xMin, double xMax,
                                             double yMin, double yMax,
                                             double targetScale) {
        double target = Math.max(Math.pow(10, -SLIDER_EXPONENT),
                Math.min(Math.pow(10, SLIDER_EXPONENT), targetScale));
        double current = scaleForXRange(xMax - xMin);
        double factor = target / current; // >1 zooms in
        double[] xr = zoomRange(xMin, xMax, 0.5 * (xMin + xMax), 0.5,
                factor, MIN_X_RANGE, MAX_X_RANGE);
        double[] yr = zoomRange(yMin, yMax, 0.5 * (yMin + yMax), 0.5,
                factor, MIN_Y_RANGE, MAX_Y_RANGE);
        return new double[][]{xr, yr};
    }

    // ---- anisotropic pinch ----

    /**
     * Per-axis zoom factors from finger spans. A near-zero span on an
     * axis (fingers aligned vertically/horizontally) is mostly noise,
     * so that axis's factor is damped toward 1 by span/threshold
     * instead of jumping. Per-event factors are clamped to [0.5, 2].
     *
     * @return {factorX, factorY}; >1 means fingers spread (zoom in).
     */
    static double[] pinchFactors(double oldSpanX, double oldSpanY,
                                 double newSpanX, double newSpanY) {
        return new double[]{
                axisFactor(oldSpanX, newSpanX),
                axisFactor(oldSpanY, newSpanY)};
    }

    private static double axisFactor(double oldSpan, double newSpan) {
        final double threshold = 24.0; // px of span for full sensitivity
        if (!(oldSpan > 0) || !(newSpan > 0)) return 1.0;
        double ratio = newSpan / oldSpan;
        double weight = Math.min(1.0, oldSpan / threshold);
        double f = Math.pow(ratio, weight);
        return Math.max(0.5, Math.min(2.0, f));
    }

    /**
     * Anisotropic pinch + focal pan in one step. The world point under
     * the previous focal pixel ({@code prevFocusPx/Py}) is anchored to
     * land under the new focal pixel, while X scales by
     * {@code factorX} and Y by {@code factorY} independently.
     * Returns {{xMin,xMax},{yMin,yMax}}.
     */
    static double[][] anisotropicPinch(double xMin, double xMax,
                                       double yMin, double yMax,
                                       double width, double height,
                                       double prevFocusPx, double prevFocusPy,
                                       double newFocusPx, double newFocusPy,
                                       double factorX, double factorY) {
        double anchorX = screenToWorldX(prevFocusPx, width, xMin, xMax);
        double[] xr = zoomRange(xMin, xMax, anchorX, newFocusPx / width,
                factorX, MIN_X_RANGE, MAX_X_RANGE);
        double anchorY = screenToWorldY(prevFocusPy, height, yMin, yMax);
        double[] yr = zoomRange(yMin, yMax, anchorY, 1.0 - newFocusPy / height,
                factorY, MIN_Y_RANGE, MAX_Y_RANGE);
        return new double[][]{xr, yr};
    }

    // ---- sonification of the visible viewport ----

    static final double SONIFY_DURATION_SEC = 3.0;
    static final double SONIFY_FREQ_MIN = 110.0;
    static final double SONIFY_FREQ_MAX = 880.0;

    /**
     * Map a point in the visible viewport to {timeSec, freqHz}:
     * x across [xMin,xMax] sweeps 0..duration, y across [yMin,yMax]
     * log-maps to [FREQ_MIN, FREQ_MAX]. Both clamp at the viewport
     * edges; a NaN y (undefined) yields a NaN frequency (silence).
     */
    static double[] sonifyPoint(double x, double y,
                                double xMin, double xMax,
                                double yMin, double yMax) {
        return new double[]{
                sonifyTime(x, xMin, xMax),
                sonifyFreq(y, yMin, yMax)};
    }

    static double sonifyTime(double x, double xMin, double xMax) {
        if (!(xMax > xMin)) return 0.0;
        double t = (x - xMin) / (xMax - xMin);
        t = Math.max(0.0, Math.min(1.0, t));
        return t * SONIFY_DURATION_SEC;
    }

    static double sonifyFreq(double y, double yMin, double yMax) {
        if (Double.isNaN(y)) return Double.NaN;
        if (!(yMax > yMin)) return Math.sqrt(SONIFY_FREQ_MIN * SONIFY_FREQ_MAX);
        double t = (y - yMin) / (yMax - yMin);
        t = Math.max(0.0, Math.min(1.0, t));
        return SONIFY_FREQ_MIN
                * Math.pow(SONIFY_FREQ_MAX / SONIFY_FREQ_MIN, t);
    }
}
