package com.ahmed.zenallinone;

/**
 * Pure-Java decision logic for swipe-between-tabs (Orbit v3 shell).
 * No Android imports: MainActivity feeds it raw pixels / px-per-second and
 * acts on the result, so every rule here is JVM-testable
 * (tests/TabSwipeTest.java).
 *
 * Sign convention: dx = fingerX - downX. Dragging LEFT (dx &lt; 0) heads to
 * the NEXT tab (index + 1); dragging RIGHT (dx &gt; 0) heads to the PREVIOUS
 * tab (index - 1). There is no wrap-around at either end.
 */
public final class TabSwipeLogic {

    /** Fraction of content width a drag must cover to commit on distance. */
    public static final float COMMIT_FRACTION = 0.25f;

    /** Default fling speed (px/s) that commits even on a short drag. */
    public static final float DEFAULT_FLING_PX_PER_SEC = 800f;

    /**
     * Minimum drag (px) in the fling direction before velocity alone can
     * commit, so a fast flick that barely moved (or moved the other way)
     * cannot change tabs by accident.
     */
    public static final float FLING_MIN_DX_PX = 24f;

    /** Resistance factor applied to drag distance past the first/last tab. */
    public static final float RUBBER_FACTOR = 0.35f;

    /** Hard cap on rubber-band travel, as a fraction of content width. */
    public static final float RUBBER_MAX_FRACTION = 0.20f;

    /** Edge zone (dp) for tab-swipe-from-Calendar; MainActivity converts. */
    public static final float EDGE_ZONE_DP = 24f;

    /** Fraction of width an edge swipe must cover to commit on distance. */
    public static final float EDGE_COMMIT_FRACTION = 0.12f;

    /** Dock label modes (mirror LayoutLogic.DockLabelMode ordinals). */
    public static final int DOCK_LABEL_FULL = 0;
    public static final int DOCK_LABEL_SMALL = 1;
    public static final int DOCK_LABEL_HIDDEN = 2;

    public enum Lock { NONE, HORIZONTAL, VERTICAL }

    public enum Decision { COMMIT_PREV, COMMIT_NEXT, SPRING_BACK }

    /** Which screen edge a gesture started in (for Calendar tab-swipe). */
    public enum Edge { NONE, LEFT, RIGHT }

    private TabSwipeLogic() {}

    /** Clamp an index into [0, count-1]; returns 0 for an empty tab set. */
    public static int clampIndex(int index, int count) {
        if (count <= 0) return 0;
        if (index < 0) return 0;
        if (index > count - 1) return count - 1;
        return index;
    }

    /**
     * Direction lock after touch slop. Until either axis passes the slop the
     * gesture is undecided (NONE). Once past slop, horizontal wins only when
     * it strictly dominates; ties and vertical-dominant movement lock
     * VERTICAL so ordinary scrolling always wins a diagonal.
     */
    public static Lock lockDirection(float dx, float dy, float slopPx) {
        float ax = Math.abs(dx);
        float ay = Math.abs(dy);
        if (Math.max(ax, ay) <= Math.max(0f, slopPx)) return Lock.NONE;
        return ax > ay ? Lock.HORIZONTAL : Lock.VERTICAL;
    }

    /**
     * Converts between screen x (offsets, velocities) and reading-order x,
     * where negative always means "toward the next item". Its own inverse.
     */
    public static float mirror(float x, boolean rtl) {
        return rtl ? -x : x;
    }

    /** True if a tab exists in the direction the finger is dragging. */
    public static boolean canMove(float dx, int index, int count) {
        if (count <= 1 || dx == 0f) return false;
        int i = clampIndex(index, count);
        return dx < 0f ? i < count - 1 : i > 0;
    }

    /**
     * Decide on finger-up: commit to the adjacent tab or spring back.
     * Commits when the drag covered {@link #COMMIT_FRACTION} of the width,
     * or on a fling at/above the velocity threshold in the drag direction
     * with at least {@link #FLING_MIN_DX_PX} of travel. A strong fling
     * AGAINST the drag direction (flicking back) always springs back, even
     * past the distance threshold. At the first/last tab the outward
     * direction never commits (no wrap).
     */
    public static Decision decide(float dx, float velocityXPxPerSec,
                                  float widthPx, int index, int count) {
        return decide(dx, velocityXPxPerSec, widthPx, index, count,
                DEFAULT_FLING_PX_PER_SEC);
    }

    public static Decision decide(float dx, float velocityXPxPerSec,
                                  float widthPx, int index, int count,
                                  float flingThresholdPxPerSec) {
        return decideInternal(dx, velocityXPxPerSec, widthPx, index, count,
                flingThresholdPxPerSec, COMMIT_FRACTION * widthPx);
    }

    private static Decision decideInternal(float dx, float velocityXPxPerSec,
                                           float widthPx, int index, int count,
                                           float flingThresholdPxPerSec,
                                           float commitPx) {
        if (widthPx <= 0f || count <= 1 || dx == 0f) return Decision.SPRING_BACK;
        if (!canMove(dx, index, count)) return Decision.SPRING_BACK;

        float threshold = Math.max(1f, flingThresholdPxPerSec);
        boolean strongFling = Math.abs(velocityXPxPerSec) >= threshold;
        if (strongFling && Math.signum(velocityXPxPerSec) != Math.signum(dx)) {
            return Decision.SPRING_BACK; // flicked back: user changed their mind
        }
        boolean distanceCommit = Math.abs(dx) >= Math.max(1f, commitPx);
        boolean flingCommit = strongFling && Math.abs(dx) >= FLING_MIN_DX_PX;
        if (!distanceCommit && !flingCommit) return Decision.SPRING_BACK;
        return dx < 0f ? Decision.COMMIT_NEXT : Decision.COMMIT_PREV;
    }

    // ---- Edge swipe (tab switch from the Calendar tab) ----

    /**
     * Which edge zone a touch-down x falls in. Left zone is
     * [0, edgePx), right zone is (widthPx-edgePx, widthPx]; everything
     * between is NONE and belongs to the calendar's own period swipe.
     */
    public static Edge edgeFor(float downXPx, float widthPx, float edgePx) {
        if (widthPx <= 0f || edgePx <= 0f) return Edge.NONE;
        if (downXPx < edgePx) return Edge.LEFT;
        if (downXPx > widthPx - edgePx) return Edge.RIGHT;
        return Edge.NONE;
    }

    /**
     * True when an in-progress gesture should be claimed as a tab swipe
     * rather than left to the calendar: it started in an edge zone, has
     * locked horizontal (vertical-dominant movement never claims), and is
     * heading INWARD from that edge: left edge dragging right goes to
     * the previous tab, right edge dragging left to the next, matching
     * the normal tab-swipe sign convention. An outward drag from an edge
     * (left edge dragging left) is a calendar period swipe.
     */
    public static boolean edgeGestureClaims(float downXPx, float widthPx,
                                            float edgePx, float dx, float dy,
                                            float slopPx) {
        Edge edge = edgeFor(downXPx, widthPx, edgePx);
        if (edge == Edge.NONE) return false;
        if (lockDirection(dx, dy, slopPx) != Lock.HORIZONTAL) return false;
        return edge == Edge.LEFT ? dx > 0f : dx < 0f;
    }

    /**
     * Decide an edge swipe on finger-up. Non-edge starts, outward drags
     * and vertical-dominant gestures always spring back (the calendar
     * keeps them). Inward edge swipes commit on a shorter distance than
     * a full tab swipe ({@link #EDGE_COMMIT_FRACTION} of width) or on a
     * fling, with the same flick-back cancellation and no-wrap rules.
     */
    public static Decision decideEdge(float downXPx, float edgePx,
                                      float dx, float dy,
                                      float velocityXPxPerSec,
                                      float widthPx, int index, int count,
                                      float flingThresholdPxPerSec) {
        Edge edge = edgeFor(downXPx, widthPx, edgePx);
        if (edge == Edge.NONE) return Decision.SPRING_BACK;
        if (Math.abs(dy) > Math.abs(dx)) return Decision.SPRING_BACK;
        if (edge == Edge.LEFT && dx <= 0f) return Decision.SPRING_BACK;
        if (edge == Edge.RIGHT && dx >= 0f) return Decision.SPRING_BACK;
        return decideInternal(dx, velocityXPxPerSec, widthPx, index, count,
                flingThresholdPxPerSec, EDGE_COMMIT_FRACTION * widthPx);
    }

    // ---- Dock swipe (horizontal drag on the bottom nav itself) ----

    /**
     * Decide a swipe that started on the bottom dock. Same sign
     * convention as tab swipe (drag left = next tab). Commits once the
     * drag covers commitPx (MainActivity passes ~40dp) or on a fling;
     * vertical-dominant movement and flick-backs spring back, and the
     * ends never wrap. Short of the threshold it springs back so a tap
     * (which never reaches here) still selects the tapped tab.
     */
    public static Decision decideDock(float dx, float dy,
                                      float velocityXPxPerSec,
                                      float widthPx, int index, int count,
                                      float flingThresholdPxPerSec,
                                      float commitPx) {
        if (Math.abs(dy) > Math.abs(dx)) return Decision.SPRING_BACK;
        return decideInternal(dx, velocityXPxPerSec, widthPx, index, count,
                flingThresholdPxPerSec, commitPx);
    }

    // ---- Font-scale layout decisions (dock + calendar) ----

    /** Dock content height (dp, before nav-bar inset) for a label mode. */
    public static int dockHeightDp(int labelMode) {
        if (labelMode == DOCK_LABEL_HIDDEN) return 60;
        if (labelMode == DOCK_LABEL_SMALL) return 68;
        return 72;
    }

    /**
     * True when the Day/Week/Month/Year segmented control should use
     * abbreviated labels in a scrollable row instead of four equal-weight
     * chips (which crush/wrap at large font scales or narrow widths).
     */
    public static boolean calendarSegAbbreviated(float fontScale, int widthDp) {
        float fs = fontScale > 0f ? fontScale : 1f;
        int w = widthDp > 0 ? widthDp : 360;
        return fs > 1.15f || w < 340;
    }

    /** Segmented-control label for a view mode (0 Day,1 Week,2 Month,3 Year). */
    public static String calendarSegLabel(int viewMode, boolean abbreviated) {
        String[] full = {"Day", "Week", "Month", "Year"};
        String[] abbr = {"Day", "Wk", "Mo", "Yr"};
        int i = Math.max(0, Math.min(3, viewMode));
        return abbreviated ? abbr[i] : full[i];
    }

    /** Month-grid cell minimum height (dp): grows with font, capped. */
    public static int monthCellMinHeightDp(float fontScale) {
        float fs = fontScale > 0f ? fontScale : 1f;
        return Math.round(56f * Math.min(fs, 1.6f));
    }

    /** Week-view date-block width (dp): grows with font, capped. */
    public static int weekDateBlockWidthDp(float fontScale) {
        float fs = fontScale > 0f ? fontScale : 1f;
        return Math.round(54f * Math.min(Math.max(fs, 1f), 1.35f));
    }

    /** Week compact-line time column width (dp): grows with font, capped. */
    public static int compactTimeWidthDp(float fontScale) {
        float fs = fontScale > 0f ? fontScale : 1f;
        return Math.round(76f * Math.min(Math.max(fs, 1f), 1.4f));
    }

    /** True when Year mini-months should show abbreviated month names. */
    public static boolean yearMonthAbbreviated(float fontScale, int widthDp) {
        float fs = fontScale > 0f ? fontScale : 1f;
        int w = widthDp > 0 ? widthDp : 360;
        return fs > 1.15f || w < 360;
    }

    /** Tab index a decision lands on (clamped; SPRING_BACK stays put). */
    public static int targetIndex(int index, Decision decision, int count) {
        int i = clampIndex(index, count);
        if (decision == Decision.COMMIT_NEXT) i++;
        else if (decision == Decision.COMMIT_PREV) i--;
        return clampIndex(i, count);
    }

    /**
     * Finger-following offset to actually apply to the content. In a
     * direction with a neighbouring tab the content tracks the finger 1:1
     * (clamped to one width). Past the first/last tab it rubber-bands:
     * {@link #RUBBER_FACTOR} of the drag, capped at
     * {@link #RUBBER_MAX_FRACTION} of the width.
     */
    public static float displayOffset(float dx, float widthPx,
                                      int index, int count) {
        if (widthPx <= 0f || dx == 0f) return 0f;
        if (canMove(dx, index, count)) {
            return Math.max(-widthPx, Math.min(widthPx, dx));
        }
        float cap = RUBBER_MAX_FRACTION * widthPx;
        float resisted = Math.min(Math.abs(dx) * RUBBER_FACTOR, cap);
        return Math.signum(dx) * resisted;
    }

    // ---- Slow-swipe page preview (v4.3) ----
    // the owner: on a slow swipe the incoming tab page did not render
    // until thumb release — the outgoing page slid over blank
    // background. Fix: the adjacent screen is built early (on
    // direction lock, deferred/coalesced by MainActivity) and posed
    // live beside the outgoing page for the whole drag; commit
    // adopts that exact page (no rebuild, no stagger replay),
    // cancel slides it back out and discards it. All geometry /
    // state decisions are pure here so they are JVM-testable.

    /** What MainActivity should do with the preview page this move. */
    public enum PreviewAction {
        /** Keep whatever exists (or nothing) as-is. */
        NONE,
        /** No preview yet: build the adjacent page. */
        BUILD,
        /** Preview exists for the other side: discard + build new side. */
        SWAP,
        /** No neighbour in the drag direction: discard any preview. */
        DROP
    }

    /**
     * Tab index the drag is heading to, or -1 when there is no
     * neighbour that way (drag left = next, drag right = previous,
     * ends never wrap, dx == 0 heads nowhere).
     */
    public static int previewTargetIndex(float dx, int index, int count) {
        if (count <= 1 || dx == 0f) return -1;
        int i = clampIndex(index, count);
        int target = dx < 0f ? i + 1 : i - 1;
        return target < 0 || target >= count ? -1 : target;
    }

    /**
     * Enter direction for the preview page: +1 enters from the right
     * (next tab, drag left), -1 from the left (previous, drag
     * right), 0 for no drag. Matches goTabSwipe's direction sign.
     */
    public static int previewDirection(float dx) {
        if (dx < 0f) return 1;
        if (dx > 0f) return -1;
        return 0;
    }

    /**
     * Decide the preview state transition for a drag move.
     *
     * @param existingTarget tab index of the live/scheduled preview,
     *                       or -1 when none exists
     * @param minDxPx        dead zone: below this |dx| no new preview
     *                       is built/swapped, so jitter around the
     *                       origin (rapid direction reversal) cannot
     *                       thrash builds; an existing preview simply
     *                       sits off-screen until the drag commits to
     *                       a side. Dropping at the ends is NOT gated
     *                       by the dead zone: outward = rubber-band,
     *                       never a preview.
     */
    public static PreviewAction previewAction(int existingTarget, float dx,
                                              int index, int count,
                                              float minDxPx) {
        int target = previewTargetIndex(dx, index, count);
        if (target < 0) {
            // At an end (or dx == 0 with a preview up): outward
            // drags rubber-band with no preview. dx == 0 exactly
            // keeps the preview (finger paused on the origin).
            if (dx == 0f) return PreviewAction.NONE;
            return existingTarget >= 0 ? PreviewAction.DROP
                    : PreviewAction.NONE;
        }
        if (target == existingTarget) return PreviewAction.NONE;
        if (Math.abs(dx) < Math.max(0f, minDxPx)) {
            return PreviewAction.NONE;
        }
        return existingTarget >= 0 ? PreviewAction.SWAP
                : PreviewAction.BUILD;
    }

    /**
     * Preview page translationX for a displayed drag offset. The
     * preview sits exactly adjacent to the outgoing page (its edge
     * meets the outgoing page's edge, no gap, no overlap) and
     * reaches 0 exactly when the drag covers a full width, so a
     * commit settle is a continuation of the drag pose.
     *
     * @param shownOffsetPx outgoing page offset (displayOffset /
     *                      rubber-band result, sign = drag sign)
     * @param direction     {@link #previewDirection(float)} (+1/-1)
     */
    public static float previewOffsetPx(float shownOffsetPx, float widthPx,
                                        int direction) {
        if (widthPx <= 0f || direction == 0) return 0f;
        float tx = direction * widthPx + shownOffsetPx;
        // Clamp to one width either way (overshoot on settle is
        // MainActivity's spring, which may pass 0 slightly; the
        // drag pose itself never exceeds the adjacent slot).
        return Math.max(-widthPx, Math.min(widthPx, tx));
    }

    /** Drag progress 0..1 from a displayed offset (fade/parallax). */
    public static float previewProgress(float shownOffsetPx, float widthPx) {
        if (widthPx <= 0f) return 0f;
        return Math.max(0f, Math.min(1f, Math.abs(shownOffsetPx) / widthPx));
    }

    /**
     * Preview alpha by progress: already mostly solid when its edge
     * first shows (no blank/flash), fully solid at commit. The
     * translucency early on is the subtle crossfade against the
     * outgoing page underneath.
     */
    public static float previewAlpha(float progress) {
        float p = Math.max(0f, Math.min(1f, progress));
        return 0.62f + 0.38f * p;
    }

    /** Preview scale by progress: whisper of parallax growth. */
    public static float previewScale(float progress) {
        float p = Math.max(0f, Math.min(1f, progress));
        return 0.985f + 0.015f * p;
    }

    /** Signed drag progress in [-1, 1] (for fade/parallax/pill tracking). */
    public static float signedProgress(float dx, float widthPx) {
        if (widthPx <= 0f) return 0f;
        float p = dx / widthPx;
        return Math.max(-1f, Math.min(1f, p));
    }

    /**
     * Estimate horizontal velocity (px/s) from timestamped samples
     * (milliseconds, x in px), using the first and last sample. Returns 0
     * for fewer than two samples or a non-positive time span. MainActivity
     * normally uses VelocityTracker; this is the dependency-free fallback
     * and is what the tests pin down.
     */
    public static float estimateVelocityPxPerSec(long[] timesMs, float[] xs) {
        if (timesMs == null || xs == null) return 0f;
        int n = Math.min(timesMs.length, xs.length);
        if (n < 2) return 0f;
        long dt = timesMs[n - 1] - timesMs[0];
        if (dt <= 0) return 0f;
        return (xs[n - 1] - xs[0]) * 1000f / dt;
    }
}
