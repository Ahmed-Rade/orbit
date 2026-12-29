package com.ahmed.zenallinone;

/**
 * Orbit v4.1 widget background style: Opaque / Translucent / Glass.
 *
 * Pure (no Android types) so tests/WidgetV41Test.java can exercise it on
 * a plain JVM. This class is the single spec for the style mapping:
 *
 *  - Persisted key values ("opaque" / "translucent" / "glass") stored by
 *    Widgets via Store under "widget_bg_style"; default GLASS, which is
 *    the look widgets shipped with in v4 (now a touch more transparent,
 *    with a gradient + border + top highlight instead of a flat fill).
 *  - Drawable resource names per style/part. Widgets maps these to R ids
 *    with a switch (RemoteViews.setInt "setBackgroundResource"); the XML
 *    drawables read their colors from res/values(-night)/widget_colors.xml
 *    so the launcher host flips light/dark with the SYSTEM night mode.
 *  - The exact ARGB values those XML colors must mirror, so the in-app
 *    live preview (Widgets.buildWidgetStyleCard) paints with the same
 *    numbers the home-screen widget will use, and tests can verify text
 *    contrast composited over worst-case (black / white) wallpapers.
 *
 * Alpha ladder (fill): Opaque 100% > Translucent flat 60% > Glass
 * diagonal gradient 60% -> 15% (average ~38%). V4.4.10 liquid glass
 * (the owner: Translucent and Glass looked similar; make Glass glassier,
 * like Honor's liquid glass): the Glass shell got much clearer so the
 * wallpaper bleeds through, a specular rim band (bright top-left
 * fading to bottom-right, like light catching a rounded glass edge)
 * and inner sheen/glow carry the glass read, and row/panel fills got
 * denser (70% / 45%) so text keeps worst-case contrast over any
 * wallpaper. V4.4.11 restraint redo: on the owner's dark wallpaper the
 * V4.4.10 white layers (sheen 30% + bloom 35% + glow 20%) stacked
 * into a milky frosted slab — nothing like Honor's clear liquid
 * glass. Now the shell is a clear dark tint (60% -> 15%), the rim
 * is a thin 1dp soft edge, sheen is a whisper (8% dark / 12% light
 * over 18dp), glow near-invisible (5% / 8% over 16dp), bloom
 * deleted. Total white-layer alpha budget is pinned by tests.
 * The dock only borrows Glass RGB (it overrides alpha),
 * so the clearer shell cannot move the praised dock.
 *
 * v4.3.2 transparency equality (the owner: Today looked less transparent
 * than Notes/Tasks): the ROOT card was already identical on all three
 * widgets — same PART_BG drawable per style, every size bucket. The
 * difference was interior coverage. Notes/Tasks rows are discrete
 * PART_ROW panels separated by bare-card gaps, under a bare header,
 * often over bare card below the last row. Today's quote box + next
 * line are two PART_ROW panels covering most of the card, sitting in
 * the densest (top) part of the Glass gradient, so almost none of the
 * bare card showed: Glass composite alpha over the quote panel was
 * ~90% at the top / ~81% average vs 78% / 57% for bare card. Fix:
 * Today panels get their own much lighter PART_PANEL fill (Glass 25%,
 * Translucent 15%, Opaque = the row tint, since a solid card is 100%
 * either way), bringing the Glass panel composite to ~84% top / ~68%
 * average / ~52% bottom — close to bare card, still a visible panel,
 * quote text still >= 4.5:1 worst-case through the upper two-thirds
 * of the card. The shared Glass card/row/pill spec is UNCHANGED, so
 * the in-app dock (which reads gradientStart/EndArgb etc. for
 * STYLE_GLASS) is unaffected. Panel alpha does not vary by size
 * bucket, matching the root.
 */
public final class WidgetStyleLogic {
    private WidgetStyleLogic() {}

    public static final int STYLE_OPAQUE = 0;
    public static final int STYLE_TRANSLUCENT = 1;
    public static final int STYLE_GLASS = 2;
    public static final int DEFAULT_STYLE = STYLE_GLASS;
    public static final int STYLE_COUNT = 3;

    /** Drawable parts a style restyles: card background, row, pill,
     *  and (v4.3.2) the Today quote/next panel. */
    public static final int PART_BG = 0;
    public static final int PART_ROW = 1;
    public static final int PART_PILL = 2;
    public static final int PART_PANEL = 3;

    /** Clamp any stored/foreign value to a real style (default Glass). */
    public static int normalize(int style) {
        return (style == STYLE_OPAQUE || style == STYLE_TRANSLUCENT
                || style == STYLE_GLASS) ? style : DEFAULT_STYLE;
    }

    /** Persisted key for a style; normalize() first, never null. */
    public static String keyFor(int style) {
        switch (normalize(style)) {
            case STYLE_OPAQUE: return "opaque";
            case STYLE_TRANSLUCENT: return "translucent";
            default: return "glass";
        }
    }

    /** Style for a persisted key; null/unknown/corrupt -> default Glass. */
    public static int fromKey(String key) {
        if (key == null) return DEFAULT_STYLE;
        switch (key.trim().toLowerCase(java.util.Locale.ENGLISH)) {
            case "opaque": return STYLE_OPAQUE;
            case "translucent": return STYLE_TRANSLUCENT;
            case "glass": return STYLE_GLASS;
            default: return DEFAULT_STYLE;
        }
    }

    public static String labelFor(int style) {
        switch (normalize(style)) {
            case STYLE_OPAQUE: return "Opaque";
            case STYLE_TRANSLUCENT: return "Translucent";
            default: return "Glass";
        }
    }

    /** One-line explanation shown under the selector in Tools. */
    public static String descriptionFor(int style) {
        switch (normalize(style)) {
            case STYLE_OPAQUE:
                return "Solid card — maximum contrast, wallpaper fully hidden.";
            case STYLE_TRANSLUCENT:
                return "Flat 60% fill — your wallpaper tints the whole widget.";
            default:
                return "Liquid glass — clear tinted shell, soft rim light; "
                        + "your wallpaper shows through.";
        }
    }

    /**
     * Drawable resource name for a style/part. The unsuffixed names are
     * the Glass (default) drawables the layouts reference directly, so a
     * widget's first inflate — before any RemoteViews update — already
     * matches the default style.
     */
    public static String drawableName(int style, int part) {
        String base;
        switch (part) {
            case PART_ROW: base = "widget_row_bg"; break;
            case PART_PILL: base = "widget_pill"; break;
            case PART_PANEL: base = "widget_panel"; break;
            default: base = "widget_bg"; break;
        }
        switch (normalize(style)) {
            case STYLE_OPAQUE: return base + "_opaque";
            case STYLE_TRANSLUCENT: return base + "_translucent";
            default: return base;
        }
    }

    // ---- Fill alphas (0-255), the ladder tests pin down ----

    /** Card fill alpha at the top edge (gradient start for Glass). */
    public static int fillAlphaTop(int style) {
        switch (normalize(style)) {
            case STYLE_OPAQUE: return 0xFF;
            case STYLE_TRANSLUCENT: return 0x99;   // 60%
            default: return 0x99;                  // Glass 60% top (header contrast)
        }
    }

    /** Card fill alpha at the bottom edge (gradient end for Glass). */
    public static int fillAlphaBottom(int style) {
        switch (normalize(style)) {
            case STYLE_OPAQUE: return 0xFF;
            case STYLE_TRANSLUCENT: return 0x99;   // 60%
            default: return 0x26;                  // Glass 15% (V4.4.11)
        }
    }

    /** Mean card fill alpha; ordering: Opaque > Translucent > Glass. */
    public static int fillAlphaAverage(int style) {
        return (fillAlphaTop(style) + fillAlphaBottom(style)) / 2;
    }

    // ---- ARGB spec (mirrored by res/values[-night]/widget_colors.xml) ----

    /** Card fill RGB base: white in light mode, deep navy in dark. */
    private static int fillRgb(boolean dark) {
        return dark ? 0x141D2E : 0xFFFFFF;
    }

    /** Gradient start (top) card fill; flat styles repeat it at the end. */
    public static int gradientStartArgb(int style, boolean dark) {
        return (fillAlphaTop(style) << 24) | fillRgb(dark);
    }

    /** Gradient end (bottom) card fill. */
    public static int gradientEndArgb(int style, boolean dark) {
        return (fillAlphaBottom(style) << 24) | fillRgb(dark);
    }

    /** Row fill: denser as the card gets clearer (text sits on rows). */
    public static int rowArgb(int style, boolean dark) {
        switch (normalize(style)) {
            case STYLE_OPAQUE:
                return dark ? 0x14FFFFFF : 0x0D14201D;
            case STYLE_TRANSLUCENT:
                return dark ? 0x59141D2E : 0x59FFFFFF;
            default:
                return dark ? 0xB3141D2E : 0xB3FFFFFF;   // Glass 70%
        }
    }

    /**
     * Today quote/next panel fill (v4.3.2, PART_PANEL): deliberately
     * far lighter than the row fill. The panels cover most of the
     * Today card, so at row density (Glass 55%) they composited with
     * the card gradient to ~81% average alpha and Today read as the
     * opaque one next to Notes/Tasks, whose rows leave bare card
     * showing. Glass 25% / Translucent 15% keeps a visible panel and
     * quote contrast while the composite (~68% / ~66% average) sits
     * near the bare-card level. Opaque reuses the row tint: the card
     * is solid, so panel alpha cannot change transparency there.
     * Same RGB base as the card fill, like the row fill.
     */
    public static int panelArgb(int style, boolean dark) {
        switch (normalize(style)) {
            case STYLE_OPAQUE:
                return rowArgb(style, dark);
            case STYLE_TRANSLUCENT:
                return 0x26000000 | fillRgb(dark);   // 15%
            default:
                return 0x7A000000 | fillRgb(dark);   // Glass 48% (V4.4.11: shell clearer, panel carries contrast)
        }
    }

    /** Panel fill alpha (0-255) for a style; light/dark share it. */
    public static int panelAlpha(int style) {
        return (panelArgb(style, false) >>> 24) & 0xFF;
    }

    /** Row fill alpha (0-255) for a style; light/dark share it. */
    public static int rowAlpha(int style) {
        return (rowArgb(style, false) >>> 24) & 0xFF;
    }

    /**
     * Effective alpha (0-255) of a fill of alpha {@code over} painted
     * on a fill of alpha {@code under}: 1-(1-a)(1-b). Lets tests pin
     * the composited transparency a panel/row actually shows.
     */
    public static int compositeAlpha(int over, int under) {
        int a = Math.max(0, Math.min(255, over));
        int b = Math.max(0, Math.min(255, under));
        return 255 - ((255 - a) * (255 - b) + 127) / 255;
    }

    /** Pill ("+ New" etc.) fill: accent tint, denser for clearer styles. */
    public static int pillArgb(int style, boolean dark) {
        switch (normalize(style)) {
            case STYLE_OPAQUE:
                return dark ? 0x262DD4BF : 0x1A0F766E;
            case STYLE_TRANSLUCENT:
                // Pale teal (light) / deep teal (dark) so the accent
                // pill text keeps contrast over any wallpaper.
                return dark ? 0x990E2E2A : 0x99D7EDE9;
            default:
                return dark ? 0xB30E2E2A : 0xB3D7EDE9;
        }
    }

    /**
     * Card border hairline, uniform on all four edges. V4.4.9:
     * softened (dark 40% -> 30% white, light 25% -> 20% ink) —
     * the owner's screenshot showed the Glass top edge reading as a
     * thick white line where the old border stacked with the old
     * solid top-highlight line; the border alone was also brighter
     * than the in-app glass stroke (20%).
     */
    public static int strokeArgb(int style, boolean dark) {
        if (normalize(style) == STYLE_OPAQUE) {
            return dark ? 0x34FFFFFF : 0x2614201D;
        }
        return dark ? 0x4DFFFFFF : 0x3314201D;
    }

    /**
     * Top sheen start color (Glass only; 0 = none): a soft white
     * wash at the top edge (8% dark / 12% light, V4.4.11 — a whisper;
     * V4.4.10's 30%/50% stacked with bloom into milk)
     * fading to transparent over
     * {@link #SHEEN_HEIGHT_DP}, replacing the pre-V4.4.9 solid 1dp
     * highlight line (50% white dark / 80% light) that stacked on
     * the 1dp border into a ~2dp bright band — the owner: "thick white
     * line on top". Mirrored by @color/widget_glass_highlight in
     * res/values[-night]/widget_colors.xml.
     */
    public static int sheenArgb(int style, boolean dark) {
        if (normalize(style) != STYLE_GLASS) return 0;
        return dark ? 0x14FFFFFF : 0x1FFFFFFF;
    }

    /** Height (dp) over which the top sheen fades to transparent. */
    public static final int SHEEN_HEIGHT_DP = 18;

    /**
     * Liquid-glass specular rim (V4.4.10, Glass only; 0 = none):
     * a RIM_WIDTH_DP band around the card edge painted as a diagonal
     * gradient — bright at the top-left, fading through a soft
     * midtone to a faint bottom-right — so the edge reads as light
     * refracting through rounded glass, continuous around the
     * corners. Deliberately NOT the pre-V4.4.9 hard white top line:
     * the brightness is spread around the whole perimeter and fades
     * diagonally instead of stacking on one edge. Mirrored by
     * @color/widget_glass_rim_* in res/values[-night]/widget_colors.xml
     * and layered in res/drawable/widget_bg.xml (rim shape under the
     * inset fill shape). Light mode ends in soft ink so the
     * bottom-right edge still defines against a pale wallpaper.
     */
    public static int rimStartArgb(int style, boolean dark) {
        if (normalize(style) != STYLE_GLASS) return 0;
        return dark ? 0x8CFFFFFF : 0xB3FFFFFF;
    }

    public static int rimCenterArgb(int style, boolean dark) {
        if (normalize(style) != STYLE_GLASS) return 0;
        return dark ? 0x2EFFFFFF : 0x40FFFFFF;
    }

    public static int rimEndArgb(int style, boolean dark) {
        if (normalize(style) != STYLE_GLASS) return 0;
        return dark ? 0x14FFFFFF : 0x2614201D;
    }

    /** Width (dp) of the specular rim band left visible by the fill. */
    public static final int RIM_WIDTH_DP = 1;

    /**
     * Bottom inner glow (V4.4.10, Glass only; 0 = none): a soft
     * white wash rising from the bottom edge, the reflection a
     * liquid-glass surface throws back at its lower rim. Fades to
     * transparent over GLOW_HEIGHT_DP. Mirrored by
     * @color/widget_glass_glow.
     */
    public static int glowArgb(int style, boolean dark) {
        if (normalize(style) != STYLE_GLASS) return 0;
        return dark ? 0x0DFFFFFF : 0x14FFFFFF;
    }

    /** Height (dp) over which the bottom glow fades to transparent. */
    public static final int GLOW_HEIGHT_DP = 16;

    // Specular bloom: deleted in V4.4.11. The V4.4.10 radial white
    // bloom (35% dark / 60% light) was the biggest single contributor
    // to the milky slab on the owner's dark wallpaper. Rim + whisper
    // sheen carry the liquid read now.

    /**
     * Dock top-hairline/sheen spec (MainActivity reads this for the
     * praised in-app dock glass). Deliberately NOT the widget sheen:
     * V4.4.9 softened the widget top edge without touching the dock.
     */
    public static int highlightArgb(int style, boolean dark) {
        if (normalize(style) != STYLE_GLASS) return 0;
        return dark ? 0x80FFFFFF : 0xCCFFFFFF;
    }

    // Widget text palette (same values as widget_colors.xml text entries).
    public static int textArgb(boolean dark) {
        return dark ? 0xFFF4F7FA : 0xFF14201D;
    }

    public static int mutedArgb(boolean dark) {
        return dark ? 0xFFA7B4C4 : 0xFF43554F;
    }

    public static int accentArgb(boolean dark) {
        // Deeper (light) / brighter (dark) than the in-app teal: header
        // and pill text sit on the card fill itself, which under
        // Translucent/Glass can composite to mid-grey over an opposite
        // wallpaper — the app teal only reached ~1.9:1 there.
        return dark ? 0xFF5EEAD4 : 0xFF0B4F47;
    }

    // ---- v4.3 free-resize size buckets ----
    //
    // Widgets are freely resizable (provider min 110dp, max 560dp).
    // Widgets reads the placed size from AppWidgetManager options
    // (OPTION_APPWIDGET_MIN_WIDTH / MIN_HEIGHT, refined by the API 31+
    // OPTION_APPWIDGET_SIZES list when present) and maps it to one of
    // three buckets; every visual difference between buckets is decided
    // here so it is JVM-testable:
    //  - COMPACT: narrow (<180dp) or short (<150dp) — top item(s) only,
    //    no snippet/due secondary line, tighter padding/type. The add
    //    pill never disappears (v4.3.1): when narrow it shrinks to an
    //    icon-only "+" with a full-size touch target instead of hiding
    //    (the owner resized to the smallest size and lost the + button).
    //    The header gains a count ("NOTES · 12") since rows are scarce,
    //    except when narrow, where the count yields so the title fits
    //    beside the "+" without ellipsizing.
    //  - MEDIUM: the v4/v4.1 look, unchanged.
    //  - LARGE: wide (>=320dp) and tall (>=300dp) — more rows (up to
    //    MAX_ROWS), bigger type and padding.
    // Unknown size (either dimension <= 0, e.g. options unavailable)
    // is MEDIUM, so a widget never renders compact by accident.

    public static final int BUCKET_COMPACT = 0;
    public static final int BUCKET_MEDIUM = 1;
    public static final int BUCKET_LARGE = 2;

    /** Fixed RemoteViews rows in the Notes/Tasks layouts. */
    public static final int MAX_ROWS = 8;
    /** Rows shown when the height is unknown (the medium default). */
    public static final int MEDIUM_ROWS = 5;

    public static int normalizeBucket(int bucket) {
        return (bucket == BUCKET_COMPACT || bucket == BUCKET_LARGE)
                ? bucket : BUCKET_MEDIUM;
    }

    /** Size bucket for a placed widget of widthDp x heightDp. */
    public static int bucketFor(int widthDp, int heightDp) {
        if (widthDp <= 0 || heightDp <= 0) return BUCKET_MEDIUM;
        if (widthDp < 180 || heightDp < 150) return BUCKET_COMPACT;
        if (widthDp >= 320 && heightDp >= 300) return BUCKET_LARGE;
        return BUCKET_MEDIUM;
    }

    /**
     * Rows that fit a widget of this height. Thresholds up to 300dp are
     * the shipped v4 ones (proven on device); taller widgets keep
     * gaining rows up to MAX_ROWS instead of stopping at five.
     * Unknown height = MEDIUM_ROWS, not MAX_ROWS: never overflow a
     * widget whose size we could not read.
     */
    public static int rowsForHeight(int heightDp) {
        if (heightDp <= 0) return MEDIUM_ROWS;
        if (heightDp < 110) return 1;
        if (heightDp < 130) return 2;
        if (heightDp < 175) return 3;
        if (heightDp < 220) return 4;
        if (heightDp < 340) return 5;
        if (heightDp < 400) return 6;
        if (heightDp < 460) return 7;
        return MAX_ROWS;
    }

    /** Snippet / due-date secondary line: hidden when compact. */
    public static boolean showSecondary(int bucket) {
        return normalizeBucket(bucket) != BUCKET_COMPACT;
    }

    /**
     * Full labelled "+ New" / "+ Add" pill fits only when wide enough
     * to share the header row with the title. Unknown width keeps it
     * (medium). Narrow does NOT hide the add button (v4.3.1) — see
     * {@link #addButtonIconOnly}; this only decides label vs icon.
     * (Today's two labelled pills still key off this: at narrow/short
     * sizes they yield entirely, root tap opens Today.)
     */
    public static boolean showPill(int widthDp) {
        return widthDp <= 0 || widthDp >= 180;
    }

    // ---- v4.3.1 compact add button (Notes/Tasks header) ----
    //
    // Root cause of the disappearing +: buildNotes/buildTasks set the
    // pill GONE whenever showPill(width) was false, i.e. at every width
    // under 180dp — including the smallest placement. The add action
    // is the one affordance that must survive shrinking, so visibility
    // is now unconditional and only the label adapts.

    /** Min touch target (dp) for the header add button, any bucket. */
    public static final int ADD_BUTTON_MIN_WIDTH_DP = 44;
    public static final int ADD_BUTTON_MIN_HEIGHT_DP = 40;

    /**
     * Notes/Tasks add button is visible at every placed size —
     * provider minimum (110x110), unknown size, and everything between.
     * Kept as a named decision so tests pin the invariant and no future
     * density pass re-hides it by accident.
     */
    public static boolean showAddButton(int widthDp, int heightDp) {
        return true;
    }

    /** Narrow header: icon-only "+" instead of the full "+ New" label. */
    public static boolean addButtonIconOnly(int widthDp) {
        return !showPill(widthDp);
    }

    /** Add button text for this width: "+" when narrow, else full. */
    public static String addButtonLabel(String fullLabel, int widthDp) {
        if (addButtonIconOnly(widthDp)) return "+";
        return fullLabel == null ? "+" : fullLabel;
    }

    /** Add button text size (sp): the lone "+" renders larger. */
    public static float addButtonTextSp(int widthDp) {
        return addButtonIconOnly(widthDp) ? 20f : 13f;
    }

    /** Today widget's "next" line: needs a little vertical room. */
    public static boolean showNextLine(int heightDp) {
        return heightDp <= 0 || heightDp >= 150;
    }

    /**
     * Today quote author line: hidden when short (v4.3.1 sanity). At
     * the 110dp minimum height, date + 2-line quote + author overflowed
     * the card and the author clipped; date + quote alone fit. Unknown
     * height keeps it (medium).
     */
    public static boolean showQuoteAuthor(int heightDp) {
        return heightDp <= 0 || heightDp >= 140;
    }

    /** Root padding (dp) for Notes/Tasks; Today adds 2dp on top. */
    public static int rootPaddingDp(int bucket) {
        switch (normalizeBucket(bucket)) {
            case BUCKET_COMPACT: return 10;
            case BUCKET_LARGE: return 20;
            default: return 14;
        }
    }

    /** Row title / empty-state text size (sp). Medium = shipped 15sp. */
    public static float titleTextSp(int bucket) {
        switch (normalizeBucket(bucket)) {
            case BUCKET_COMPACT: return 14f;
            case BUCKET_LARGE: return 17f;
            default: return 15f;
        }
    }

    /** Snippet / due text size (sp). Medium = shipped ~12.5sp. */
    public static float secondaryTextSp(int bucket) {
        switch (normalizeBucket(bucket)) {
            case BUCKET_COMPACT: return 12f;
            case BUCKET_LARGE: return 13.5f;
            default: return 12.5f;
        }
    }

    /** Header ("NOTES") / date text size (sp). Medium = shipped 13sp. */
    public static float headerTextSp(int bucket) {
        switch (normalizeBucket(bucket)) {
            case BUCKET_COMPACT: return 12f;
            case BUCKET_LARGE: return 14f;
            default: return 13f;
        }
    }

    /** Tasks checkbox glyph size (sp); stays a fat tap target. */
    public static float checkTextSp(int bucket) {
        switch (normalizeBucket(bucket)) {
            case BUCKET_COMPACT: return 18f;
            case BUCKET_LARGE: return 22f;
            default: return 20f;
        }
    }

    /** Today quote text size (sp). Medium = shipped 16sp. */
    public static float quoteTextSp(int bucket) {
        switch (normalizeBucket(bucket)) {
            case BUCKET_COMPACT: return 14f;
            case BUCKET_LARGE: return 19f;
            default: return 16f;
        }
    }

    /** Today quote line cap: compact shows a taste, large shows it all. */
    public static int quoteMaxLines(int bucket) {
        switch (normalizeBucket(bucket)) {
            case BUCKET_COMPACT: return 2;
            case BUCKET_LARGE: return 7;
            default: return 4;
        }
    }

    /**
     * Header label: compact widgets trade rows for a count, so the
     * header carries it ("NOTES · 12"); other buckets keep the plain
     * shipped label. Count <= 0 never appends.
     */
    public static String headerLabel(String base, int count, int bucket) {
        if (base == null) base = "";
        if (normalizeBucket(bucket) == BUCKET_COMPACT && count > 0) {
            return base + " · " + count;
        }
        return base;
    }

    /**
     * Width-aware header label (v4.3.1): a narrow header now shares its
     * row with the icon-only "+" (44dp touch target), so the compact
     * count is dropped there — "NOTES" fits beside the button at the
     * 110dp minimum width, "NOTES · 12" ellipsized. Short-but-wide
     * compact widgets keep the count.
     */
    public static String headerLabel(String base, int count, int bucket,
                                     int widthDp) {
        if (addButtonIconOnly(widthDp)) return base == null ? "" : base;
        return headerLabel(base, count, bucket);
    }

    /**
     * Alpha-composite fg over an opaque bg, returning an opaque ARGB.
     * Lets tests/preview reason about "this fill over that wallpaper".
     */
    public static int compositeOver(int fgArgb, int bgArgb) {
        int a = (fgArgb >>> 24) & 0xFF;
        if (a == 0xFF) return 0xFF000000 | (fgArgb & 0xFFFFFF);
        if (a == 0) return 0xFF000000 | (bgArgb & 0xFFFFFF);
        int r = blend((fgArgb >> 16) & 0xFF, (bgArgb >> 16) & 0xFF, a);
        int g = blend((fgArgb >> 8) & 0xFF, (bgArgb >> 8) & 0xFF, a);
        int b = blend(fgArgb & 0xFF, bgArgb & 0xFF, a);
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    private static int blend(int fg, int bg, int alpha) {
        return (fg * alpha + bg * (255 - alpha) + 127) / 255;
    }
}
