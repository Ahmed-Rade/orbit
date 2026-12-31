package com.ahmed.zenallinone;

/**
 * Orbit pure motion math (no Android imports, JVM-testable).
 * One spring language app-wide: interruptible, retargetable, and
 * velocity-continuous. Crisp beats bouncy: most motion is snappy or
 * gentle; the subtle-bouncy preset is reserved for pops/completion.
 * V4.3 weight pass overshot (the owner V4.3 verdict, twice: "150ms
 * faster", all app incl. slow swipes). V4.3.1 speed pass: every
 * preset's simulated settle is ~150ms shorter than V4.3
 * (SNAPPY 367->217, GENTLE 600->450, BOUNCY 517->367,
 * PRESS 333->200; PRESS_RELEASE 300->217, floored so the return
 * stays weighted, not a pop-back), achieved by stiffness alone:
 * V4.3 damping ratios are kept exactly, so motion still lands
 * planted, not floaty, and overshoot character is unchanged.
 * Page/tab settle rides SNAPPY (full-width page 433->267ms);
 * the dock capsule keeps its LayoutLogic spring and is sped up
 * by MainActivity's PILL_TIME_SCALE instead (same trajectory,
 * time-compressed), so its praised tracking/centring is intact.
 *
 * V4.3.2 (the owner: V4.3.1's -150ms was too much for SWIPE only,
 * slow swipe back +100ms, everything else keeps V4.3.1 speed):
 * SWIPE_SETTLE is SNAPPY's twin for swipe-release settles only
 * (commit, fling and cancel/spring-back, content + dock routes).
 * Same damping ratio (0.90, planted landing, same overshoot
 * character), stiffness lowered so every formal settle lands
 * ~100ms later than SNAPPY: unit 217->317ms, full-width page
 * (1080px, MainActivity tolerances) 267->367ms, half-drag commit
 * 250->350ms, quarter-width cancel 233->333ms. Tap-switch page
 * enter and every other SNAPPY user are untouched; the capsule
 * syncs via MainActivity's PILL_TIME_SCALE_SWIPE (tap scale
 * unchanged), so page and capsule still land together.
 *
 * V4.3.3 (the owner: 367ms still fast; "just like first one was
 * good, after I told you to add the extra weight for it. only
 * for swiping between tabs though"): SWIPE_SETTLE restores the
 * exact V4.3 weighted parameters — stiffness 310 = V4.3's
 * SNAPPY, damping 0.90 unchanged throughout — so swipe-release
 * settles are bit-identical to V4.3: unit 367ms, full-width
 * page 433ms, half-drag commit 417ms, quarter cancel 383ms.
 * Capsule swipe scale likewise back to V4.3's 1.18 (~400ms
 * 1-tab, the original page/capsule landing relationship).
 * Tap-switch, press, dialogs and every other preset keep
 * their current (V4.3.1) speed. Calendar edge-swipe tab
 * switches ride the same commit/cancel routes, so they get
 * the restored settle too.
 *
 * V4.3.4 (the owner: swipe speed "is not changing"): he was right
 * perceptually. Formal settle is dominated by the invisible
 * tail (last <1% of travel, velocity tolerance): V4.3.2
 * (k=460) vs V4.3.3 (k=310) differed 367->433ms formally but
 * time-to-90%-travel only 159->194ms — two frames, and the
 * capsule's t90 was ~145ms, racing ahead of the page. A stiff
 * spring front-loads ~90% of travel into the first ~200ms no
 * matter what the tail does; finger-velocity seeding barely
 * matters either (spring accel k*remaining dwarfs it). Fix:
 * SWIPE_SETTLE is now a genuinely soft spring (k=75,
 * zeta=0.95) chosen on PERCEIVED travel: half-drag slow
 * release t50 ~188ms, t90 ~421ms (was 90/194); fling with
 * capped seeding t90 ~400ms — responsive, not instant.
 * Release velocity seeding is capped (cappedSwipeVelocity)
 * so a wild fling can't erase the weight. Tap/press/dialog
 * presets untouched.
 *
 * V4.3.7 (the owner, once the page glide was finally visible in
 * V4.3.5: "make the swiping faster"; capsule speed perfect,
 * untouched): SWIPE_SETTLE stiffness 75 -> 120, damping
 * 0.95 kept. Half-drag slow release t50 188->146ms, t90
 * 421->333ms (60fps ticker t90 433->333ms, -100ms);
 * quarter cancel t90 421->333ms; capped fling t90
 * 400->321ms. Page swipe settle only.
 */
public final class MotionLogic {
    private MotionLogic() {}

    public static final int SNAPPY = 0;
    public static final int GENTLE = 1;
    public static final int BOUNCY = 2;
    public static final int PRESS = 3;
    /** Press release: softer/slower than press-down (weighted). */
    public static final int PRESS_RELEASE = 4;
    /** Swipe-release page settle: soft weighted spring (V4.3.4). */
    public static final int SWIPE_SETTLE = 5;

    /** Dialog/menu exit: critically damped, quicker than entry. */
    public static final int EXIT = 6;

    /**
     * Spring stiffness per preset (units/s^2 per unit error).
     * V4.3.1: raised so settleTimeSec(0,1) lands ~150ms below
     * V4.3 (frame-quantised at 60fps; see header table). The
     * tight settle tolerance makes SNAPPY/PRESS stiffness look
     * extreme, but that is what a formal 217/200ms settle costs;
     * damping (below) is unchanged, so no new bounce appears.
     */
    public static float stiffness(int preset) {
        switch (preset) {
            case GENTLE: return 270f;        // V4.3: 150 (600->450ms)
            case BOUNCY: return 445f;        // V4.3: 215 (517->367ms)
            case PRESS: return 1680f;        // V4.3: 470 (333->200ms)
            case PRESS_RELEASE: return 730f; // V4.3: 360 (300->217ms)
            case SWIPE_SETTLE: return 120f;  // V4.3.7: t90 ~333ms half-drag
            case EXIT: return 2800f;
            case SNAPPY:
            default: return 1070f;           // V4.3: 310 (367->217ms)
        }
    }

    /** Damping ratio per preset (<1 = a whisper of overshoot).
     *  V4.3 values kept exactly in V4.3.1: planted, not floaty. */
    public static float dampingRatio(int preset) {
        switch (preset) {
            case GENTLE: return 0.96f;
            case BOUNCY: return 0.82f;     // ~1% overshoot, no bounce
            case EXIT: return 1.0f;
            case PRESS: return 0.94f;
            case PRESS_RELEASE: return 0.84f;
            case SWIPE_SETTLE: return 0.95f; // V4.3.4: planted, ~no overshoot
            case SNAPPY:
            default: return 0.90f;
        }
    }

    /** Mutable spring state so frame steps allocate nothing. */
    public static final class State {
        public float pos;
        public float vel;
        public State(float pos, float vel) { this.pos = pos; this.vel = vel; }
    }

    /**
     * Advance a spring toward target. Semi-implicit Euler, substepped
     * at 240Hz, dt clamped so a heavy frame can never explode it.
     * Retargeting is just calling with a new target: pos/vel carry
     * over untouched, which is what kills the "stuck" restart feel.
     */
    public static void step(State s, float target, int preset, float dtSec) {
        step(s, target, preset, dampingRatio(preset), dtSec);
    }

    /** Same spring with an explicit damping ratio (fades pass 1.0). */
    public static void step(State s, float target, int preset, float zeta, float dtSec) {
        float dt = clampDt(dtSec);
        if (dt == 0f || s == null) return;
        float k = stiffness(preset);
        float c = 2f * zeta * (float) Math.sqrt(k);
        int steps = Math.max(1, (int) Math.ceil(dt / (1f / 240f)));
        float h = dt / steps;
        float p = s.pos, v = s.vel;
        for (int i = 0; i < steps; i++) {
            float accel = k * (target - p) - c * v;
            v += accel * h;
            p += v * h;
        }
        s.pos = p;
        s.vel = v;
    }

    public static float clampDt(float dtSec) {
        if (Float.isNaN(dtSec) || dtSec <= 0f) return 0f;
        return Math.min(0.05f, dtSec);
    }

    /** Settled within position/velocity tolerances (channel units). */
    public static boolean settled(float pos, float vel, float target,
                                  float posTol, float velTol) {
        return Math.abs(pos - target) <= posTol
                && Math.abs(vel) <= velTol;
    }

    /**
     * Sanitise Settings.Global ANIMATOR_DURATION_SCALE: 0 means the
     * user turned animations off (reduce motion -> instant), absurd
     * values are clamped so motion never crawls or strobes.
     */
    public static float saneDurationScale(float scale) {
        if (Float.isNaN(scale) || scale < 0f) return 1f;
        if (scale == 0f) return 0f;
        return Math.max(0.25f, Math.min(3f, scale));
    }

    public static boolean reducedMotion(float durationScale) {
        return saneDurationScale(durationScale) == 0f;
    }

    /**
     * Dt for one Choreographer frame of a spring settle.
     * V4.3.5 ROOT CAUSE (the owner: page switch "almost instant",
     * swipe speed never changed across builds, capsule fine):
     * the preview-settle callback seeded lastFrame = frameTime
     * on its first frame, so rawDt was 0, scaledDt(0) was 0,
     * and the dt==0 branch — meant for reduce-motion — snapped
     * the settle to its end state on frame one. Every adopted
     * preview commit/cancel teleported; only the capsule (own
     * callback, first-frame dt defaulted to 1/60 like Motion's
     * ticker) ever glided. First/zero-delta frames now step a
     * nominal 1/60; 0 is returned ONLY for reduce-motion
     * (durationScale 0), which the caller checks explicitly.
     */
    public static float frameDtSec(boolean firstFrame, float rawDtSec,
                                   float durationScale) {
        if (reducedMotion(durationScale)) return 0f;
        float raw = (firstFrame || Float.isNaN(rawDtSec)
                || rawDtSec <= 0f) ? 1f / 60f : rawDtSec;
        return scaledDt(raw, durationScale);
    }

    /** Effective dt under a duration scale (2x scale = half speed). */
    public static float scaledDt(float dtSec, float durationScale) {
        float scale = saneDurationScale(durationScale);
        if (scale == 0f) return 0f;
        return clampDt(dtSec / scale);
    }

    /** Entrance stagger delay: <=40ms steps, capped total.
     *  Unchanged in V4.3.1: the GENTLE settle drop already makes
     *  a staggered entrance finish ~150ms sooner end-to-end. */
    public static long staggerDelayMs(int index) {
        if (index <= 0) return 0L;
        return Math.min(index, 8) * 36L;
    }

    /** Press-down scale, paired with a background dim/brighten. */
    public static float pressScale() { return 0.97f; }

    /**
     * Rubber-band resistance past an edge: linear near zero,
     * asymptotically approaching limitPx. Used by tab/calendar
     * overscroll so ends feel elastic, not stuck or free.
     */
    public static float rubberBand(float overscrollPx, float limitPx) {
        if (limitPx <= 0f || overscrollPx == 0f
                || Float.isNaN(overscrollPx)) return 0f;
        float sign = overscrollPx < 0f ? -1f : 1f;
        float x = Math.abs(overscrollPx);
        return sign * limitPx * (1f - (float) Math.exp(-x / limitPx));
    }

    /**
     * Fling commit decision for swipe-between-tabs: commit when the
     * drag passed the distance threshold OR velocity alone is
     * decisive in the drag direction; otherwise spring back.
     */
    public static boolean flingCommits(float dragPx, float velocityPxPerSec,
                                       float thresholdPx) {
        if (Math.abs(dragPx) >= thresholdPx) return true;
        return Math.abs(velocityPxPerSec) >= 900f
                && Math.signum(velocityPxPerSec) == Math.signum(dragPx)
                && Math.abs(dragPx) >= thresholdPx * 0.18f;
    }

    /** Direction-aware slide offset (dp) for page/mode transitions. */
    public static float slideOffsetDp(int direction) {
        if (direction > 0) return 28f;
        if (direction < 0) return -28f;
        return 0f;
    }

    /**
     * Cap finger-velocity seeding for swipe settles (px/s):
     * at most 1.2 page-widths/s, so a hard fling stays
     * responsive without erasing the settle's weight (the old
     * 7-width cap let velocity dominate the spring).
     */
    public static float cappedSwipeVelocity(float velocityPxPerSec,
                                            float widthPx) {
        if (widthPx <= 0f || Float.isNaN(velocityPxPerSec)) return 0f;
        float cap = widthPx * 1.2f;
        return Math.max(-cap, Math.min(cap, velocityPxPerSec));
    }

    /**
     * Perceived-travel time (s): how long until the spring has
     * covered {@code fraction} of the remaining travel, seeded
     * with release velocity. This — not formal settle, whose
     * tail is invisible — is what a swipe's speed feels like.
     */
    public static float travelTimeSec(float from, float target,
                                      int preset, float vel,
                                      float fraction) {
        State s = new State(from, vel);
        float span = target - from;
        if (span == 0f) return 0f;
        float t = 0f;
        while (t < 3f) {
            step(s, target, preset, 1f / 240f);
            t += 1f / 240f;
            if ((s.pos - from) / span >= fraction) return t;
        }
        return t;
    }

    /** Simulated settle time (s) at 60fps — token sanity for tests. */
    public static float settleTimeSec(float from, float target, int preset) {
        State s = new State(from, 0f);
        float t = 0f;
        float span = Math.max(0.001f, Math.abs(target - from));
        while (t < 3f && !settled(s.pos, s.vel, target,
                span * 0.004f, span * 0.08f)) {
            step(s, target, preset, 1f / 60f);
            t += 1f / 60f;
        }
        return t;
    }
}
