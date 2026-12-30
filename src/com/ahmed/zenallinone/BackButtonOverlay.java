// Orbit · Ahmed Radi
package com.ahmed.zenallinone;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RecordingCanvas;
import android.graphics.RectF;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;

/** The one floating glass Back button. It sits over the page, so it never scrolls away. */
final class BackButtonOverlay {
    private static final float PRESS_SCALE = 1.28f;
    private static final long MIN_PRESS_MS = 110L;
    // The release spring takes about 200-217ms to settle; go back just before that.
    private static final long SETTLE_BACK_MS = 180L;

    private final MainActivity a;
    private final FrameLayout shell;
    private final FrameLayout button;
    private final Glass glass;
    private boolean shown;
    private boolean tracking;
    private boolean leaving;
    private long downAt;
    private Runnable pending;
    private int styleKey = -1;

    BackButtonOverlay(MainActivity a, FrameLayout shell, BlurTarget page) {
        this.a = a;
        this.shell = shell;
        button = new FrameLayout(a);
        button.setClickable(true);
        button.setFocusable(true);
        button.setVisibility(View.GONE);
        // Elevation only keeps the draw order; Glass paints its own soft shadow.
        button.setElevation(Ui.dp(a, 6));
        button.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View v, Outline o) {
                o.setOval(0, 0, v.getWidth(), v.getHeight());
                o.setAlpha(0f);
            }
        });
        glass = new Glass(a);
        button.setOnTouchListener((v, ev) -> touch(ev));
        button.setOnClickListener(v -> release());
        // 56dp touch target around a 44dp circle, with room for the shadow.
        shell.addView(button, new FrameLayout.LayoutParams(Ui.dp(a, 56), Ui.dp(a, 56)));
        // Refresh the glass in the same frame as the page. Only its tiny node is
        // re-recorded: nothing is invalidated, so an idle screen stays idle.
        shell.getViewTreeObserver().addOnPreDrawListener(() -> {
            if (button.getVisibility() == View.VISIBLE) glass.record(page, button);
            return true;
        });
    }

    private boolean touch(MotionEvent ev) {
        if (!shown || leaving) return true;
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                tracking = true;
                press();
                break;
            case MotionEvent.ACTION_MOVE:
                float slop = ViewConfiguration.get(a).getScaledTouchSlop();
                if (tracking && (ev.getX() < -slop || ev.getY() < -slop
                        || ev.getX() > button.getWidth() + slop
                        || ev.getY() > button.getHeight() + slop)) {
                    abort();
                }
                break;
            case MotionEvent.ACTION_UP:
                if (tracking) {
                    tracking = false;
                    button.performClick();
                }
                break;
            case MotionEvent.ACTION_CANCEL:
                if (tracking) abort();
                break;
        }
        return true;
    }

    private void press() {
        downAt = SystemClock.uptimeMillis();
        Motion.cancel(button);
        button.setAlpha(1f);
        button.setTranslationX(0f);
        glass.setLit(true);
        if (!Motion.reducedMotion(a)) scaleTo(PRESS_SCALE, MotionLogic.PRESS, null);
    }

    private void abort() {
        tracking = false;
        glass.setLit(false);
        if (!Motion.reducedMotion(a)) scaleTo(1f, MotionLogic.PRESS_RELEASE, null);
    }

    /** Finger, keyboard and screen reader all end here: settle back, then go back once. */
    private void release() {
        if (!shown || leaving) return;
        if (Motion.reducedMotion(a)) {
            glass.setLit(false);
            a.onBackPressed();
            return;
        }
        // No touch just before this click (keyboard, screen reader): press first.
        if (SystemClock.uptimeMillis() - downAt > ViewConfiguration.getLongPressTimeout()
                && button.getScaleX() == 1f) {
            press();
        }
        leaving = true;
        final Object page = a.page();
        pending = () -> {
            pending = null;
            glass.setLit(false);
            scaleTo(1f, MotionLogic.PRESS_RELEASE, null);
            // The spring's last frames are too small to see, so don't wait for them.
            pending = () -> {
                pending = null;
                leaving = false;
                // Skip if something else (system Back, a tab) already moved on.
                if (shown && a.page() == page) a.onBackPressed();
            };
            button.postDelayed(pending, (long) (SETTLE_BACK_MS * Motion.durationScale(a)));
        };
        // A quick tap still gets a visible swell before it returns.
        button.postDelayed(pending,
                Math.max(0L, MIN_PRESS_MS - (SystemClock.uptimeMillis() - downAt)));
    }

    private void scaleTo(float scale, int preset, Runnable end) {
        Motion.to(button, Float.NaN, Float.NaN, Float.NaN, scale, preset, 0L, end);
    }

    /** Drop any press or pending Back and return to rest. */
    private void rest() {
        if (pending != null) button.removeCallbacks(pending);
        pending = null;
        tracking = leaving = false;
        glass.setLit(false);
        Motion.reset(button);
    }

    /**
     * @param top  status bar / cutout inset plus the page's own top padding
     * @param side inset plus page padding on the start side (right in Arabic)
     */
    void update(boolean visible, boolean onSky, boolean arabic, int top, int side) {
        if (visible) {
            style(onSky, arabic);
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) button.getLayoutParams();
            int gravity = Gravity.TOP | (arabic ? Gravity.RIGHT : Gravity.LEFT);
            int pad = Ui.dp(a, 6);
            int ml = arabic ? 0 : side - pad, mt = top - pad, mr = arabic ? side - pad : 0;
            // Re-layout only when the position really moved.
            if (lp.gravity != gravity || lp.leftMargin != ml
                    || lp.topMargin != mt || lp.rightMargin != mr) {
                lp.gravity = gravity;
                lp.setMargins(ml, mt, mr, 0);
                button.setLayoutParams(lp);
            }
        }
        if (visible == shown) return;
        shown = visible;
        float alpha = button.getAlpha();
        rest();
        float from = Ui.dp(a, arabic ? 10 : -10);
        if (Motion.reducedMotion(a)) {
            button.setVisibility(visible ? View.VISIBLE : View.GONE);
        } else if (visible) {
            button.setAlpha(0f);
            button.setTranslationX(from);
            button.setVisibility(View.VISIBLE);
            button.animate().alpha(1f).translationX(0f).setDuration(180L)
                    .withEndAction(null).start();
        } else {
            button.setAlpha(alpha);
            button.animate().alpha(0f).translationX(from).setDuration(140L)
                    .withEndAction(() -> { if (!shown) button.setVisibility(View.GONE); })
                    .start();
        }
    }

    private void style(boolean onSky, boolean arabic) {
        glass.setTone(onSky, Ui.DARK, Ui.BG);
        int key = java.util.Arrays.hashCode(new int[] {
                onSky ? 1 : 0, arabic ? 1 : 0, Ui.DARK ? 1 : 0, Ui.BG, Ui.TEXT}) & 0x7FFFFFFF;
        if (key == styleKey) return; // same look: keep the views
        styleKey = key;
        button.removeAllViews();
        button.addView(glass, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        View icon = Icons.make(a, "back", onSky ? 0xFFFFFFFF : Ui.TEXT, 20);
        if (arabic) icon.setScaleX(-1f);
        button.addView(icon, new FrameLayout.LayoutParams(
                Ui.dp(a, 20), Ui.dp(a, 20), Gravity.CENTER));
        button.setContentDescription(arabic ? "\u0631\u062c\u0648\u0639" : "Back");
    }

    /** Shadow, live blurred and magnified backdrop (API 31+), clear tint, inner glow and rim light. */
    private static final class Glass extends View {
        private static final float BLUR_DP = 5f;
        private static final float LENS = 0.84f; // sample less than we show: refraction

        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF arc = new RectF();
        private final Path circle = new Path();
        private final RenderNode blurred; // null below API 31: static glass
        private boolean sky, dark, lit;
        private int base;
        // Built once per look, not once per frame.
        private Shader shadow, tint, glow, rim;
        private int shaderKey = -1;

        Glass(MainActivity a) {
            super(a);
            if (Build.VERSION.SDK_INT >= 31) {
                blurred = new RenderNode("orbit-back-blur");
                float radius = BLUR_DP * getResources().getDisplayMetrics().density;
                blurred.setRenderEffect(RenderEffect.createBlurEffect(
                        radius, radius, Shader.TileMode.CLAMP));
            } else {
                blurred = null;
            }
        }

        void setTone(boolean sky, boolean dark, int base) {
            if (this.sky == sky && this.dark == dark && this.base == base) return;
            this.sky = sky;
            this.dark = dark;
            this.base = base;
            invalidate();
        }

        void setLit(boolean lit) {
            if (this.lit == lit) return;
            this.lit = lit;
            invalidate();
        }

        /** Re-point the blur node at the page under the button. No pixels on the CPU. */
        void record(BlurTarget page, View host) {
            if (blurred == null || !isHardwareAccelerated() || host.getWidth() == 0) return;
            float d = getResources().getDisplayMetrics().density;
            int size = Math.round(44 * d);
            float span = 44 * d * LENS;
            float left = host.getLeft() + host.getWidth() / 2f - span / 2f;
            float top = host.getTop() + host.getHeight() / 2f - span / 2f;
            blurred.setPosition(0, 0, size, size);
            RecordingCanvas c = blurred.beginRecording();
            try {
                c.drawColor(base);
                c.scale(size / span, size / span);
                c.translate(page.getLeft() - left, page.getTop() - top);
                Drawable bg = page.getBackground();
                if (bg != null) bg.draw(c);
                c.drawRenderNode(page.node);
            } finally {
                blurred.endRecording();
            }
        }

        @Override protected void onDraw(Canvas c) {
            float d = getResources().getDisplayMetrics().density;
            float cx = getWidth() / 2f, cy = getHeight() / 2f, r = 22 * d;
            paint.setColor(0xFF000000);
            boolean live = blurred != null && c.isHardwareAccelerated();
            boolean night = sky || dark;

            int key = (getWidth() << 16 ^ getHeight()) << 4
                    | (sky ? 8 : 0) | (dark ? 4 : 0) | (lit ? 2 : 0) | (live ? 1 : 0);
            if (key != shaderKey) {
                shaderKey = key;
                shadow = tint = glow = rim = null;
                circle.rewind();
                circle.addCircle(cx, cy, r, Path.Direction.CW);
            }

            // Soft shadow, only outside the circle so the glass stays clear.
            float outer = r + 6 * d, sy = cy + 1.5f * d;
            paint.setStyle(Paint.Style.FILL);
            if (shadow == null) shadow = new RadialGradient(cx, sy, outer,
                    new int[] {0, 0, night ? 0x55000000 : 0x2A0B1220, 0},
                    new float[] {0f, (r - 2 * d) / outer, r / outer, 1f},
                    Shader.TileMode.CLAMP);
            paint.setShader(shadow);
            c.drawCircle(cx, sy, outer, paint);

            if (live) {
                c.save();
                c.clipPath(circle); // the rim stroke covers the clip edge
                c.translate(cx - r, cy - r);
                c.drawRenderNode(blurred);
                c.restore();
            }

            // Tint: thin over a live backdrop, denser when there is none.
            int hi = sky ? 0x66273248 : dark ? 0x70384152 : 0x8CFFFFFF;
            int lo = sky ? 0x80101828 : dark ? 0x8C1B212D : 0x59F1F4F9;
            if (!live) {
                hi |= 0xD9000000;
                lo |= 0xC7000000;
            }
            if (tint == null) tint = new LinearGradient(0, cy - r, 0, cy + r, hi, lo,
                    Shader.TileMode.CLAMP);
            paint.setShader(tint);
            c.drawCircle(cx, cy, r, paint);

            // Inner glow gathering at the edge, brighter while touched.
            int glow = lit ? 0x66FFFFFF : night ? 0x30FFFFFF : 0x59FFFFFF;
            if (this.glow == null) this.glow = new RadialGradient(cx, cy, r,
                    new int[] {0, 0, glow},
                    new float[] {0f, 0.66f, 1f}, Shader.TileMode.CLAMP);
            paint.setShader(this.glow);
            c.drawCircle(cx, cy, r, paint);

            // Rim: light catches top-left and bounces off bottom-right.
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(Math.max(1f, 1.2f * d));
            if (rim == null) rim = new LinearGradient(cx - r, cy - r, cx + r, cy + r,
                    new int[] {night ? 0xB3FFFFFF : 0xFFFFFFFF,
                            night ? 0x1AFFFFFF : 0x240B1220,
                            night ? 0x66FFFFFF : 0xE6FFFFFF},
                    null, Shader.TileMode.CLAMP);
            paint.setShader(rim);
            c.drawCircle(cx, cy, r - 0.6f * d, paint);
            if (!night) {
                paint.setShader(null);
                paint.setStrokeWidth(Math.max(1f, 0.5f * d));
                paint.setColor(0x1F0B1220);
                c.drawCircle(cx, cy, r, paint);
            }

            // Specular streak across the upper curve.
            paint.setShader(null);
            paint.setColor(night ? 0x59FFFFFF : 0xCCFFFFFF);
            paint.setStrokeWidth(1.5f * d);
            paint.setStrokeCap(Paint.Cap.ROUND);
            float in = r - 3.5f * d;
            arc.set(cx - in, cy - in, cx + in, cy + in);
            c.drawArc(arc, 205f, 70f, false, paint);
            paint.setStrokeCap(Paint.Cap.BUTT);
            paint.setColor(0xFF000000); // shaders use the paint's alpha
        }
    }
}
