package com.ahmed.zenallinone;

/**
 * Pure height budgeting for the calculator screens (Orbit v4.1).
 *
 * Why this exists — the v4 Solve overlap (the owner, light theme,
 * fontScale ~1.3, ~360-400dp wide, 3-button nav): the old code
 * budgeted with fixed estimates that were all wrong in the same
 * direction at large font. availDp() reserved only 148dp for
 * status+nav+dock+page padding (real cost ~196dp), headerDp()
 * claimed 92dp while title+subtitle (still shown at fontScale 1.3)
 * + mode chips really take ~135dp, and the 7-row mini keypad had a
 * 40dp key floor, so header + 88dp middle + display + 336dp keypad
 * exceeded the viewport and the last key rows ran under the dock.
 * Worse, the middle column's natural height (~300dp: examples,
 * challenges, DEG row, hint, Solve/Graph, caption) was squeezed
 * into that ~88dp ScrollView inside a page whose ancestors disable
 * child clipping (Ui.page), so the overflow drew unclipped over the
 * translucent glass display/keypad — the ghosted overlap in the
 * screenshot. Nothing here may rely on clipping alone again: the
 * regions below are disjoint by construction and sum to at most
 * the available height whenever that is physically possible.
 *
 * Layout contract for every mode (Basic / Scientific / Solve /
 * Graph): a vertical stack of [header][scrollable upper][pinned
 * display (except Solve, where the equation card lives in the
 * upper region)][pinned keypad]. The upper region is the only
 * flexible part: it absorbs spare height and shrinks first, down
 * to a mode-specific minimum that still shows something useful.
 * Key height is fitted after reserving header + pinned display +
 * minimum upper, never below {@link #MIN_KEY_DP}; if even that
 * cannot fit (tiny window / split screen), {@code fits} is false
 * and the outer page scrolls — regions still never overlap and no
 * height is ever negative.
 *
 * All values are dp. No Android imports: JVM-testable.
 */
public final class CalcLayoutLogic {
    private CalcLayoutLogic() {}

    // Mode ids mirror CalcScreen's MODE_* constants.
    public static final int MODE_BASIC = 0;
    public static final int MODE_SCI = 1;
    public static final int MODE_SOLVE = 2;
    public static final int MODE_GRAPH = 3;

    /** Vertical margin around each key row (4dp top + 4dp bottom). */
    public static final int KEY_ROW_MARGIN_DP = 8;
    /** Absolute key-height floor; below this keys stop being tappable. */
    public static final int MIN_KEY_DP = 34;
    /** Upper region never grows past this; a spacer takes the rest. */
    public static final int MAX_UPPER_DP = 540;
    /** Graph card height bounds inside the Graph upper region. */
    public static final int MIN_GRAPH_DP = 132;
    public static final int MAX_GRAPH_DP = 320;

    /** Immutable result of {@link #plan(int, float, int)}. */
    public static final class Plan {
        public final int mode;
        public final int availDp;
        public final float fontScale;
        /** Title (+ subtitle when shown) + mode-chip row, incl. margins. */
        public final int headerDp;
        public final boolean showSubtitle;
        /** Pinned display-card height; 0 in Solve (card is in upper). */
        public final int displayDp;
        /** Typeset-editor height inside the display card. */
        public final int mathDp;
        public final int keyRows;
        public final int keyDp;
        /** Scientific function-row key height (<= keyDp); else = keyDp. */
        public final int funcKeyDp;
        /** Total pinned keypad height incl. row margins. */
        public final int keypadDp;
        /** Smallest useful upper-region height for this mode. */
        public final int upperMinDp;
        /** Upper-region height to lay out with (absorbs spare room). */
        public final int upperDp;
        /** Graph card height (Graph mode only, else 0). */
        public final int graphDp;
        /** header + upper + display + keypad. */
        public final int totalDp;
        /** True when totalDp <= availDp (no outer scrolling needed). */
        public final boolean fits;

        Plan(int mode, int availDp, float fontScale, int headerDp,
             boolean showSubtitle, int displayDp, int mathDp, int keyRows,
             int keyDp, int funcKeyDp, int keypadDp, int upperMinDp,
             int upperDp, int graphDp) {
            this.mode = mode;
            this.availDp = availDp;
            this.fontScale = fontScale;
            this.headerDp = headerDp;
            this.showSubtitle = showSubtitle;
            this.displayDp = displayDp;
            this.mathDp = mathDp;
            this.keyRows = keyRows;
            this.keyDp = keyDp;
            this.funcKeyDp = funcKeyDp;
            this.keypadDp = keypadDp;
            this.upperMinDp = upperMinDp;
            this.upperDp = upperDp;
            this.graphDp = graphDp;
            this.totalDp = headerDp + upperDp + displayDp + keypadDp;
            this.fits = totalDp <= availDp;
        }

        /** Top edge of each region; regions are [top, top+height). */
        public int headerTop() { return 0; }
        public int upperTop() { return headerDp; }
        public int displayTop() { return headerDp + upperDp; }
        public int keypadTop() { return headerDp + upperDp + displayDp; }
    }

    /** Sanitise a font scale the same way LayoutLogic does. */
    public static float saneFontScale(float fontScale) {
        if (Float.isNaN(fontScale) || Float.isInfinite(fontScale)
                || fontScale <= 0f) {
            return 1.0f;
        }
        return Math.min(fontScale, 2.5f);
    }

    public static boolean largeFont(float fontScale) {
        return saneFontScale(fontScale) > 1.12f;
    }

    /** Key rows per mode. Solve/Graph use a 6-column x 6-row pad. */
    public static int keyRows(int mode) {
        switch (mode) {
            case MODE_SCI: return 8;   // 3 function + 4 pad + =/Copy
            case MODE_BASIC: return 6; // 5 pad + =/Copy
            default: return 6;         // Solve / Graph mini pad
        }
    }

    /** Preferred (uncompressed) key height per mode. */
    public static int preferredKeyDp(int mode) {
        switch (mode) {
            case MODE_BASIC: return 54;
            case MODE_SCI: return 48;
            default: return 44;
        }
    }

    /**
     * Smallest upper region that is still useful: Solve must show
     * the equation card, Graph must show a usable plot, Basic/Sci
     * only need a history peek (it scrolls).
     */
    public static int upperMinDp(int mode) {
        switch (mode) {
            case MODE_SOLVE: return 148;
            case MODE_GRAPH: return 132;
            default: return 40;
        }
    }

    /**
     * Header height from the actual text metrics: title line +
     * optional subtitle + mode-chip row. The subtitle is dropped at
     * large font or on short screens — it was still shown at
     * fontScale 1.3 in v4 while the budget pretended it was free.
     */
    public static int headerDp(float fontScale, boolean showSubtitle) {
        float fs = saneFontScale(fontScale);
        int titleSp = largeFont(fs) ? 20 : 24;
        int title = (int) Math.ceil(titleSp * fs * 1.18f) + 2;
        int subtitle = showSubtitle
                ? (int) Math.ceil(13f * fs * 1.18f) + 8 : 0;
        int chips = Math.max(40, (int) Math.ceil(12.5f * fs) + 14) + 8;
        return title + subtitle + chips;
    }

    public static boolean showSubtitle(float fontScale, int availDp) {
        return saneFontScale(fontScale) <= 1.12f && availDp >= 700;
    }

    /** Typeset-editor height: shrinks a step at large font. */
    public static int mathDp(float fontScale) {
        return largeFont(fontScale) ? 52 : 58;
    }

    /**
     * Display-card height: top line + editor + preview/arrow row +
     * padding/margins, all font-scale aware (v4 used a flat
     * 128/152dp guess that large-font text outgrew).
     */
    public static int displayDp(float fontScale) {
        float fs = saneFontScale(fontScale);
        int topLine = (int) Math.ceil(13f * fs * 1.18f);
        int bottomRow = Math.max(42, (int) Math.ceil(13f * fs * 1.18f) + 16);
        int padAndMargins = largeFont(fs) ? 18 : 26;
        return topLine + mathDp(fs) + bottomRow + padAndMargins;
    }

    /**
     * Fit key height into {@code budgetDp} for {@code rows} rows:
     * the largest height up to {@code preferredDp} that fits, never
     * below {@link #MIN_KEY_DP} and never negative.
     */
    public static int fitKeyDp(int budgetDp, int rows, int preferredDp) {
        int r = Math.max(1, rows);
        int perRow = (int) Math.floor((double) budgetDp / r)
                - KEY_ROW_MARGIN_DP;
        return Math.max(MIN_KEY_DP, Math.min(preferredDp, perRow));
    }

    /**
     * One measured correction step: share {@code over} across the key rows,
     * never going below {@code min}. Any unit (CalcScreen passes px).
     */
    public static int shrinkKey(int key, int min, int rows, int over) {
        if (over <= 0 || key <= min) return key;
        int r = Math.max(1, rows);
        return Math.max(min, key - (over + r - 1) / r);
    }

    /** Total keypad height for a key height; Sci function rows shrink. */
    public static int keypadDp(int mode, int keyDp, int funcKeyDp) {
        if (mode == MODE_SCI) {
            return 3 * (funcKeyDp + KEY_ROW_MARGIN_DP)
                    + 5 * (keyDp + KEY_ROW_MARGIN_DP);
        }
        return keyRows(mode) * (keyDp + KEY_ROW_MARGIN_DP);
    }

    /**
     * Budget one calculator mode into {@code availDp} of content
     * height (root padding already removed by the caller).
     *
     * Order of sacrifice when height is short: subtitle first, then
     * upper region down to its minimum, then key height down to
     * the floor. The upper region gets every dp left over (capped),
     * so on tall screens it — not a gap above the keypad — grows.
     */
    public static Plan plan(int mode, float fontScale, int availDp) {
        int m = (mode < MODE_BASIC || mode > MODE_GRAPH) ? MODE_BASIC : mode;
        float fs = saneFontScale(fontScale);
        int avail = Math.max(0, availDp);

        boolean subtitle = showSubtitle(fs, avail);
        int header = headerDp(fs, subtitle);
        int display = (m == MODE_SOLVE) ? 0 : displayDp(fs);
        int upperMin = upperMinDp(m);
        int rows = keyRows(m);

        int keyBudget = avail - header - display - upperMin;
        int key = fitKeyDp(keyBudget, rows, preferredKeyDp(m));
        int funcKey = (m == MODE_SCI)
                ? Math.max(MIN_KEY_DP, key - 6) : key;
        int keypad = keypadDp(m, key, funcKey);

        int upper = avail - header - display - keypad;
        upper = Math.max(upperMin, Math.min(MAX_UPPER_DP, upper));

        int graph = 0;
        if (m == MODE_GRAPH) {
            // Plot fills the upper region first; toolbar/examples
            // scroll below it inside the same region.
            graph = Math.max(MIN_GRAPH_DP,
                    Math.min(MAX_GRAPH_DP, upper - 8));
        }
        return new Plan(m, avail, fs, header, subtitle, display,
                mathDp(fs), rows, key, funcKey, keypad, upperMin,
                upper, graph);
    }

    /**
     * Re-fit the upper region once the real viewport height is
     * known (the estimate at build time can be off by the nav/dock
     * heights): given the measured height of everything except the
     * upper region, return its height — clamped to
     * [upperMinDp, MAX_UPPER_DP], never negative.
     */
    public static int upperForViewport(int viewportDp, int othersDp,
                                       int upperMinDp) {
        int want = viewportDp - Math.max(0, othersDp);
        return Math.max(Math.max(0, upperMinDp),
                Math.min(MAX_UPPER_DP, want));
    }

    // ---- V4.4.6: plain-flow capped history (Basic/Scientific) ----
    // The nested budgeted history ScrollView overlapped on the owner's
    // device in v4, V4.4.5 (elevation/clipping fix) and again with
    // rows painting over display/keypad: clipping inside that
    // nested region could not be trusted. History is now plain
    // flow in root (like Solve/Graph): only the rows that fit the
    // plan's upper budget are laid out, the rest behind a
    // Show-all toggle that expands in flow (outer page scrolls).
    // Sequential wrap_content children cannot overlap, period.

    /** History is capped at 10 entries when saved. */
    public static final int HISTORY_MAX = 10;

    /**
     * V4.4.8: the history header stacks ALWAYS — label on its
     * own line, Show-all + Clear chips on a wrapping row below.
     * V4.4.7 gated this on large font (>=1.15), but the owner's
     * device sits below that gate and the wide chips still
     * crushed the label in one row ("Nothing changed?"). Kept
     * as a method so callers/tests pin the invariant in one
     * place; fontScale no longer decides.
     */
    public static boolean historyHeaderStacked(float fontScale) {
        return true;
    }

    /**
     * Real pinned history-header height for the row budget.
     * Always stacked (V4.4.8, every font scale): section label
     * line (12sp + 6 top + 4 bottom margins as set in
     * CalcScreen) + chips row (chip min height max(40, 34*fs),
     * Clear pill, + 6 bottom margin). Normal font therefore
     * budgets taller than the old flat 52dp one-row header and
     * may show one fewer history row by default — honest
     * spacing over a cramped row.
     */
    public static int historyHeaderDp(float fontScale) {
        float fs = saneFontScale(fontScale);
        int labelLine = (int) Math.ceil(12f * fs * 1.25f);
        int chip = Math.round(Math.max(40f, 34f * fs));
        int clear = Math.max(40,
                16 + Math.max(20, (int) Math.ceil(14f * fs * 1.25f)));
        int chipsRow = Math.max(chip, clear);
        return labelLine + 6 + 4 + chipsRow + 6;
    }

    /** One history row: 15sp text + 8+8 padding + 6 margin. */
    public static int historyRowDp(float fontScale) {
        float fs = saneFontScale(fontScale);
        return (int) Math.ceil(15f * fs * 1.25f) + 22;
    }

    /**
     * Rows laid out by default so header + rows fit the plan's
     * upper budget (display/keypad stay pinned above the dock).
     * At least 1 (latest entry always visible; on a very short
     * screen the outer page scrolls a little — still disjoint),
     * at most HISTORY_MAX.
     */
    public static int historyVisibleRows(int upperDp, float fontScale) {
        int budget = upperDp - historyHeaderDp(fontScale);
        int rows = budget / Math.max(1, historyRowDp(fontScale));
        return Math.max(1, Math.min(HISTORY_MAX, rows));
    }

    // ---- v4.1.1: Solve/Graph flow layout (no height budgeting) ----
    // the owner's device still showed Solve overlapping after v4.1 and
    // Graph squeezed to a ~120dp plot: the nested budgeted upper
    // ScrollView + weight spacer + pinned keypad inside the outer
    // page ScrollView was the fragile structure. Solve/Graph are now
    // plain vertical flow in the outer scroll (wrap_content heights,
    // keypad in flow), so overlap is structurally impossible and no
    // budget estimate can be wrong. The two helpers below are the
    // only sizing decisions left, both pure and clamped.

    /** Inline graph plot height: near-square, never tiny, never huge. */
    public static int graphPlotDp(int widthDp) {
        int want = Math.max(0, widthDp) - 48; // page + card padding
        return Math.max(240, Math.min(340, want));
    }

    /**
     * Typeset-editor measured height from its content (ascent+descent
     * in dp): at least the single-line height, capped so a deeply
     * nested fraction shrinks in draw instead of pushing the layout.
     */
    public static int mathHeightDp(float contentDp) {
        if (Float.isNaN(contentDp) || contentDp <= 0f) return 52;
        return Math.max(52, Math.min(96, (int) Math.ceil(contentDp) + 16));
    }

    /**
     * Horizontal scroll offset that reveals the selected mode chip
     * fully while leaving a {@code peekDp} sliver of the next chip
     * visible as a scroll affordance (with the fading edge, this
     * replaces v4's hard cut through "Graph"). Never scrolls past
     * the content end or before the start.
     */
    public static int chipScrollOffset(int selectedLeftDp,
                                       int selectedRightDp,
                                       int viewportDp, int contentDp,
                                       int peekDp) {
        int maxScroll = Math.max(0, contentDp - Math.max(0, viewportDp));
        if (maxScroll == 0) return 0;
        int want = selectedRightDp + Math.max(0, peekDp)
                - Math.max(0, viewportDp);
        want = Math.min(want, Math.max(0, selectedLeftDp - 8));
        return Math.max(0, Math.min(maxScroll, want));
    }
}
