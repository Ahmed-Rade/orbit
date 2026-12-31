package com.ahmed.zenallinone;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.PorterDuff;
import android.graphics.drawable.Drawable;
import android.provider.Settings;
import android.view.Choreographer;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;

import java.util.ArrayList;
import java.util.WeakHashMap;

/**
 * Orbit V4.2 shared motion engine. Every animation in the app runs
 * through here: one Choreographer ticker, spring physics with
 * velocity continuity across retargets, transform/alpha only (no
 * layout thrash), no per-frame allocation in the hot loop, and
 * Settings.Global animator-duration-scale honoured (0 = instant).
 *
 * Channels per view: alpha, translationX, translationY, scaleX,
 * scaleY, rotation. Retargeting a subset (e.g. press scale) never
 * disturbs the others (e.g. an entrance fade still running).
 */
public final class Motion {
    private Motion() {}

    private static final int CH_ALPHA = 0;
    private static final int CH_TX = 1;
    private static final int CH_TY = 2;
    private static final int CH_SX = 3;
    private static final int CH_SY = 4;
    private static final int CH_ROT = 5;
    private static final int CHANNELS = 6;

    private static final float[] POS_TOL =
            {0.003f, 0.6f, 0.6f, 0.0015f, 0.0015f, 0.15f};
    private static final float[] VEL_TOL =
            {0.06f, 14f, 14f, 0.035f, 0.035f, 3.5f};

    private static final class Anim {
        final View view;
        final float[] pos = new float[CHANNELS];
        final float[] vel = new float[CHANNELS];
        final float[] target = new float[CHANNELS];
        final boolean[] active = new boolean[CHANNELS];
        final MotionLogic.State scratch = new MotionLogic.State(0f, 0f);
        final ArrayList<Runnable> endActions = new ArrayList<>(2);
        int preset = MotionLogic.SNAPPY;
        long delayUntilNanos = 0L;
        long startNanos = 0L;
        int detachedFrames = 0;
        float durationScale = 1f;
        boolean layerSet = false;

        Anim(View v) {
            view = v;
            readFromView();
            System.arraycopy(pos, 0, target, 0, CHANNELS);
        }

        void readFromView() {
            pos[CH_ALPHA] = view.getAlpha();
            pos[CH_TX] = view.getTranslationX();
            pos[CH_TY] = view.getTranslationY();
            pos[CH_SX] = view.getScaleX();
            pos[CH_SY] = view.getScaleY();
            pos[CH_ROT] = view.getRotation();
        }

        void applyToView() {
            if (active[CH_ALPHA]) view.setAlpha(clamp01(pos[CH_ALPHA]));
            if (active[CH_TX]) view.setTranslationX(pos[CH_TX]);
            if (active[CH_TY]) view.setTranslationY(pos[CH_TY]);
            if (active[CH_SX]) view.setScaleX(pos[CH_SX]);
            if (active[CH_SY]) view.setScaleY(pos[CH_SY]);
            if (active[CH_ROT]) view.setRotation(pos[CH_ROT]);
        }

        boolean allSettled() {
            for (int i = 0; i < CHANNELS; i++) {
                if (active[i] && !MotionLogic.settled(pos[i], vel[i],
                        target[i], POS_TOL[i], VEL_TOL[i])) return false;
            }
            return true;
        }

        void snapToTargets() {
            for (int i = 0; i < CHANNELS; i++) {
                if (active[i]) { pos[i] = target[i]; vel[i] = 0f; }
            }
            applyToView();
        }
    }

    private static final WeakHashMap<View, Anim> ANIMS = new WeakHashMap<>();
    private static final ArrayList<Anim> RUNNING = new ArrayList<>();
    /** Per-frame copy of RUNNING, reused so the ticker allocates nothing. */
    private static final ArrayList<Anim> FRAME = new ArrayList<>();
    private static boolean tickerRunning = false;
    private static long lastFrameNanos = 0L;

    private static final Choreographer.FrameCallback TICKER =
            new Choreographer.FrameCallback() {
        @Override public void doFrame(long frameTimeNanos) {
            float rawDt = lastFrameNanos == 0L ? 1f / 60f
                    : (frameTimeNanos - lastFrameNanos) / 1e9f;
            lastFrameNanos = frameTimeNanos;
            // Iterate a snapshot: end actions run inside finish()
            // and may cancel/start other springs, mutating RUNNING.
            // Index iteration over the live list crashed the app
            // (V4.3.1 menu Pin/Share: end action cancelled the
            // still-running scrim spring, list shrank under the
            // loop index, next get(i) threw). New springs started
            // by end actions join next frame; cancelled ones are
            // skipped via the contains check.
            FRAME.clear();
            // Element by element: addAll() would allocate a temporary array.
            for (int n = 0; n < RUNNING.size(); n++) FRAME.add(RUNNING.get(n));
            for (int n = 0; n < FRAME.size(); n++) {
                Anim a = FRAME.get(n);
                if (!RUNNING.contains(a)) continue;
                if (!a.view.isAttachedToWindow()) {
                    // Grace period: a dialog surface can be posed and
                    // animated a frame before attach lands. Dropping
                    // the anim here used to strand views at alpha 0
                    // with end actions never run (V4.2 fullscreen
                    // freeze class). Wait briefly, then snap to the
                    // targets AND run end actions — never strand.
                    if (++a.detachedFrames <= 30) continue;
                    a.snapToTargets();
                    finish(a, true);
                    continue;
                }
                a.detachedFrames = 0;
                // Watchdog: no spring may run unbounded. Force-settle
                // (snap + end actions) past a generous lifetime so a
                // pathological channel can never spin the ticker or
                // hold a dialog surface invisible.
                long budgetMs = (long) ((a.delayUntilNanos > a.startNanos
                        ? (a.delayUntilNanos - a.startNanos) / 1_000_000L
                        : 0L) + 2500f * Math.max(1f, a.durationScale));
                if (a.startNanos != 0L && frameTimeNanos - a.startNanos
                        > budgetMs * 1_000_000L) {
                    a.snapToTargets();
                    finish(a, true);
                    continue;
                }
                if (frameTimeNanos < a.delayUntilNanos) continue;
                float dt = MotionLogic.scaledDt(rawDt, a.durationScale);
                for (int ch = 0; ch < CHANNELS; ch++) {
                    if (!a.active[ch]) continue;
                    a.scratch.pos = a.pos[ch];
                    a.scratch.vel = a.vel[ch];
                    MotionLogic.step(a.scratch, a.target[ch], a.preset,
                            ch == CH_ALPHA ? 1f : MotionLogic.dampingRatio(a.preset), dt);
                    a.pos[ch] = a.scratch.pos;
                    a.vel[ch] = a.scratch.vel;
                }
                a.applyToView();
                if (a.allSettled()) {
                    a.snapToTargets();
                    finish(a, true);
                }
            }
            FRAME.clear();
            if (RUNNING.isEmpty()) {
                tickerRunning = false;
                lastFrameNanos = 0L;
            } else {
                Choreographer.getInstance().postFrameCallback(this);
            }
        }
    };

    private static void finish(Anim a, boolean runEnds) {
        RUNNING.remove(a);
        ANIMS.remove(a.view);
        if (a.layerSet) {
            a.view.setLayerType(View.LAYER_TYPE_NONE, null);
            a.layerSet = false;
        }
        if (runEnds && !a.endActions.isEmpty()) {
            ArrayList<Runnable> ends = new ArrayList<>(a.endActions);
            a.endActions.clear();
            for (Runnable r : ends) {
                try { r.run(); } catch (Exception ignored) {}
            }
        }
    }

    private static void ensureTicker() {
        if (!tickerRunning) {
            tickerRunning = true;
            lastFrameNanos = 0L;
            Choreographer.getInstance().postFrameCallback(TICKER);
        }
    }

    /** System animator duration scale (0 = animations off). */
    public static float durationScale(Context c) {
        if (c == null) return 1f;
        try {
            float s = Settings.Global.getFloat(c.getContentResolver(),
                    Settings.Global.ANIMATOR_DURATION_SCALE, 1f);
            return MotionLogic.saneDurationScale(s);
        } catch (Exception e) {
            return 1f;
        }
    }

    public static boolean reducedMotion(Context c) {
        return MotionLogic.reducedMotion(durationScale(c));
    }

    /** Subtle haptic tick; the system setting gates it. */
    public static void tick(View v) {
        if (v != null) {
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        }
    }

    /**
     * Core retarget: animate the masked channels to targets with a
     * spring preset. NaN target = leave that channel alone. If an
     * animation is already running on the view, position AND
     * velocity carry over — interrupting never sticks or snaps.
     */
    private static void animate(View v, float[] targets, int preset,
                                long delayMs, Runnable end) {
        if (v == null) {
            if (end != null) end.run();
            return;
        }
        float scale = durationScale(v.getContext());
        Anim a = ANIMS.get(v);
        if (a == null) {
            a = new Anim(v);
            ANIMS.put(v, a);
        }
        a.preset = preset;
        a.durationScale = scale;
        for (int ch = 0; ch < CHANNELS; ch++) {
            if (!Float.isNaN(targets[ch])) {
                if (!a.active[ch]) {
                    // Fresh channel starts from the view's real value.
                    a.readFromView();
                    a.vel[ch] = 0f;
                }
                a.target[ch] = targets[ch];
                a.active[ch] = true;
            }
        }
        if (end != null) a.endActions.add(end);
        if (scale == 0f) {
            a.snapToTargets();
            if (RUNNING.contains(a)) finish(a, true);
            else {
                ANIMS.remove(v);
                if (end != null) end.run();
            }
            return;
        }
        a.startNanos = System.nanoTime();
        a.detachedFrames = 0;
        a.delayUntilNanos = delayMs > 0
                ? a.startNanos + (long) (delayMs * scale * 1_000_000L)
                : 0L;
        if (!a.layerSet) {
            a.view.setLayerType(View.LAYER_TYPE_HARDWARE, null);
            a.layerSet = true;
        }
        if (!RUNNING.contains(a)) RUNNING.add(a);
        ensureTicker();
    }

    private static float[] targets(float alpha, float tx, float ty,
                                   float sx, float sy, float rot) {
        return new float[]{alpha, tx, ty, sx, sy, rot};
    }

    private static final float KEEP = Float.NaN;

    /** Animate alpha/translation/scale together (NaN = keep). */
    public static void to(View v, float alpha, float tx, float ty,
                          float scale, int preset, long delayMs,
                          Runnable end) {
        animate(v, targets(alpha, tx, ty, scale, scale, KEEP),
                preset, delayMs, end);
    }

    public static void to(View v, float alpha, float tx, float ty,
                          float scale, int preset) {
        to(v, alpha, tx, ty, scale, preset, 0L, null);
    }

    /** Cancel any running animation; view stays where it is. */
    public static void cancel(View v) {
        if (v == null) return;
        v.animate().cancel();
        Anim a = ANIMS.remove(v);
        if (a != null) {
            RUNNING.remove(a);
            if (a.layerSet) v.setLayerType(View.LAYER_TYPE_NONE, null);
        }
    }

    /** Snap to resting state (alpha 1, no transform) instantly. */
    public static void reset(View v) {
        if (v == null) return;
        cancel(v);
        v.setAlpha(1f);
        v.setTranslationX(0f);
        v.setTranslationY(0f);
        v.setScaleX(1f);
        v.setScaleY(1f);
        v.setRotation(0f);
    }

    // ---- Shared motion vocabulary ----

    /** Card entrance: fade + rise, gentle spring, optional delay. */
    public static void enter(View v, long delayMs) {
        if (v == null) return;
        if (reducedMotion(v.getContext())) { reset(v); return; }
        v.setAlpha(0f);
        v.setTranslationY(Ui.dp(v.getContext(), 16));
        to(v, 1f, KEEP, 0f, KEEP, MotionLogic.GENTLE, delayMs, null);
    }

    /** True while a page is being restored by Back: no entrance replay. */
    static boolean holdEntrance;

    /** Stagger direct children in (<=36ms steps, capped). */
    public static void stagger(ViewGroup parent) {
        if (parent == null || holdEntrance) return;
        int n = Math.min(parent.getChildCount(), 12);
        for (int i = 0; i < n; i++) {
            enter(parent.getChildAt(i), MotionLogic.staggerDelayMs(i));
        }
    }

    /**
     * Press feedback: deeper scale-down (0.955, kept) on the PRESS
     * spring, weighted return on the softer PRESS_RELEASE spring
     * (V4.3.1: both ~150ms faster to settle, 200/217ms, damping
     * and depth unchanged). Observer sees every event (long-press
     * anchoring); clicks/long-clicks still fire — touch is never
     * consumed. Interruptible: releasing mid-press retargets from
     * the current scale/velocity, never snaps.
     */
    public static void press(final View v,
                             final java.util.function.Consumer<MotionEvent> observer) {
        v.setOnTouchListener((view, ev) -> {
            if (observer != null) observer.accept(ev);
            if (!view.isEnabled()) return false;
            boolean still = reducedMotion(view.getContext());
            Drawable bg = view.getBackground();
            switch (ev.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    // Dim/brighten follows the background's own shape.
                    if (bg != null) bg.setColorFilter(
                            Ui.DARK ? 0x1AFFFFFF : 0x12000000,
                            PorterDuff.Mode.SRC_ATOP);
                    if (still) break;
                    view.setPivotX(view.getWidth() / 2f);
                    view.setPivotY(view.getHeight() / 2f);
                    to(view, KEEP, KEEP, KEEP, MotionLogic.pressScale(),
                            MotionLogic.PRESS);
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    if (bg != null) bg.clearColorFilter();
                    if (isTap(view, ev)) playIcons(view);
                    if (still) break;
                    to(view, KEEP, KEEP, KEEP, 1f,
                            MotionLogic.PRESS_RELEASE);
                    break;
            }
            return false;
        });
    }

    private static boolean isTap(View v, MotionEvent ev) {
        return ev.getActionMasked() == MotionEvent.ACTION_UP
                && ev.getX() >= 0 && ev.getX() < v.getWidth()
                && ev.getY() >= 0 && ev.getY() < v.getHeight()
                && ev.getEventTime() - ev.getDownTime()
                        < android.view.ViewConfiguration.getLongPressTimeout();
    }

    /** Animate the pressed button's own (direct child) glyphs. */
    public static void playIcons(View v) {
        if (v instanceof Icons.IconView) {
            ((Icons.IconView) v).play();
        } else if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                View child = g.getChildAt(i);
                if (child instanceof Icons.IconView) ((Icons.IconView) child).play();
            }
        }
    }

    /** Delight pop from a smaller scale (favorite, completion). */
    public static void pop(View v, float fromScale) {
        if (v == null) return;
        if (reducedMotion(v.getContext())) { reset(v); return; }
        v.setPivotX(v.getWidth() / 2f);
        v.setPivotY(v.getHeight() / 2f);
        v.setScaleX(fromScale);
        v.setScaleY(fromScale);
        to(v, KEEP, KEEP, KEEP, 1f, MotionLogic.BOUNCY);
    }

    public static void pop(View v) { pop(v, 0.82f); }

    /**
     * Pop with a rotational kick that settles back to upright
     * (V4.3 pin toggle: the pin visibly stamps in / lifts out).
     * Scale+rotation share the BOUNCY spring; reduced motion snaps
     * straight to rest.
     */
    public static void popRotate(View v, float fromScale, float fromDeg) {
        if (v == null) return;
        if (reducedMotion(v.getContext())) { reset(v); return; }
        v.setPivotX(v.getWidth() / 2f);
        v.setPivotY(v.getHeight() / 2f);
        v.setScaleX(fromScale);
        v.setScaleY(fromScale);
        v.setRotation(fromDeg);
        animate(v, targets(KEEP, KEEP, KEEP, 1f, 1f, 0f),
                MotionLogic.BOUNCY, 0L, null);
    }

    /** Spin once (shuffle/refresh glyphs), spring-eased. */
    public static void spin(View v) {
        if (v == null || reducedMotion(v.getContext())) return;
        float from = v.getRotation() % 360f;
        v.setRotation(from);
        animate(v, targets(KEEP, KEEP, KEEP, KEEP, KEEP, from + 360f),
                MotionLogic.SNAPPY, 0L, () -> v.setRotation(0f));
    }

    /**
     * Crossfade ONLY the given views: out with a direction-aware
     * slide, swap content, back in. Rapid repeats run any pending
     * swap first, so content can never end up stale or doubled.
     */
    private static final WeakHashMap<View, Runnable> PENDING_SWAP =
            new WeakHashMap<>();

    public static void crossfade(final Runnable swap, final int dir,
                                 final View... views) {
        if (views.length == 0) { swap.run(); return; }
        Runnable pending = PENDING_SWAP.remove(views[0]);
        if (pending != null) pending.run();
        if (reducedMotion(views[0].getContext())) { swap.run(); return; }
        final float shift = Ui.dp(views[0].getContext(),
                Math.abs(MotionLogic.slideOffsetDp(dir)) * 0.5f) * dir;
        final boolean[] swapped = {false};
        final Runnable doSwap = () -> {
            if (!swapped[0]) { swapped[0] = true; swap.run(); }
        };
        PENDING_SWAP.put(views[0], doSwap);
        for (final View v : views) {
            to(v, 0f, -shift, KEEP, KEEP, MotionLogic.SNAPPY, 0L, () -> {
                PENDING_SWAP.remove(views[0]);
                doSwap.run();
                v.setTranslationX(shift);
                v.setTranslationY(Ui.dp(v.getContext(), 4));
                to(v, 1f, 0f, 0f, KEEP, MotionLogic.GENTLE);
            });
        }
    }

    /**
     * Fade out while the view's height and vertical margins collapse,
     * so neighbours glide up before the caller rebuilds. Relayouts
     * each frame for 200ms (short lists only). Reduced motion: instant.
     */
    public static void out(final View v, final Runnable end) {
        if (v == null || v.getHeight() == 0 || reducedMotion(v.getContext())
                || !(v.getLayoutParams() instanceof ViewGroup.MarginLayoutParams)) {
            if (end != null) end.run();
            return;
        }
        cancel(v);
        final ViewGroup.MarginLayoutParams lp =
                (ViewGroup.MarginLayoutParams) v.getLayoutParams();
        final int h = v.getHeight(), lpH = lp.height;
        final int top = lp.topMargin, bottom = lp.bottomMargin;
        final float alpha = v.getAlpha();
        ValueAnimator va = ValueAnimator.ofFloat(0f, 1f);
        va.setDuration(200L);
        va.setInterpolator(new DecelerateInterpolator(1.5f));
        va.addUpdateListener(an -> {
            float f = (Float) an.getAnimatedValue();
            v.setAlpha(alpha * Math.max(0f, 1f - 1.6f * f));
            lp.height = Math.round(h * (1f - f));
            lp.topMargin = Math.round(top * (1f - f));
            lp.bottomMargin = Math.round(bottom * (1f - f));
            v.setLayoutParams(lp);
        });
        va.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator an) {
                if (end != null) end.run();
                // Still on screen a beat later (nothing rebuilt): restore.
                v.postDelayed(() -> {
                    if (!v.isAttachedToWindow()) return;
                    lp.height = lpH;
                    lp.topMargin = top;
                    lp.bottomMargin = bottom;
                    v.setAlpha(alpha);
                    v.setLayoutParams(lp);
                }, 600L);
            }
        });
        va.start();
    }

    private static float clamp01(float x) {
        return Math.max(0f, Math.min(1f, x));
    }
}
