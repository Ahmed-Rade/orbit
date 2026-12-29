package com.ahmed.zenallinone;

/**
 * Pure font-scale layout decisions for Orbit v4 (no Android imports, so
 * JVM tests can load it directly — same trick as Theme/Ui palette).
 *
 * Guiding rule (v4 audit): respect the system font scale. When text gets
 * bigger, controls wrap / scroll / stack — they never crush, wrap
 * letter-by-letter, or silently shrink back down. Ellipsizing is only
 * the last resort inside a single-line control.
 *
 * All widths are dp at fontScale 1.0 unless stated otherwise; callers
 * pass chip/label widths measured (or estimated) at the current scale.
 */
public final class LayoutLogic {
    private LayoutLogic() {}

    /** At/above this system font scale, layouts switch to roomy modes. */
    public static final float LARGE_FONT_THRESHOLD = 1.15f;
    /** At/above this, even dock labels / inline labels give up. */
    public static final float HUGE_FONT_THRESHOLD = 1.45f;

    /** How a row of chips should be laid out. */
    public enum ChipRowMode {
        /** Everything fits on one line. */
        INLINE,
        /** One line, horizontally scrollable (overflow reachable). */
        SCROLL,
        /** Wrap onto multiple lines (everything visible at once). */
        WRAP
    }

    /** How bottom-dock tab labels should render. */
    public enum DockLabelMode {
        /** Normal label size. */
        FULL,
        /** Smaller label, still single-line. */
        SMALL,
        /** Icon only — labels would crush/ellipsize into noise. */
        HIDDEN
    }

    /** How an equal-weight segmented control should be laid out. */
    public enum SegmentedMode {
        /** Equal-weight segments on one line (the classic look). */
        INLINE,
        /** Segments keep natural width in a horizontal scroll row. */
        SCROLL,
        /** Segments wrap (e.g. 2x2) at natural width. */
        WRAP
    }

    /** Sanitise a font scale: NaN / non-positive / absurd -> 1.0, cap 2.5. */
    public static float saneFontScale(float fontScale) {
        if (Float.isNaN(fontScale) || Float.isInfinite(fontScale)
                || fontScale <= 0f) {
            return 1.0f;
        }
        return Math.min(fontScale, 2.5f);
    }

    public static boolean isLargeFont(float fontScale) {
        return saneFontScale(fontScale) >= LARGE_FONT_THRESHOLD;
    }

    public static boolean isHugeFont(float fontScale) {
        return saneFontScale(fontScale) >= HUGE_FONT_THRESHOLD;
    }

    /**
     * Decide a chip row's mode.
     *
     * @param availableDp width the row may occupy
     * @param totalChipDp summed chip widths incl. gaps, at current scale
     * @param fontScale   system font scale
     *
     * Fits -> INLINE. At large font, prefer WRAP so every option stays
     * visible/tappable without a hidden scroll. At normal font a modest
     * overflow SCROLLs (keeps the one-line look); a big overflow WRAPs
     * rather than hiding most chips off-screen.
     */
    public static ChipRowMode chipRowMode(float availableDp, float totalChipDp,
                                          float fontScale) {
        if (totalChipDp <= 0f) return ChipRowMode.INLINE;
        if (availableDp <= 0f) return ChipRowMode.WRAP;
        if (totalChipDp <= availableDp) return ChipRowMode.INLINE;
        if (isLargeFont(fontScale)) return ChipRowMode.WRAP;
        return totalChipDp <= availableDp * 1.6f
                ? ChipRowMode.SCROLL : ChipRowMode.WRAP;
    }

    /**
     * Decide a segmented control's mode. Equal-weight segments are the
     * classic crush case (Calculator Basic/Scientific/Solve/Graph), so
     * the estimate uses the longest label for every segment: if the
     * widest label fits its equal share, INLINE is safe.
     *
     * @param availableDp    width the control may occupy
     * @param segmentCount   number of segments
     * @param longestLabelDp widest label + its horizontal padding, current scale
     * @param fontScale      system font scale
     */
    public static SegmentedMode segmentedMode(float availableDp, int segmentCount,
                                              float longestLabelDp, float fontScale) {
        if (segmentCount <= 1 || longestLabelDp <= 0f) return SegmentedMode.INLINE;
        if (availableDp <= 0f) return SegmentedMode.WRAP;
        float needed = segmentCount * longestLabelDp;
        if (needed <= availableDp) return SegmentedMode.INLINE;
        // Few segments wrap neatly (2x2); many segments scroll better.
        if (isLargeFont(fontScale) && segmentCount <= 4) return SegmentedMode.WRAP;
        return needed <= availableDp * 1.8f
                ? SegmentedMode.SCROLL : SegmentedMode.WRAP;
    }

    /**
     * Dock labels: 5 tabs share the width, so each label gets roughly
     * widthDp/5. Shrink the label a step at large font / narrow screens,
     * hide it entirely when it could only ellipsize.
     *
     * @param fontScale system font scale
     * @param widthDp   full dock width in dp
     */
    public static DockLabelMode dockLabelMode(float fontScale, float widthDp) {
        float fs = saneFontScale(fontScale);
        if (widthDp > 0f && widthDp < 320f) return DockLabelMode.HIDDEN;
        if (fs >= 1.6f) return DockLabelMode.HIDDEN;
        if (fs >= LARGE_FONT_THRESHOLD) return DockLabelMode.SMALL;
        if (widthDp > 0f && widthDp < 380f) return DockLabelMode.SMALL;
        return DockLabelMode.FULL;
    }

    /**
     * Lines a tile/card subtitle may use. Bigger text gets more lines
     * instead of being ellipsized away sooner.
     */
    public static int tileSubtitleLines(float fontScale) {
        float fs = saneFontScale(fontScale);
        if (fs >= 1.6f) return 3;
        if (fs >= LARGE_FONT_THRESHOLD) return 2;
        return 1;
    }

    /**
     * Should a field label stack above its control instead of sitting
     * inline? True at large font when label + control don't comfortably
     * share the width (the Tasks "Priority: Low Normal High" crush).
     */
    public static boolean stackLabelAbove(float fontScale, float availableDp,
                                          float labelDp, float controlDp) {
        if (availableDp <= 0f) return isLargeFont(fontScale);
        if (labelDp + controlDp > availableDp) return true;
        // Tight-but-fitting at large font still stacks: breathing room
        // beats a squeezed row.
        return isLargeFont(fontScale)
                && labelDp + controlDp > availableDp * 0.85f;
    }

    /** Minimum touch height (dp) for chips/buttons at a font scale. */
    public static int minControlHeightDp(float fontScale) {
        float fs = saneFontScale(fontScale);
        // 40dp chip floor, growing with text so glyphs never clip.
        return Math.round(Math.max(40f, 34f * fs));
    }

    /**
     * Number of lines a wrapping row needs for the given child widths.
     * A child wider than the row still gets its own line (it ellipsizes
     * inside itself as the last resort).
     */
    public static int wrapLineCount(float[] childWidthsDp, float availableDp,
                                    float gapDp) {
        if (childWidthsDp == null || childWidthsDp.length == 0) return 0;
        if (availableDp <= 0f) return childWidthsDp.length;
        int lines = 1;
        float x = 0f;
        for (float w : childWidthsDp) {
            float need = (x > 0f ? gapDp : 0f) + Math.max(0f, w);
            if (x > 0f && x + need > availableDp) {
                lines++;
                x = Math.max(0f, w);
            } else {
                x += need;
            }
        }
        return lines;
    }

    /**
     * Popup placement: prefer below the anchor point; flip above when
     * the popup would run off the bottom and there is room above.
     *
     * @return true if the popup should open above the anchor
     */
    public static boolean popupAbove(float anchorYDp, float popupHeightDp,
                                     float screenHeightDp, float marginDp) {
        if (popupHeightDp <= 0f || screenHeightDp <= 0f) return false;
        boolean fitsBelow = anchorYDp + popupHeightDp
                <= screenHeightDp - marginDp;
        if (fitsBelow) return false;
        return anchorYDp - popupHeightDp >= marginDp;
    }

    /** Clamp a popup's top-left coordinate inside the screen margins. */
    public static float clampPopup(float posDp, float popupSizeDp,
                                   float screenSizeDp, float marginDp) {
        float max = screenSizeDp - marginDp - popupSizeDp;
        if (max < marginDp) return marginDp;
        return Math.max(marginDp, Math.min(posDp, max));
    }

    // ================= v4.1: tile titles =================
    // Root cause of the surviving "Calculato/r" wrap: TodayScreen's
    // quickTile was the one tile builder that never got singleLine —
    // it allowed tileSubtitleLines(fs)+1 lines, and its label sat
    // beside a 44dp circle in a half-width tile (~76dp for text at
    // 380dp wide), so "Calculator" at 15sp bold (~88dp even at
    // fontScale 1.0) wrapped. The large-font full-width stack only
    // kicked in at fs>=1.15, below which the crush remained. Fix:
    // every tile title is single-line + autosize-to-fit with a
    // shrink floor of 80% of base (never ellipsize a tile title
    // before shrinking it), and the Today tile puts its label
    // under the icon so it owns the full tile width.

    /** Autosize floor for a tile title: shrink at most ~20%. */
    public static float tileTitleFloorSp(float baseSp) {
        return baseSp > 0f ? baseSp * 0.8f : baseSp;
    }

    /**
     * Estimated bold-text width (dp) for fit checks/tests.
     * ~0.56em average glyph advance for bold UI text is a safe
     * over-estimate for mixed-case labels.
     */
    public static float estBoldTextWidthDp(int charCount, float sizeSp,
                                           float fontScale) {
        if (charCount <= 0 || sizeSp <= 0f) return 0f;
        return charCount * 0.56f * sizeSp * saneFontScale(fontScale);
    }

    /**
     * True if a tile title fits its available width once autosize
     * has shrunk it to the 80% floor (i.e. it will not ellipsize).
     */
    public static boolean tileTitleFits(float availableDp, int charCount,
                                        float baseSp, float fontScale) {
        if (availableDp <= 0f) return false;
        return estBoldTextWidthDp(charCount, tileTitleFloorSp(baseSp),
                fontScale) <= availableDp;
    }

    // ================= v4.1: dock capsule =================
    // The v4 pill was sized to the selected label (content+28dp
    // wide, dock-16dp tall), so "Calendar" produced a ~70x52dp
    // stretched oval that changed size per tab/font. v4.1: a fixed
    // capsule behind the ICON only (label sits below it, colour-
    // transitioning), same size for every tab, sliding with a
    // spring settle and jelly stretch while it travels. Position
    // is tracked in tab units (2.0 = centred on tab 2).

    /** Fixed capsule width (dp): tab-relative but label-independent. */
    public static float dockPillWidthDp(float tabWidthDp) {
        if (tabWidthDp <= 0f) return 60f;
        return Math.max(46f, Math.min(64f, tabWidthDp - 12f));
    }

    /** Fixed capsule height (dp); taller when labels are hidden. */
    public static float dockPillHeightDp(boolean labelsHidden) {
        return labelsHidden ? 42f : 34f;
    }

    /** Capsule left edge (dp, rel. dock content) for a tab-unit pos. */
    public static float dockPillXDp(float posTabs, float tabWidthDp,
                                    float pillWidthDp) {
        return posTabs * tabWidthDp + (tabWidthDp - pillWidthDp) / 2f;
    }

    /**
     * Clamp a pill position to [0, count-1] with rubber-banding:
     * overshoot past either end is damped to 25% so a drag at the
     * first/last tab stretches instead of hard-stopping.
     */
    public static float clampPillPos(float posTabs, int tabCount) {
        if (tabCount <= 1) return 0f;
        float max = tabCount - 1f;
        if (posTabs < 0f) return posTabs * 0.25f;
        if (posTabs > max) return max + (posTabs - max) * 0.25f;
        return posTabs;
    }

    /**
     * How "selected" tab i looks when the pill is at posTabs:
     * 1 centred on it, 0 a full tab away, smoothstep in between.
     * Drives icon pop + icon/label colour transition while the
     * pill slides or follows the finger.
     */
    public static float pillWeight(float posTabs, int tabIndex) {
        float d = Math.abs(posTabs - tabIndex);
        if (d >= 1f) return 0f;
        float t = 1f - d;
        return t * t * (3f - 2f * t);
    }

    /**
     * Jelly stretch while travelling: widest mid-flight between
     * tabs (frac 0.5) or mid-animation, back to 1 at rest.
     *
     * @param travel 0..1 how "in motion" the pill is
     */
    public static float jellyScaleX(float travel) {
        float t = Math.max(0f, Math.min(1f, travel));
        return 1f + 0.22f * t;
    }

    /** Jelly squash paired with {@link #jellyScaleX}. */
    public static float jellyScaleY(float travel) {
        float t = Math.max(0f, Math.min(1f, travel));
        return 1f - 0.10f * t;
    }

    /** Travel amount from pill position alone (0 on a tab, 1 midway). */
    public static float pillTravel(float posTabs) {
        float frac = Math.abs(posTabs - Math.round(posTabs));
        return Math.min(1f, frac * 2f);
    }

    /** Icon pop scale for a tab at the given selection weight. */
    public static float dockIconScale(float weight) {
        float w = Math.max(0f, Math.min(1f, weight));
        return 1f + 0.14f * w;
    }

    // ================= v4.1.2: dock spring + exact centring =================
    // the owner: capsule "could feel stuck while switching" and icons
    // not perfectly centred. Causes: (a) each tap restarted a
    // fixed-duration overshoot animator from zero velocity and the
    // heavy screen build ran before it even started, so rapid taps
    // kept resetting the clock; (b) capsule Y was estimated from
    // label size instead of the icon's real laid-out centre.
    // Fix: a retargetable damped spring (position+velocity carry
    // across retargets, jelly from velocity) and capsule anchored
    // to measured icon centres (MainActivity), with the pure math
    // here so it is unit-testable.

    /** Spring stiffness (tab-units/s^2 per tab-unit of error). */
    public static final float DOCK_SPRING_K = 260f;
    /** Damping ratio: snappy settle, one soft overshoot. */
    public static final float DOCK_SPRING_ZETA = 0.74f;

    /**
     * One spring integration step (semi-implicit Euler, substepped
     * so a long frame can't blow up). Returns {pos, vel} in tab
     * units / tab-units-per-second. Retargeting = calling with a
     * new target and the SAME pos/vel: motion is continuous, no
     * velocity reset, so tap-tap-tap never sticks or snaps.
     */
    public static float[] dockSpringStep(float pos, float vel,
                                         float target, float dtSec) {
        float dt = Math.max(0f, Math.min(0.05f, dtSec));
        if (dt == 0f) return new float[]{pos, vel};
        float c = 2f * DOCK_SPRING_ZETA * (float) Math.sqrt(DOCK_SPRING_K);
        int steps = Math.max(1, (int) Math.ceil(dt / (1f / 240f)));
        float h = dt / steps;
        float p = pos, v = vel;
        for (int i = 0; i < steps; i++) {
            float accel = DOCK_SPRING_K * (target - p) - c * v;
            v += accel * h;
            p += v * h;
        }
        return new float[]{p, v};
    }

    /** Settled = close enough and slow enough to snap exactly. */
    public static boolean dockSpringSettled(float pos, float vel,
                                            float target) {
        return Math.abs(pos - target) < 0.004f && Math.abs(vel) < 0.08f;
    }

    /**
     * v4.2.1 swipe-capsule mapping: capsule position (tab units)
     * as a direct function of finger drag. Full page/dock-width
     * drag = one tab of travel; sign: drag left (dx &lt; 0) =
     * next tab. Rubber-banded past the ends via clampPillPos.
     * Pure so the swipe path is JVM-testable (the v4.2 bug was
     * ownership, not math — but the mapping is pinned here so
     * content/dock/edge routes can never diverge).
     */
    public static float pillPosForDrag(float anchorTabs, float dxPx,
                                       float widthPx, int tabCount) {
        if (widthPx <= 0f) return clampPillPos(anchorTabs, tabCount);
        return clampPillPos(anchorTabs + (-dxPx / widthPx), tabCount);
    }

    /**
     * Capsule spring velocity (tabs/sec) handed off from the
     * finger at release: same sign convention as pillPosForDrag,
     * clamped so a wild fling can't launch the capsule.
     */
    public static float pillVelForRelease(float velocityXPxPerSec,
                                          float widthPx) {
        if (widthPx <= 0f) return 0f;
        float v = -velocityXPxPerSec / widthPx;
        return Math.max(-8f, Math.min(8f, v));
    }

    /** Jelly travel 0..1 from spring velocity (tabs/sec). */
    public static float jellyFromVelocity(float velTabsPerSec) {
        return Math.max(0f, Math.min(1f, Math.abs(velTabsPerSec) / 6f));
    }

    /**
     * Interpolate a centre coordinate at fractional tab position
     * from measured per-tab centres; outside the ends, extrapolate
     * with the end spacing (rubber-band drag past first/last tab).
     */
    public static float interpCenter(float[] centers, float posTabs) {
        if (centers == null || centers.length == 0) return 0f;
        if (centers.length == 1) return centers[0];
        float p = Math.max(-1f, Math.min(centers.length, posTabs));
        int i = (int) Math.floor(p);
        if (i < 0) {
            return centers[0] + p * (centers[1] - centers[0]);
        }
        if (i >= centers.length - 1) {
            int n = centers.length;
            return centers[n - 1] + (p - (n - 1))
                    * (centers[n - 1] - centers[n - 2]);
        }
        float f = p - i;
        return centers[i] + f * (centers[i + 1] - centers[i]);
    }

    /**
     * Optical-centre offset (dp) of each dock glyph from its view
     * centre, from the 24-unit glyph bounds in Icons: notes body
     * spans x 6..18.5 (centre 12.25), calendar spans y 3.2..20.2
     * (centre 11.7); sun/tasks/tools are centred on 12,12.
     * Scaled by icon size. Capsule centres on view centre + this.
     */
    public static float dockGlyphOffsetXDp(int tabIndex, float iconDp) {
        float units = tabIndex == 1 ? 0.25f : 0f; // notes
        return units / 24f * iconDp;
    }

    public static float dockGlyphOffsetYDp(int tabIndex, float iconDp) {
        float units = tabIndex == 2 ? -0.3f : 0f; // calendar
        return units / 24f * iconDp;
    }

    /**
     * Dock label size in dp (NOT sp): grows a little with the
     * system font but is capped so "Calendar" always fits its tab
     * cell single-line at phone widths, whatever the font scale.
     */
    public static float dockLabelSizeDp(float fontScale, float widthDp) {
        float fs = saneFontScale(fontScale);
        float size = 11f * Math.min(fs, 1.15f);
        size = Math.max(10.5f, Math.min(12.5f, size));
        if (widthDp > 0f) {
            // "Calendar" = 8 bold chars; keep it inside tabW-6dp.
            float tabW = widthDp / 5f;
            float maxFit = (tabW - 6f) / (8f * 0.56f);
            size = Math.min(size, Math.max(9f, maxFit));
        }
        return size;
    }

    /**
     * Dock content height (dp) by label mode — adapts so icon +
     * capsule + capped label never clip, with breathing room the
     * v4 heights (72/68/60) didn't leave the pill.
     */
    public static int dockHeightDpV41(DockLabelMode mode) {
        if (mode == DockLabelMode.HIDDEN) return 64;
        if (mode == DockLabelMode.SMALL) return 74;
        return 76;
    }

    // ================= v4.3: capsule-to-label gap =================
    // the owner: dock label sat too close to the capsule. Root cause
    // was arithmetic, not taste: icon 26dp, capsule 34dp tall
    // centred on the icon, so the capsule extends 4dp BELOW the
    // icon's bottom edge — but the label's top margin was only
    // 3dp, i.e. the label actually overlapped the capsule by 1dp.
    // Fix: margin 9dp => a real 5dp capsule-to-label gap. Dock
    // heights are unchanged (76/74/64): the taller icon+gap+label
    // stack (~50dp) still centres with ~13dp top/bottom, and a
    // 4dp top pad on the nav row rebalances it so the capsule's
    // top gap matches the label's bottom gap (~11dp each) instead
    // of sitting bottom-heavy. Capsule anchoring is untouched:
    // it centres on the icon's measured centre, so icons stay
    // pixel-centred whatever the margin does to the stack.

    /** Icon-to-label top margin (dp); 0 when labels are hidden. */
    public static float dockIconLabelMarginDp(boolean labelsHidden) {
        return labelsHidden ? 0f : 9f;
    }

    /**
     * Visible gap (dp) between capsule bottom edge and label top:
     * margin minus how far the capsule extends below the icon.
     * Negative = overlap (the v4.2 -1dp bug).
     */
    public static float dockCapsuleLabelGapDp(float iconDp,
                                              float pillHeightDp,
                                              float iconLabelMarginDp) {
        return iconLabelMarginDp - (pillHeightDp - iconDp) / 2f;
    }

    /**
     * Top pad (dp) for the nav row when labels show: shifts the
     * centred stack down half the pad, balancing capsule-top vs
     * label-bottom breathing room inside the fixed dock height.
     * Hidden mode needs none (capsule already centres exactly).
     */
    public static float dockTopPadDp(boolean labelsHidden) {
        return labelsHidden ? 0f : 4f;
    }

    /**
     * Icon+gap+label stack height (dp) for fit checks: must stay
     * inside dockHeightDpV41 with breathing room at every mode,
     * label height estimated at the capped dockLabelSizeDp
     * (~1.25x line height).
     */
    public static float dockStackHeightDp(boolean labelsHidden,
                                          float labelSizeDp) {
        float icon = labelsHidden ? 30f : 26f;
        if (labelsHidden) return icon;
        return icon + dockIconLabelMarginDp(false)
                + Math.max(0f, labelSizeDp) * 1.25f;
    }

    /** Per-channel ARGB lerp (pure, for colour transitions). */
    public static int lerpColor(int from, int to, float t) {
        float k = Math.max(0f, Math.min(1f, t));
        int a = Math.round(((from >>> 24) & 0xFF)
                + (((to >>> 24) & 0xFF) - ((from >>> 24) & 0xFF)) * k);
        int r = Math.round(((from >>> 16) & 0xFF)
                + (((to >>> 16) & 0xFF) - ((from >>> 16) & 0xFF)) * k);
        int g = Math.round(((from >>> 8) & 0xFF)
                + (((to >>> 8) & 0xFF) - ((from >>> 8) & 0xFF)) * k);
        int b = Math.round((from & 0xFF)
                + ((to & 0xFF) - (from & 0xFF)) * k);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    // ================= v4.1: Year mini-months =================
    // Root cause of "12131415": the dp-sized numerals WERE applied
    // (10dp), but 3 columns at ~380dp left each day cell ~12dp
    // wide — a two-digit number at 10dp is ~11-12dp wide, so
    // neighbouring days touched with zero gap, weekday letters
    // (centred in the same 12dp) looked misaligned against the
    // overflowing digits, and the today background filled the
    // whole 12x17dp cell as a tall oval overlapping its neighbours.
    // v4 shrank the glyph but never re-checked the column count
    // against the resulting cell width. v4.1 decides columns from
    // measured width and sizes numerals to fit "31" with a gap.
    //
    // Geometry constants shared with CalendarScreen.buildYear:
    // page padding 20dp/side, card margin 4dp/side, card padding
    // 12dp/side. Keep these in sync.

    public static final float YEAR_PAGE_PAD_DP = 40f;
    public static final float YEAR_CARD_MARGIN_DP = 8f;
    public static final float YEAR_CARD_PAD_DP = 24f;
    /** Minimum day-cell width (dp) for a readable mini-month. */
    public static final float YEAR_MIN_CELL_DP = 18f;

    /** Day-cell width (dp) for a screen width and column count. */
    public static float yearCellDp(float widthDp, int columns) {
        if (widthDp <= 0f || columns <= 0) return 0f;
        float card = (widthDp - YEAR_PAGE_PAD_DP) / columns;
        return (card - YEAR_CARD_MARGIN_DP - YEAR_CARD_PAD_DP) / 7f;
    }

    /**
     * Mini-month columns for a screen width: 3 only when the
     * resulting day cell is at least YEAR_MIN_CELL_DP (needs
     * ~514dp — tablets/landscape), otherwise 2. At 360-400dp
     * phones this is always 2, giving ~18-21dp cells.
     */
    public static int yearColumns(float widthDp) {
        if (widthDp <= 0f) return 2;
        return yearCellDp(widthDp, 3) >= YEAR_MIN_CELL_DP ? 3 : 2;
    }

    /**
     * Numeral size (dp, font-scale independent) computed to fit
     * "31" inside the cell with a real gap: tabular digits are
     * ~0.56em each, so two digits = 1.12em; require 6dp of
     * inter-cell gap. Capped 10..13.5dp for hierarchy.
     */
    public static float yearNumeralDp(float cellDp) {
        if (cellDp <= 0f) return 10f;
        float fit = (cellDp - 6f) / 1.12f;
        return Math.max(10f, Math.min(13.5f, fit));
    }

    /** Weekday-letter size (dp): a step below the numerals. */
    public static float yearWeekdayDp(float numeralDp) {
        return Math.max(8.5f, numeralDp - 2.5f);
    }

    /** Day-row height (dp) for a numeral size. */
    public static float yearRowHeightDp(float numeralDp) {
        return Math.max(21f, numeralDp + 9f);
    }

    /**
     * Today-circle diameter (dp): strictly inside the cell and
     * the row, so it can never overlap neighbouring days.
     */
    public static float yearTodayCircleDp(float cellDp, float numeralDp) {
        float d = Math.min(cellDp - 3f, yearRowHeightDp(numeralDp) - 3f);
        return Math.max(14f, Math.min(d, numeralDp + 9f));
    }

    /** Width (dp) of a two-digit tabular numeral at a size. */
    public static float yearTwoDigitWidthDp(float numeralDp) {
        return 1.12f * numeralDp;
    }
}
