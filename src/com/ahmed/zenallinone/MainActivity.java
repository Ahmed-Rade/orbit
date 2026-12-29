package com.ahmed.zenallinone;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Looper;
import android.os.Handler;
import android.view.DisplayCutout;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.util.TypedValue;
import android.view.Choreographer;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Single-activity shell (Orbit v3): layered glass bottom nav with sliding
 * pill, directional tab transitions, finger-following swipe between main
 * tabs, and light/dark/follow-phone theme wiring.
 *
 * Tab-swipe rules (decision math in TabSwipeLogic, JVM-tested):
 *  - Only on main tab root screens (backTab == null); sub-screens never swipe.
 *  - Notes, Calendar and Tasks are sub-screens of Tools, so they never
 *    tab-swipe: the calendar keeps its whole width for month swipes.
 *  - A horizontal drag on the bottom dock itself also switches tabs
 *    (tab roots only, where the dock shows); taps still select normally.
 *  - Widget deep links arrive as intent extras ("tab", "note_id",
 *    "action") handled in onCreate/onNewIntent — see handleDeepLink.
 *  - Disabled when the touch starts on an EditText, GraphView,
 *    HorizontalScrollView, SeekBar/slider, or any view (or ancestor) tagged
 *    "no-tab-swipe" — hit-tested at touch-down.
 *  - Direction lock after touch slop: vertical-dominant movement locks to
 *    scrolling and the swipe never intercepts that gesture.
 *  - Commit past 25% of width or on a fling; otherwise spring back.
 *    First/last tab rubber-bands, never wraps. Multi-touch cancels cleanly.
 */
public class MainActivity extends Activity implements ToolsScreens.DocumentHost {

    public interface ScreenBuilder {
        /** Build into root; return cleanup runnable (stop handlers) or null. */
        Runnable build(MainActivity a, LinearLayout root);
    }

    public interface PermCallback {
        void onResult(boolean allGranted);
    }

    /** Result of {@link #pickAudio(UriCallback)}; null Uri means cancelled. */
    public interface UriCallback {
        void onUri(Uri uri);
    }

    public Store store;

    // V4.3.2: shell is a FrameLayout so the dock OVERLAYS the
    // content (frosted glass over scrolling data, the owner's ask)
    // instead of sitting below it in a column showing only the
    // shell gradient. Content is full-height; every page root
    // gets dockInsetPx of extra bottom padding (applyDockInset)
    // so last items scroll clear above the dock on all tabs.
    private FrameLayout shell;
    private BackButtonOverlay backOverlay;
    private SwipeFrameLayout content;
    private DockFrameLayout navWrap;
    private int dockLabelMode = TabSwipeLogic.DOCK_LABEL_FULL;
    private float lastFontScale = 1f;
    private LinearLayout navBar;
    private View navPill;
    private View navHairline;
    private View navSheen;
    private View navShadow;
    private final View[] navIcons = new View[TABS.length];
    private final TextView[] navLabels = new TextView[TABS.length];
    private String tab = "today";
    private String backTab = null;
    private ScreenBuilder currentBuilder;
    private View currentPage;
    private Runnable cleanup;
    private int navBottomInset = 0;
    /** Safe-area insets last applied to content (px). */
    private int insetTop, insetLeft, insetRight;
    /** Full-screen background requested by the screen being built. */
    private android.graphics.drawable.Drawable pageSky;
    /** Tab a sub-screen was opened from, and how far it was scrolled. */
    private String returnTab;
    private int returnScrollY;
    /** Dock height + nav-bar inset (px): page bottom inset. */
    private int dockInsetPx = 0;
    /** True while the dock is hidden (or animating out) for a sub-screen. */
    private boolean dockHidden;
    /** Page root -> its own bottom padding before dock inset. */
    private final java.util.WeakHashMap<View, Integer>
            pageBaseBottomPad = new java.util.WeakHashMap<>();

    /** Effective darkness from the last Theme.apply(); drives glass + bars. */
    private boolean isDark = true;
    private int lastNightMode;
    /** Bumped by every render(); kept as a generation guard for deferred work. */
    private int renderGen = 0;
    /** Previous page kept under the entering one until it settles (no blank frame). */
    private View fadingOutPage;
    private boolean commitInProgress = false;
    /**
     * Capsule position in tab units (2.0 = centred on tab 2; NaN
     * until first layout). v4.1: fixed-size capsule behind the
     * icon only — the v4 label-sized pill ballooned into a
     * stretched oval around "Calendar". Geometry in LayoutLogic.
     */
    private float pillPosTabs = Float.NaN;
    // v4.1.2 retargetable spring (replaces fixed-duration animator
    // that restarted from zero velocity on every tap and felt
    // stuck): velocity carries across retargets, Choreographer
    // drives it vsync-aligned. Math in LayoutLogic.dockSpringStep.
    private float pillVelTabs = 0f;
    private float pillTargetTabs = Float.NaN;
    private boolean pillSpringRunning = false;
    private long pillLastFrameNanos = 0L;
    // Capsule settle speed: MainActivity-side time scale on the
    // LayoutLogic spring (constants untouched, so trajectory,
    // overshoot, jelly and exact centring are identical, just
    // time-compressed; finger tracking during a drag is direct
    // position mapping and unaffected). v4.2: 1.18 (~400/433/
    // 450ms formal settle for 1/2/4-tab travel). V4.3.1 (the owner:
    // all animations 150ms faster, capsule included): 1.85
    // brings settle to ~250/267/283ms, i.e. ~150-167ms sooner.
    // A small velocity feed-forward on a fresh tap gives instant
    // jelly instead of ramping from rest. Landing pop (220ms,
    // unchanged) follows arrival, so capsule+pop also finishes
    // ~150ms sooner end-to-end.
    private static final float PILL_TIME_SCALE = 1.85f;
    // Swipe-driven capsule settle (commit/fling/cancel).
    // V4.3.4: the owner felt no change across 367/433ms formal
    // settles because perceived travel (t90) barely moved and
    // the capsule raced ahead (t90 ~145ms vs page ~194ms).
    // Page SWIPE_SETTLE is a soft spring (V4.3.7 k=120,
    // t90 ~333ms half-drag, the owner asked faster once the
    // glide was visible); capsule scale 0.52 put its t90
    // at ~330ms. V4.3.5 the owner: capsule glides fine but
    // sluggish — scale 0.78, t90 ~220ms (half-tab), speed
    // since confirmed perfect, untouched in V4.3.7. Tap
    // scale unchanged.
    private static final float PILL_TIME_SCALE_SWIPE = 0.78f;
    /** Time scale of the capsule spring currently running. */
    private float pillTimeScale = PILL_TIME_SCALE;
    private boolean pillPopArmed = false;
    private float pillPopPhase = 1f; // >=1 inactive
    /** Coalesces deferred tab renders: only the latest tap builds. */
    private int pendingRenderToken = 0;

    // v4.3 slow-swipe page preview: the adjacent tab screen is
    // built early on direction lock (deferred/coalesced, token
    // below) and posed live beside the outgoing page for the
    // whole drag — content, Calendar-edge and dock routes alike.
    // Commit ADOPTS the preview page (no rebuild, no entrance
    // stagger replay); cancel slides it out and discards it
    // (cleanup run). Geometry/state decisions: TabSwipeLogic.
    private View previewPage;
    private LinearLayout previewRoot;
    private ScreenBuilder previewBuilder;
    private Runnable previewCleanup;
    /** Live or scheduled preview tab index; -1 = none. */
    private int previewTarget = -1;
    private int previewDirection = 0;
    private int previewBuildToken = 0;
    private float previewShownOffset = 0f;
    private int previewWidthPx = 0;
    private float previewBaseTx = 0f;
    private float swipeReleaseVelocityX = 0f;
    /** Views whose touch flags the preview disabled (restored on adopt). */
    private final ArrayList<View> previewDisabledViews = new ArrayList<>();
    private final ArrayList<Integer> previewDisabledFlags = new ArrayList<>();
    // Preview settle spring (commit/cancel): one offset state
    // poses BOTH pages, seeded with finger velocity at release
    // so the settle is a continuation of the drag, not a restart.
    private boolean previewSettleRunning = false;
    private boolean previewSettleCommit = false;
    private int previewSettleDirection = 0;
    private int previewSettleWidth = 0;
    private View previewSettleOldPage;
    private View previewSettleNewPage;
    private MotionLogic.State previewSettleState;
    private long previewSettleStartNanos = 0L;
    private long previewSettleLastNanos = 0L;

    private final Map<Integer, PermCallback> permCallbacks = new HashMap<>();
    private int nextPermCode = 4100;

    private static final int REQ_PICK_AUDIO = 4201;
    private UriCallback pendingAudioCallback;
    private static final int REQ_CREATE_DOC = 4202;
    private static final int REQ_OPEN_DOC = 4203;
    private UriCallback pendingDocCallback;

    private static final String[][] TABS = {
            {"today", "today", "Today"},
            {"tools", "tools", "Tools"},
            {"settings", "settings", "Settings"},
    };
    /** LayoutLogic's optical glyph nudges are keyed by the six-tab order. */
    private static final int[] GLYPH_SLOT = {0, 4, 5};

    /** Full-screen list tools that live under the Tools tab. */
    private static boolean isListTool(String t) {
        return "notes".equals(t) || "calendar".equals(t) || "tasks".equals(t);
    }

    /** True on a list tool itself (not on an editor opened from it). */
    private boolean isListPage() {
        return isListTool(tab) && "tools".equals(backTab);
    }

    /** List tool scroll, kept while one of its editors is open. */
    private String listScrollOf;
    private int listScrollY;
    /** Dock content height (dp) for the current label mode; see dockHeightDp(). */
    private int dockHeightDp() {
        // v4.1 heights (LayoutLogic): room for capsule + capped
        // label with breathing space; adapts by label mode.
        return LayoutLogic.dockHeightDpV41(dockLabelModeEnum());
    }

    private LayoutLogic.DockLabelMode dockLabelModeEnum() {
        switch (dockLabelMode) {
            case TabSwipeLogic.DOCK_LABEL_SMALL:
                return LayoutLogic.DockLabelMode.SMALL;
            case TabSwipeLogic.DOCK_LABEL_HIDDEN:
                return LayoutLogic.DockLabelMode.HIDDEN;
            default:
                return LayoutLogic.DockLabelMode.FULL;
        }
    }

    private int computeDockLabelMode() {
        // LayoutLogic is the single source of truth for thresholds.
        switch (LayoutLogic.dockLabelMode(Ui.fontScale(this),
                Ui.widthDp(this) * 5 / TABS.length)) {
            case SMALL: return TabSwipeLogic.DOCK_LABEL_SMALL;
            case HIDDEN: return TabSwipeLogic.DOCK_LABEL_HIDDEN;
            case FULL:
            default: return TabSwipeLogic.DOCK_LABEL_FULL;
        }
    }

    /** Language the current views were built in. */
    private boolean builtArabic;
    /** Set across a language switch so the new activity reopens Settings. */
    private static boolean reopenSettings;

    /** A saved language also drives resources and layout direction. */
    @Override
    protected void attachBaseContext(Context base) {
        String code = new Store(base).language();
        if (code != null) {
            Configuration config = new Configuration();
            config.fontScale = 0; // keep the phone's font size
            config.setLocale(Locale.forLanguageTag(code));
            base = base.createConfigurationContext(config);
        }
        super.attachBaseContext(base);
    }

    void switchLanguage(String code) {
        boolean changed = "ar".equals(code) != builtArabic;
        store.setLanguage(code);
        if (changed) {
            reopenSettings = true;
            recreate();
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // Theme FIRST, before any UI is built, so Ui palette + glass + bars
        // all come up in the right mode on the first frame.
        isDark = Theme.apply(this);
        lastNightMode = getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK;
        store = new Store(this);
        builtArabic = CurrencyScreen.arabic();
        Reminders.ensureChannel(this);
        Reminders.rescheduleAll(this);

        Window w = getWindow();
        setupEdgeToEdge(w);
        applyWindowBars();

        shell = new FrameLayout(this);
        shell.setBackground(Ui.bgGradient());
        // Dock shadow strip / capsule jelly draw just outside
        // navWrap's bounds, over the content beneath it.
        shell.setClipChildren(false);
        shell.setClipToPadding(false);

        // Content is FULL height, extending behind the floating
        // dock (V4.3.2): pages scroll under the frosted glass,
        // and each page root's bottom padding (applyDockInset)
        // keeps its last items reachable above the dock.
        content = new SwipeFrameLayout(this);
        content.setBackground(Ui.bgGradient());
        // Lets an immersive page reach behind the status bar and cutouts.
        content.setClipToPadding(false);
        shell.addView(content, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        // Glass nav, layered back-to-front: frosted translucent
        // fill, top sheen, hairline top stroke, sliding pill,
        // tab row — floating OVER the content (added after it),
        // so real data shows through the glass as it scrolls.
        dockLabelMode = computeDockLabelMode();
        lastFontScale = Ui.fontScale(this);
        dockInsetPx = Ui.dp(this, dockHeightDp());
        navWrap = new DockFrameLayout(this);
        // Glass layers, back-to-front: soft shadow strip cast up
        // onto the content, frosted gradient fill (navWrap
        // background, applyNavGlass), top sheen, bright hairline
        // highlight, capsule, tab row. Fake blur = layered
        // translucency + sheen + shadow + hairline (a real
        // backdrop blur would need capturing the scrolling
        // content behind the dock every frame — RenderEffect
        // blurs a view's own rendering, not its backdrop — so
        // the layered fake is the clean dependency-free route);
        // the scrolling content itself shows through.
        navShadow = new View(this);
        navShadow.setClickable(false);
        FrameLayout.LayoutParams shadowLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 16));
        shadowLp.gravity = Gravity.TOP;
        shadowLp.topMargin = -Ui.dp(this, 16);
        navWrap.addView(navShadow, shadowLp);
        navSheen = new View(this);
        navSheen.setClickable(false);
        navWrap.addView(navSheen, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 44)));
        navHairline = new View(this);
        navHairline.setClickable(false);
        navWrap.addView(navHairline, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, Ui.dp(this, 1))));
        navWrap.setClipChildren(false);
        navWrap.setClipToPadding(false);
        navPill = new View(this);
        navPill.setClickable(false);
        // Soft glow: elevation shadow under the glass capsule
        // (outline follows the drawable's corner radius).
        navPill.setElevation(Ui.dp(this, 6));
        navWrap.addView(navPill, new FrameLayout.LayoutParams(
                Ui.dp(this, 60), Ui.dp(this, 34)));
        applyNavGlass();

        navBar = Ui.row(this);
        // V4.3.6 DRAW ORDER (the owner, 4th report: selected icon
        // washed inside capsule, others fine): child order alone
        // put the capsule behind the tab row, but Android draws
        // higher-Z siblings on top — capsule elevation 6dp vs
        // tab row 0 meant the 80%-alpha capsule fill/sheen was
        // composited OVER the selected icon, desaturating it no
        // matter how bold its colour was (contrast math assumed
        // icon-over-capsule). Tab row elevation 7dp keeps the
        // capsule shadow/glow over the dock glass while icons
        // and labels draw last, full alpha, on top.
        navBar.setElevation(Ui.dp(this, 7));
        navWrap.addView(navBar, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        FrameLayout.LayoutParams navShellLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, dockHeightDp()));
        navShellLp.gravity = Gravity.BOTTOM;
        shell.addView(navWrap, navShellLp);
        backOverlay = new BackButtonOverlay(this, shell, content);

        // Edge-to-edge (enforced Android 15 / targetSdk 35): inset exactly once here.
        shell.setOnApplyWindowInsetsListener((v, insets) -> {
            int top, left, right, navBottom, imeBottom = 0;
            if (Build.VERSION.SDK_INT >= 30) {
                Insets bars = insets.getInsets(
                        WindowInsets.Type.statusBars() | WindowInsets.Type.displayCutout());
                Insets nav = insets.getInsets(WindowInsets.Type.navigationBars());
                Insets ime = insets.getInsets(WindowInsets.Type.ime());
                top = bars.top; left = bars.left; right = bars.right;
                navBottom = nav.bottom; imeBottom = ime.bottom;
            } else {
                top = insets.getSystemWindowInsetTop();
                left = insets.getSystemWindowInsetLeft();
                right = insets.getSystemWindowInsetRight();
                navBottom = insets.getSystemWindowInsetBottom();
                if (Build.VERSION.SDK_INT >= 28) {
                    DisplayCutout cutout = insets.getDisplayCutout();
                    if (cutout != null) {
                        top = Math.max(top, cutout.getSafeInsetTop());
                        left = Math.max(left, cutout.getSafeInsetLeft());
                        right = Math.max(right, cutout.getSafeInsetRight());
                        navBottom = Math.max(navBottom, cutout.getSafeInsetBottom());
                    }
                }
            }
            navBottomInset = navBottom;
            int navHeight = Ui.dp(this, dockHeightDp()) + navBottom;
            FrameLayout.LayoutParams navLp = (FrameLayout.LayoutParams)
                    navWrap.getLayoutParams();
            if (navLp.height != navHeight) {
                navLp.height = navHeight;
                navWrap.setLayoutParams(navLp);
            }
            navWrap.setPadding(left, 0, right, navBottom);
            // Pages keep a dock-sized bottom inset so their last
            // items scroll above the floating dock; refresh it
            // live if the nav inset changed under existing pages.
            if (dockInsetPx != navHeight) {
                dockInsetPx = navHeight;
                applyDockInsetToPages();
            }
            // Keyboard: shrink the page viewport to above the IME
            // (the dock is covered by the keyboard window). The
            // page root's dock inset stays as extra scroll room,
            // so editor save/actions remain reachable; closing
            // the keyboard restores the full-height page.
            content.setPadding(left, top, right,
                    imeBottom > 0 ? imeBottom : 0);
            insetTop = top;
            insetLeft = left;
            insetRight = right;
            for (int i = 0; i < content.getChildCount(); i++) {
                applyImmersive(content.getChildAt(i));
            }
            updateBackButton();
            // Re-centre capsule for new insets/width without
            // snapping a slide that's in flight.
            if (Float.isNaN(pillPosTabs)) positionPill(false);
            else if (!pillSpringRunning) {
                navWrap.post(() -> applyPill(pillPosTabs, 0f));
            }
            return Build.VERSION.SDK_INT >= 30
                    ? WindowInsets.CONSUMED
                    : insets.consumeSystemWindowInsets();
        });

        setContentView(shell);
        shell.requestApplyInsets();
        buildNav();
        boolean reopen = reopenSettings;
        reopenSettings = false;
        boolean deepLinked = handleDeepLink(getIntent());
        if (!deepLinked) goTab(reopen ? "settings" : "today");
        Tour.maybeStart(this, deepLinked);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (handleDeepLink(intent)) Tour.cancel();
    }

    /**
     * Widget deep links (MainActivity is singleTop). Extras:
     *   "tab"     String: today/tools/settings (dock tabs),
     *             notes/calendar/tasks or calc/alarm/stopwatch/countdown/timer/quotes/device
     *             (Tools sub-screens)
     *   "note_id" long: open that note in the editor
     *   "action"  String: "new_note" (blank note editor) or
     *             "new_task" (Tasks tab, add field focused)
     * Action/note_id win over "tab". Consumed extras are removed so a
     * recreation (rotation, font change) never replays the link.
     * Returns true when the link routed somewhere.
     */
    private boolean handleDeepLink(Intent intent) {
        if (intent == null) return false;
        String action = intent.getStringExtra("action");
        String tabExtra = intent.getStringExtra("tab");
        if (tabExtra == null) tabExtra = intent.getStringExtra("openTab");
        boolean hasNote = intent.hasExtra("note_id");
        long noteId = -1L;
        if (hasNote && intent.getExtras() != null) {
            Object raw = intent.getExtras().get("note_id");
            if (raw instanceof Number) noteId = ((Number) raw).longValue();
        }
        if (action == null && tabExtra == null && !hasNote) return false;
        intent.removeExtra("action");
        intent.removeExtra("tab");
        intent.removeExtra("openTab");
        intent.removeExtra("note_id");

        if ("new_note".equals(action)) {
            NotesScreen.openEditor(this, null);
            return true;
        }
        if ("new_task".equals(action)) {
            goTab("tasks");
            focusTaskInput();
            return true;
        }
        if (hasNote) {
            JSONArray notes = store.notes();
            for (int i = 0; i < notes.length(); i++) {
                JSONObject note = notes.optJSONObject(i);
                if (note != null && note.optLong("id", -1L) == noteId) {
                    NotesScreen.openEditor(this, note);
                    return true;
                }
            }
            goTab("notes");
            toast(SettingsScreen.t("That note is gone — showing all notes", "لم تعد هذه الملاحظة موجودة — تُعرض كل الملاحظات"));
            return true;
        }
        if (tabExtra == null) return false;
        switch (tabExtra) {
            case "today": case "notes": case "calendar":
            case "tasks": case "tools": case "settings":
                goTab(tabExtra);
                return true;
            case "calc":
                ToolsScreens.openCalculator(this, "tools");
                return true;
            case "timer": case "countdown":
                openSub("tools", TimerScreen::build);
                return true;
            case "stopwatch":
                openSub("tools", ClockScreen::openStopwatch);
                return true;
            case "alarm":
                openSub("tools", AlarmScreen::build);
                return true;
            case "quotes":
                openSub("tools", QuotesScreen::build);
                return true;
            case "device":
                openSub("tools", DeviceScreen::build);
                return true;
            default:
                return false;
        }
    }

    /**
     * Tasks has no public add-flow entry point (its add form is the top
     * of the Tasks screen), so focus its first EditText and raise the
     * keyboard — the add flow, without touching TasksScreen.
     */
    private void focusTaskInput() {
        if (content == null) return;
        content.post(() -> {
            EditText input = findFirstEditText(currentPage);
            if (input == null) return;
            input.requestFocus();
            input.setSelection(input.getText().length());
            try {
                InputMethodManager imm = (InputMethodManager)
                        getSystemService(INPUT_METHOD_SERVICE);
                if (imm != null) {
                    imm.showSoftInput(input, InputMethodManager.SHOW_IMPLICIT);
                }
            } catch (Exception ignored) {}
        });
    }

    private static EditText findFirstEditText(View v) {
        if (v instanceof EditText) return (EditText) v;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                EditText found = findFirstEditText(g.getChildAt(i));
                if (found != null) return found;
            }
        }
        return null;
    }

    private void setupEdgeToEdge(Window w) {
        if (Build.VERSION.SDK_INT >= 30) {
            w.setDecorFitsSystemWindows(false);
        } else {
            w.getDecorView().setSystemUiVisibility(
                    View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                            | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                            | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        }
        if (Build.VERSION.SDK_INT >= 28) {
            WindowManager.LayoutParams attrs = w.getAttributes();
            attrs.layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            w.setAttributes(attrs);
        }
        if (Build.VERSION.SDK_INT >= 29) {
            w.setStatusBarContrastEnforced(false);
            w.setNavigationBarContrastEnforced(false);
        }
    }

    /** The page on screen; the Back button checks it did not change mid-animation. */
    Object page() {
        return currentPage;
    }

    /** Floating Back: shown wherever there is a parent to go back to. */
    private void updateBackButton() {
        if (backOverlay == null) return;
        View root = currentPage instanceof ViewGroup
                && ((ViewGroup) currentPage).getChildCount() > 0
                ? ((ViewGroup) currentPage).getChildAt(0) : null;
        boolean arabic = CurrencyScreen.arabic();
        int top = insetTop + (root == null ? 0 : root.getPaddingTop());
        int side = root == null ? 0 : arabic
                ? insetRight + root.getPaddingRight() : insetLeft + root.getPaddingLeft();
        backOverlay.update(isToolScreen() && root != null, isImmersive(currentPage),
                arabic, top, side);
    }

    /** Status/nav bar colours + light-icon flags, flipped with the theme. */
    private void applyWindowBars() {
        updateBackButton();
        Window w = getWindow();
        // Over a full-screen sky: clear status bar with light icons.
        boolean sky = isImmersive(currentPage);
        w.setStatusBarColor(sky ? Color.TRANSPARENT : Ui.BG);
        w.setNavigationBarColor(Ui.BG2);
        int vis = w.getDecorView().getSystemUiVisibility();
        if (isDark || sky) {
            vis &= ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
        } else {
            vis |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
        }
        if (isDark) {
            if (Build.VERSION.SDK_INT >= 26) {
                vis &= ~View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            }
        } else {
            if (Build.VERSION.SDK_INT >= 26) {
                vis |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            }
        }
        w.getDecorView().setSystemUiVisibility(vis);
    }

    // ---- Theme ----

    /**
     * Re-apply the theme and rebuild the shell in place: shell/content
     * gradients, glass nav, window bars, nav icon/label colours, and the
     * current screen (tab + backTab state preserved) with a crossfade.
     * Called by the theme setting after it persists the new mode.
     */
    public void applyTheme() {
        isDark = Theme.apply(this);
        applyWindowBars();
        if (shell == null) return;
        shell.setBackground(Ui.bgGradient());
        content.setBackground(Ui.bgGradient());
        applyNavGlass();
        buildNav(); // fresh icon/label colours; refreshNav(false) inside
        // Dock colours flip with the rebuild; fade the new glass
        // in instead of a hard cut (page crossfades in render()).
        // Rebuild semantics unchanged: same screen, same state loss
        // (none beyond the existing rebuild) as before v4.2.
        if (navWrap != null && !Motion.reducedMotion(this)) {
            navWrap.setAlpha(0.25f);
            Motion.to(navWrap, 1f, Float.NaN, Float.NaN, Float.NaN,
                    MotionLogic.GENTLE);
        }
        if (currentBuilder != null) {
            render(currentBuilder, true, 0, 0, true);
        }
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        getWindow().getDecorView().post(Tour::onConfigChanged); // after rebuilds
        // Font-scale change (when the manifest lets us see it instead of
        // recreating): rebuild dock labels + current screen at new size.
        float fs = Ui.fontScale(this);
        if (Math.abs(fs - lastFontScale) > 0.01f) {
            lastFontScale = fs;
            if (shell != null) {
                buildNav();
                if (currentBuilder != null) {
                    render(currentBuilder, false, 0, 0, false);
                }
            }
        }
        int night = newConfig.uiMode & Configuration.UI_MODE_NIGHT_MASK;
        if (night == lastNightMode) return; // rotation/etc: keep screen state
        lastNightMode = night;
        // System dark-mode flipped: only FOLLOW mode reacts (fixed
        // LIGHT/DARK keeps its palette and screen state untouched).
        if (Theme.mode(this) == Theme.MODE_FOLLOW) applyTheme();
    }

    // V4.3.2 frosted-dock alpha ladder (both themes): fill
    // 0xD9 (85%) top -> 0xCC (80%) mid -> 0xBF (75%) bottom.
    // Content scrolling behind shows through 15-25% — shapes,
    // colours and text ghosts read clearly as frosted glass —
    // while even worst-case opposite-extreme content behind
    // keeps unselected MUTED >= ~3.5:1 and selected label
    // >= ~6.9:1 (dark over pure white, the hardest case).
    // Capsule fill 0xE6 (90%): denser local glass so the
    // selected icon never washes out (was 0xB3 over gradient).
    // V4.3.5 went clearer (65/60/55%, show-through 35-45%);
    // the owner V4.3.6: over-translucent, make it more opaque.
    // Ladder 0xCC/0xC2/0xB8 (80/76/72%), content show-through
    // 20-28% — between V4.3.2 and V4.3.5, frosted glass kept.
    // Capsule stays 0xCC (80%).
    private static final int DOCK_FILL_ALPHA_TOP = 0xCC;
    private static final int DOCK_FILL_ALPHA_MID = 0xC2;
    private static final int DOCK_FILL_ALPHA_BOTTOM = 0xB8;
    private static final int DOCK_CAPSULE_ALPHA = 0xCC;
    // V4.3.7 dock border (the owner: border "ugly AF" in dark,
    // light barely shows; icon contrast + dock opacity are
    // perfect, protected). Dark was a 1dp (~3px) white stroke
    // at 0x8C (55%) PLUS a solid 0x80 top hairline — a harsh
    // double bright outline. Dark is now a true 1px hairline
    // at 0x2E (18%) with the top highlight as a horizontal
    // gradient peaking 0x40 (25%) mid-dock, fading to zero at
    // both sides. Light keeps its exact previous stroke
    // (1dp at 0x59) and solid hairline.
    private static final int DOCK_BORDER_ALPHA_DARK = 0x2E;
    private static final int DOCK_BORDER_ALPHA_LIGHT = 0x59;
    private static final int DOCK_HAIRLINE_PEAK_ALPHA_DARK = 0x40;

    private static int withAlpha(int argb, int alpha) {
        return (alpha << 24) | (argb & 0x00FFFFFF);
    }

    /**
     * Dock background: frosted translucent glass floating OVER
     * the scrolling content (V4.3.2; the owner meant the data
     * itself visible behind the dock, readable + stunning).
     * RGB language stays the widget Glass spec (WidgetStyleLogic
     * STYLE_GLASS fill/stroke/highlight/pill read, not copied),
     * but the alpha ladder is raised from the widget's
     * 0xC7->0x5C: that bottom was fine over a wallpaper/shell
     * gradient and unreadable over busy app content (dark
     * unselected fell to ~1.4:1 over white). Layers,
     * back-to-front: soft shadow strip cast up onto content,
     * 3-stop frosted fill + strengthened glass border, faint
     * sheen wash, bright 1dp top highlight edge, capsule, tab
     * row. That layering is the fake blur — a true backdrop
     * blur is not cleanly available dependency-free
     * (RenderEffect blurs a view's own rendering, not what is
     * behind it; capturing the scrolling page per frame would
     * jank the swipe), so translucency + sheen + shadow +
     * hairline carry the frosted read.
     *
     * Capsule: same deep-teal/indigo/violet (dark) / saturated
     * mint/blue/violet tints (light) as V4.3.1 but at 0xE6
     * alpha with a stronger accent stroke, and the selected
     * icon colour moved TEAL -> DOCK_SELECTED (brighter dark /
     * deeper light, Theme) with unselected FAINT -> MUTED
     * (applyPill). Selected icon contrast inside the capsule
     * is >= ~6.2:1 even composited over opposite-extreme
     * content, >= ~8.7:1 dark (was ~4.3 worst-case). Capsule
     * geometry, 5dp capsule-label gap, exact icon centring
     * and the capsule spring trajectory are untouched.
     */
    private void applyNavGlass() {
        if (navWrap == null) return;
        int glass = WidgetStyleLogic.STYLE_GLASS;
        int fillTop = withAlpha(
                WidgetStyleLogic.gradientStartArgb(glass, isDark),
                DOCK_FILL_ALPHA_TOP);
        int fillMid = withAlpha(
                WidgetStyleLogic.gradientStartArgb(glass, isDark),
                DOCK_FILL_ALPHA_MID);
        int fillBottom = withAlpha(
                WidgetStyleLogic.gradientEndArgb(glass, isDark),
                DOCK_FILL_ALPHA_BOTTOM);
        GradientDrawable navBg = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{fillTop, fillMid, fillBottom});
        // Border: dark = 1px physical hairline, low alpha
        // (V4.3.7, see constants); light unchanged 1dp.
        navBg.setStroke(isDark ? 1 : Math.max(1, Ui.dp(this, 1)),
                withAlpha(WidgetStyleLogic.strokeArgb(glass, isDark),
                        isDark ? DOCK_BORDER_ALPHA_DARK
                                : DOCK_BORDER_ALPHA_LIGHT));
        int hairline = WidgetStyleLogic.highlightArgb(glass, isDark);
        // Sheen: a faint wash of the widget highlight, fading
        // down the top 44dp (alpha = highlight/4 -> /12 -> 0;
        // dark /6 so sheen + hairline don't stack bright).
        int sheenTop = (hairline >>> 24) / (isDark ? 6 : 4);
        GradientDrawable sheen = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{Color.argb(sheenTop, 255, 255, 255),
                        Color.argb(sheenTop / 3, 255, 255, 255),
                        Color.argb(0, 255, 255, 255)});
        GradientDrawable pill;
        GradientDrawable shadow;
        if (isDark) {
            shadow = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[]{Color.argb(0, 0, 0, 0),
                            Color.argb(72, 0, 0, 0)});
            pill = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                    new int[]{withAlpha(
                            WidgetStyleLogic.pillArgb(glass, true),
                            DOCK_CAPSULE_ALPHA),
                            withAlpha(0x1B2A4D, DOCK_CAPSULE_ALPHA),
                            withAlpha(0x2A2148, DOCK_CAPSULE_ALPHA)});
            pill.setStroke(Math.max(1, Ui.dp(this, 1)),
                    Color.argb(255, 45, 212, 191));
        } else {
            shadow = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[]{Color.argb(0, 30, 52, 74),
                            Color.argb(48, 30, 52, 74)});
            pill = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                    new int[]{withAlpha(
                            WidgetStyleLogic.pillArgb(glass, false),
                            DOCK_CAPSULE_ALPHA),
                            withAlpha(0xC9D9F5, DOCK_CAPSULE_ALPHA),
                            withAlpha(0xDCCFF5, DOCK_CAPSULE_ALPHA)});
            pill.setStroke(Math.max(1, Ui.dp(this, 1)),
                    Color.argb(255, 15, 118, 110));
        }
        navWrap.setBackground(navBg);
        if (navShadow != null) navShadow.setBackground(shadow);
        if (navSheen != null) navSheen.setBackground(sheen);
        if (navHairline != null) {
            if (isDark) {
                // Top highlight as a horizontal gradient: zero
                // at both sides, low peak mid-dock — no harsh
                // full-width bright line (V4.3.7).
                int peak = DOCK_HAIRLINE_PEAK_ALPHA_DARK;
                navHairline.setBackground(new GradientDrawable(
                        GradientDrawable.Orientation.LEFT_RIGHT,
                        new int[]{Color.argb(0, 255, 255, 255),
                                Color.argb(peak * 2 / 3, 255, 255, 255),
                                Color.argb(peak, 255, 255, 255),
                                Color.argb(peak * 2 / 3, 255, 255, 255),
                                Color.argb(0, 255, 255, 255)}));
            } else {
                navHairline.setBackgroundColor(hairline);
            }
        }
        pill.setCornerRadius(Ui.dp(this, 999));
        if (navPill != null) navPill.setBackground(pill);
    }

    // ---- Runtime permissions (opt-in only) ----

    public boolean hasPerm(String perm) {
        return checkSelfPermission(perm) == PackageManager.PERMISSION_GRANTED;
    }

    public void requestPerms(String[] perms, PermCallback cb) {
        boolean all = true;
        for (String p : perms) if (!hasPerm(p)) { all = false; break; }
        if (all) {
            if (cb != null) cb.onResult(true);
            return;
        }
        int code = nextPermCode++;
        if (cb != null) permCallbacks.put(code, cb);
        requestPermissions(perms, code);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions,
                                           int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        PermCallback cb = permCallbacks.remove(requestCode);
        if (cb == null) return;
        boolean all = grantResults.length > 0;
        for (int r : grantResults) {
            if (r != PackageManager.PERMISSION_GRANTED) { all = false; break; }
        }
        cb.onResult(all);
    }

    // ---- Audio picker (timer custom sounds) ----

    /** Backup export: create a JSON document via the system picker. */
    @Override
    public void createDocument(String mime, String suggestedName, UriCallback cb) {
        pendingDocCallback = cb;
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType(mime);
        i.putExtra(Intent.EXTRA_TITLE, suggestedName);
        i.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        try { startActivityForResult(i, REQ_CREATE_DOC); }
        catch (ActivityNotFoundException e) {
            pendingDocCallback = null; if (cb != null) cb.onUri(null);
        }
    }

    /** Backup import: open a JSON document via the system picker. */
    @Override
    public void openDocument(String mime, UriCallback cb) {
        pendingDocCallback = cb;
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType(mime);
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try { startActivityForResult(i, REQ_OPEN_DOC); }
        catch (ActivityNotFoundException e) {
            pendingDocCallback = null; if (cb != null) cb.onUri(null);
        }
    }

    /**
     * Pick an audio file via the system document picker. The callback gets
     * the chosen Uri, or null on cancel / no picker available. Flags include
     * PERSISTABLE so the caller may takePersistableUriPermission() if it
     * wants the grant to survive reboots.
     */
    public void pickAudio(UriCallback cb) {
        pendingAudioCallback = cb;
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("audio/*");
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        try {
            startActivityForResult(i, REQ_PICK_AUDIO);
        } catch (ActivityNotFoundException e) {
            pendingAudioCallback = null;
            if (cb != null) cb.onUri(null);
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_CREATE_DOC || requestCode == REQ_OPEN_DOC) {
            UriCallback dcb = pendingDocCallback;
            pendingDocCallback = null;
            Uri duri = (resultCode == RESULT_OK && data != null)
                    ? data.getData() : null;
            if (dcb != null) dcb.onUri(duri);
            return;
        }
        if (requestCode != REQ_PICK_AUDIO) return;
        UriCallback cb = pendingAudioCallback;
        pendingAudioCallback = null;
        Uri uri = (resultCode == RESULT_OK && data != null) ? data.getData() : null;
        if (cb != null) cb.onUri(uri);
    }

    /** Dialog to change the name used in the greeting. Persists + rerenders. */
    public void editDisplayName() {
        GlassDialog.input(this, SettingsScreen.t("What should Orbit call you?", "ماذا تحب أن يناديك Orbit؟"), SettingsScreen.t("Your name", "اسمك"),
                store.displayName(), SettingsScreen.t("Save", "حفظ"), text -> {
                    String name = text == null ? "" : text.trim();
                    if (name.length() > 24) name = name.substring(0, 24).trim();
                    if (name.isEmpty()) {
                        toast(SettingsScreen.t(
                                "Name can't be empty — kept \"" + store.displayName() + "\"",
                                "لا يمكن ترك الاسم فارغًا — بقي \"" + store.displayName() + "\""));
                        return;
                    }
                    store.saveDisplayName(name);
                    toast(SettingsScreen.t("Nice to meet you, ", "تشرّفنا بمعرفتك، ") + name);
                    rerender();
                });
    }

    @Override
    protected void onResume() {
        super.onResume();
        TimerScreen.refreshReliabilityStatus();
        refreshIfChangedOutside();
        CurrencyAuto.schedule(this);
        rateHandler.removeCallbacks(rateTick);
        rateTick.run();
        // Back from system settings: re-read the live statuses.
        if ("settings".equals(tab) && backTab == null && currentPage != null) {
            final int y = currentPage.getScrollY();
            rerender();
            final View page = currentPage;
            page.post(() -> page.scrollTo(0, y));
        }
    }

    @Override
    protected void onPause() {
        rateHandler.removeCallbacks(rateTick);
        super.onPause();
    }

    /** While Orbit is visible, look every 15 minutes for rates that are due. */
    private final Handler rateHandler = new Handler(Looper.getMainLooper());
    private final Runnable rateTick = new Runnable() {
        @Override
        public void run() {
            CurrencyAuto.refreshIfDue(store);
            rateHandler.postDelayed(this, 15 * 60_000L);
        }
    };

    /** Tasks/notes as last seen, to spot widget writes while away. */
    private String seenData;

    private String dataSnapshot() {
        return store.tasks().toString() + store.notes().toString()
                + store.alarms().toString() + Reminders.alarmSnoozes(this);
    }

    private void refreshIfChangedOutside() {
        if (seenData == null) return;
        boolean changed = !seenData.equals(dataSnapshot());
        seenData = null;
        // Sub-screens (editors) are never rebuilt under the user's hands.
        if (!changed || (backTab != null && !isListPage()) || currentPage == null) return;
        final int y = currentPage.getScrollY();
        buildAllRows = true; // full height before restoring scroll
        try { rerender(); } finally { buildAllRows = false; }
        final View page = currentPage;
        page.post(() -> page.scrollTo(0, y));
    }

    /** True while a rebuild must not defer list rows. */
    boolean buildAllRows;

    /** Draft keys written by this instance's last onStop. */
    final java.util.Set<String> stoppedDrafts = new java.util.HashSet<>();

    void putDraft(String key, org.json.JSONObject value) {
        Drafts.put(this, key, value);
        stoppedDrafts.add(key);
    }

    @Override
    protected void onStart() {
        super.onStart();
        // We survived: the screen still holds the live input.
        for (String key : stoppedDrafts) Drafts.remove(this, key);
        stoppedDrafts.clear();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) TimerScreen.refreshReliabilityStatus();
    }

    int dockInset() { return pageInsetPx(); }

    /** Page bottom inset: the system nav bar alone while the dock is hidden. */
    private int pageInsetPx() {
        return isToolScreen() ? navBottomInset : dockInsetPx;
    }

    /** Full-screen: every tool and editor. The dock shows on tab roots only. */
    private boolean isToolScreen() {
        return backTab != null;
    }

    /** Slides and fades the dock out on tools, back in elsewhere. */
    private void updateDockVisibility() {
        boolean hide = isToolScreen();
        if (navWrap == null || hide == dockHidden) return;
        dockHidden = hide;
        Motion.cancel(navWrap);
        navWrap.animate().cancel();
        // Dock height plus the 16dp shadow strip drawn above it.
        float away = navWrap.getLayoutParams().height + Ui.dp(this, 16);
        if (!hide) navWrap.setVisibility(View.VISIBLE);
        if (Motion.reducedMotion(this)) {
            navWrap.setTranslationY(hide ? away : 0f);
            navWrap.setAlpha(hide ? 0f : 1f);
            if (hide) navWrap.setVisibility(View.INVISIBLE);
            return;
        }
        android.view.ViewPropertyAnimator anim = navWrap.animate()
                .translationY(hide ? away : 0f)
                .alpha(hide ? 0f : 1f)
                .setDuration(180L);
        // Set every time: the animator object is reused between calls.
        anim.withEndAction(() -> {
            // INVISIBLE, not GONE: keeps its layout for the capsule.
            if (dockHidden) navWrap.setVisibility(View.INVISIBLE);
        });
        anim.start();
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        Tour.onSaveState();
    }

    @Override
    protected void onDestroy() {
        Tour.onDestroy(this);
        finishPreviewSettleIfRunning();
        dropPreview();
        runCleanup();
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        if (Tour.consumeBack()) return;
        // V4.4: Back exits Today edit mode before leaving the tab.
        if ("today".equals(tab) && TodayScreen.consumeBack()) {
            return;
        }
        if (backTab != null) {
            goTab(backTab);
        } else if (!"today".equals(tab)) {
            goTab("today");
        } else {
            super.onBackPressed();
        }
    }

    // ---- Navigation ----

    private ScreenBuilder builderFor(String t) {
        switch (t) {
            case "notes":    return NotesScreen::buildList;
            case "calendar": return CalendarScreen::build;
            case "tasks":    return TasksScreen::build;
            case "tools":    return ToolsScreens::buildGrid;
            case "settings": return SettingsScreen::build;
            case "today":
            default:         return TodayScreen::build;
        }
    }

    private int indexOfTab(String t) {
        if (isListTool(t)) t = "tools";
        for (int i = 0; i < TABS.length; i++) if (TABS[i][0].equals(t)) return i;
        return 0;
    }

    public void goTab(String t) {
        // Tap-switch cleans up any swipe preview/settle first
        // (snap an adopted commit page to rest, discard a
        // cancelling preview) so it can never leak under the tap.
        finishPreviewSettleIfRunning();
        dropPreview();
        if (isListTool(t)) {
            openListTool(t);
            return;
        }
        boolean changed = !t.equals(tab) || backTab != null;
        boolean goingBack = backTab != null && t.equals(backTab)
                && t.equals(returnTab);
        // Slide direction: sign of tab-index travel; returning from a
        // sub-screen slides back from the left.
        int direction;
        if (backTab != null && t.equals(backTab)) direction = -1;
        else direction = Integer.signum(indexOfTab(t) - tabIndex());
        tab = t;
        backTab = null;
        hideKeyboard();
        // v4.1.2: capsule spring starts NOW, heavy screen build is
        // deferred one frame (coalesced) so it can't block the
        // first animation frames — that block was half the
        // "stuck while switching" feel.
        refreshNav(true);
        if (goingBack) restorePage(builderFor(t), returnScrollY);
        else deferRender(builderFor(t), changed, direction, 0);
    }

    /**
     * Notes, Calendar and Tasks: full-screen tools under the Tools tab.
     * Every route (tile, Today card, widget, notification, Tour, editor
     * Back) comes through goTab, so Back from here always lands on Tools.
     */
    private void openListTool(String t) {
        boolean fromChild = t.equals(backTab);
        if (backTab == null) { // leaving a tab page: remember the spot
            boolean onTools = "tools".equals(tab) && currentPage != null;
            returnTab = onTools ? "tools" : null;
            returnScrollY = onTools ? currentPage.getScrollY() : 0;
        }
        tab = t;
        backTab = "tools";
        hideKeyboard();
        refreshNav(false);
        if (fromChild && t.equals(listScrollOf)) {
            restorePage(builderFor(t), listScrollY);
        } else {
            render(builderFor(t), true, fromChild ? -1 : 1, 0, false);
        }
        listScrollOf = null;
    }

    /**
     * Back from a sub-screen: rebuild the parent with fresh data, but with
     * no entrance animation and at the scroll position it was left at.
     */
    private void restorePage(ScreenBuilder b, final int scrollY) {
        Motion.holdEntrance = true;
        buildAllRows = true; // full height before restoring scroll
        try {
            render(b, false, 0, 0, true);
        } finally {
            Motion.holdEntrance = false;
            buildAllRows = false;
        }
        final View page = currentPage;
        page.getViewTreeObserver().addOnPreDrawListener(
                new android.view.ViewTreeObserver.OnPreDrawListener() {
                    @Override public boolean onPreDraw() {
                        page.getViewTreeObserver().removeOnPreDrawListener(this);
                        page.scrollTo(0, scrollY); // ScrollView clamps
                        return true;
                    }
                });
    }


    /**
     * Tab change committed by a swipe. v4.3: when the live preview
     * page is the target, ADOPT it — it is already built and posed
     * beside the outgoing page, so commit is just the settle
     * spring from the drag pose (finger velocity seeded), with no
     * rebuild and no entrance-stagger replay. Fallback (preview
     * not built yet on a fast fling, or wrong side): the v4.2
     * deferred render entering from 35% width, unchanged.
     */
    private void goTabSwipe(String t, int direction) {
        if (!t.equals(tab) && navBar != null) {
            View cell = navBar.getChildAt(indexOfTab(t));
            if (cell != null) Motion.tick(cell);
        }
        if (previewPage != null && previewTarget == indexOfTab(t)
                && previewDirection == direction) {
            View old = currentPage;
            pendingRenderToken++; // supersede any deferred render
            renderGen++;
            runCleanup(); // outgoing screen's handlers stop
            cleanup = previewCleanup;
            currentBuilder = previewBuilder;
            View page = previewPage;
            restorePreviewTouches();
            page.setImportantForAccessibility(
                    View.IMPORTANT_FOR_ACCESSIBILITY_AUTO);
            if (page instanceof ViewGroup) {
                ((ViewGroup) page).setDescendantFocusability(
                        ViewGroup.FOCUS_AFTER_DESCENDANTS);
            }
            previewPage = null;
            previewRoot = null;
            previewBuilder = null;
            previewCleanup = null;
            previewTarget = -1;
            previewDirection = 0;
            if (fadingOutPage != null && fadingOutPage != old) {
                Motion.cancel(fadingOutPage);
                content.removeView(fadingOutPage);
            }
            currentPage = page;
            applyWindowBars();
            fadingOutPage = old;
            commitInProgress = true;
            tab = t;
            backTab = null;
            hideKeyboard();
            refreshNav(true, true); // swipe settle: capsule synced (V4.3.4)
            int width = previewWidthPx > 0 ? previewWidthPx
                    : content.getWidth();
            startPreviewSettle(true, direction, width,
                    swipeReleaseVelocityX, old, page);
            return;
        }
        dropPreview();
        tab = t;
        backTab = null;
        hideKeyboard();
        int enter = content != null
                ? Math.round(content.getWidth() * 0.35f) : 0;
        // Dock-route commit with the page already dragged aside
        // (preview missed): spring the old page out under the
        // entering one. Content route already did this in
        // commitSwipe (commitInProgress set there).
        if (!commitInProgress && currentPage != null
                && Math.abs(currentPage.getTranslationX()) > 1f) {
            fadingOutPage = currentPage;
            Motion.to(currentPage, 0.3f,
                    mx(-direction * Math.max(1, content.getWidth())),
                    0f, 1f, MotionLogic.SWIPE_SETTLE);
        }
        refreshNav(true, true); // swipe settle: capsule synced (V4.3.4)
        deferRender(builderFor(t), true, direction, enter);
    }

    /**
     * Build the new tab screen on the next frame; rapid taps
     * coalesce to only the latest (token guard), so tap-tap-tap
     * never queues three heavy builds behind the capsule spring.
     */
    private void deferRender(final ScreenBuilder b, final boolean animate,
                             final int direction, final int enterOffsetPx) {
        final int token = ++pendingRenderToken;
        if (content == null) {
            render(b, animate, direction, enterOffsetPx, false);
            return;
        }
        content.post(() -> {
            if (token == pendingRenderToken) {
                render(b, animate, direction, enterOffsetPx, false);
            }
        });
    }

    /**
     * In Arabic the dock is mirrored, so swipe input and page motion are too.
     * All swipe math stays in reading order; only screen values pass here.
     */
    private float mx(float x) {
        return TabSwipeLogic.mirror(x, CurrencyScreen.arabic());
    }

    // ---- v4.3 slow-swipe page preview ----

    /** Displayed drag offset: 1:1 toward a neighbour, rubber-band at ends. */
    private float displayedDragOffset(float dx, int width) {
        boolean outward = (dx < 0f && tabIndex() >= TABS.length - 1)
                || (dx > 0f && tabIndex() <= 0);
        return outward
                ? MotionLogic.rubberBand(dx * 0.55f, width * 0.16f)
                : TabSwipeLogic.displayOffset(dx, width, tabIndex(),
                        TABS.length);
    }

    private int contentPageWidth() {
        if (currentPage != null && currentPage.getWidth() > 0) {
            return currentPage.getWidth();
        }
        return Math.max(1, content.getWidth() - content.getPaddingLeft()
                - content.getPaddingRight());
    }

    /**
     * Feed a drag move (any route) to the preview state machine:
     * build the adjacent page early on direction lock, swap it on
     * a committed reversal, drop it for outward rubber-band.
     * Caller poses the pages with posePages() right after.
     */
    private void updatePreviewDrag(float dx, float shown, int width) {
        previewShownOffset = shown;
        previewWidthPx = width;
        TabSwipeLogic.PreviewAction action = TabSwipeLogic.previewAction(
                previewTarget, dx, tabIndex(), TABS.length,
                Ui.dp(this, 10));
        switch (action) {
            case BUILD:
            case SWAP:
                schedulePreviewBuild(
                        TabSwipeLogic.previewTargetIndex(dx, tabIndex(),
                                TABS.length),
                        TabSwipeLogic.previewDirection(dx));
                break;
            case DROP:
                dropPreview();
                break;
            case NONE:
            default:
                break;
        }
    }

    /**
     * Build the preview on the next frame (defer/coalesce like
     * deferRender): the lock frame itself just moves page+capsule,
     * so the heavy screen build cannot jank the first drag frame;
     * rapid reversals coalesce to the latest side only. A release
     * before the post runs invalidates the token and the commit
     * falls back to the v4.2 deferred render — no blank, no leak.
     */
    private void schedulePreviewBuild(final int target, final int direction) {
        dropPreview();
        previewTarget = target;
        previewDirection = direction;
        final int token = ++previewBuildToken;
        content.post(() -> {
            if (token != previewBuildToken || previewTarget != target) {
                return;
            }
            if (!content.isDragging() && !navWrap.isDragging()) return;
            buildPreview(target, direction);
        });
    }

    private void buildPreview(int target, int direction) {
        try {
            LinearLayout root = Ui.column(this);
            ScreenBuilder b = builderFor(TABS[target][0]);
            Runnable clean = b.build(this, root);
            View page = Ui.page(this, root);
            applyDockInset(page);
            previewRoot = root;
            previewBuilder = b;
            previewCleanup = clean;
            previewPage = page;
            previewTarget = target;
            previewDirection = direction;
            // Preview must never steal touches/focus/accessibility
            // while it is only a preview; restored exactly on adopt.
            disablePreviewTouches(page);
            page.setImportantForAccessibility(
                    View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            if (page instanceof ViewGroup) {
                ((ViewGroup) page).setDescendantFocusability(
                        ViewGroup.FOCUS_BLOCK_DESCENDANTS);
            }
            if (fadingOutPage != null && fadingOutPage != currentPage) {
                Motion.cancel(fadingOutPage);
                content.removeView(fadingOutPage);
                fadingOutPage = null;
            }
            // Under the outgoing page: adjacency does the showing,
            // outgoing alpha does the crossfade.
            int idx = currentPage != null
                    ? content.indexOfChild(currentPage) : -1;
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT);
            if (idx >= 0) content.addView(page, idx, lp);
            else content.addView(page, lp);
            int width = previewWidthPx > 0 ? previewWidthPx
                    : contentPageWidth();
            posePages(previewShownOffset, width);
        } catch (Exception e) {
            // A preview build must never break the gesture; the
            // commit fallback path renders the tab the v4.2 way.
            dropPreview();
        }
    }

    private void disablePreviewTouches(View v) {
        int flags = (v.isClickable() ? 1 : 0)
                | (v.isLongClickable() ? 2 : 0)
                | (v.isFocusable() ? 4 : 0);
        if (flags != 0) {
            previewDisabledViews.add(v);
            previewDisabledFlags.add(flags);
            v.setClickable(false);
            v.setLongClickable(false);
            v.setFocusable(false);
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                disablePreviewTouches(g.getChildAt(i));
            }
        }
    }

    private void restorePreviewTouches() {
        for (int i = 0; i < previewDisabledViews.size(); i++) {
            View v = previewDisabledViews.get(i);
            int flags = previewDisabledFlags.get(i);
            if ((flags & 1) != 0) v.setClickable(true);
            if ((flags & 2) != 0) v.setLongClickable(true);
            if ((flags & 4) != 0) v.setFocusable(true);
        }
        previewDisabledViews.clear();
        previewDisabledFlags.clear();
    }

    /**
     * Discard the preview (cancel end, swap, tap-switch, render,
     * outward drop): invalidate any scheduled build, remove the
     * page, run its cleanup (e.g. Today's clock handler). Never
     * touches the adopted current page.
     */
    private void dropPreview() {
        previewBuildToken++;
        View page = previewPage;
        Runnable clean = previewCleanup;
        previewPage = null;
        previewRoot = null;
        previewBuilder = null;
        previewCleanup = null;
        previewTarget = -1;
        previewDirection = 0;
        previewDisabledViews.clear();
        previewDisabledFlags.clear();
        if (page == null || page == currentPage) return;
        Motion.cancel(page);
        if (page.getParent() == content) content.removeView(page);
        if (clean != null) {
            try { clean.run(); } catch (Exception ignored) {}
        }
    }

    /** Pose outgoing + preview pages from one displayed offset (drag). */
    private void posePages(float shown, int width) {
        if (width <= 0) return;
        float p = TabSwipeLogic.previewProgress(shown, width);
        if (currentPage != null) {
            float tx = Math.max(-width, Math.min(width,
                    previewBaseTx + shown));
            currentPage.setTranslationX(mx(tx));
            currentPage.setAlpha(1f - 0.22f * p);
            float scale = 1f - 0.015f * p;
            currentPage.setScaleX(scale);
            currentPage.setScaleY(scale);
        }
        if (previewPage != null) {
            previewPage.setTranslationX(mx(TabSwipeLogic.previewOffsetPx(
                    shown, width, previewDirection)));
            previewPage.setAlpha(TabSwipeLogic.previewAlpha(p));
            float scale = TabSwipeLogic.previewScale(p);
            previewPage.setScaleX(scale);
            previewPage.setScaleY(scale);
        }
    }

    /** Pose both settle pages from the spring offset. */
    private void posePreviewSettle(float pos) {
        int width = Math.max(1, previewSettleWidth);
        float p = TabSwipeLogic.previewProgress(pos, width);
        if (previewSettleOldPage != null) {
            float tx = Math.max(-width, Math.min(width,
                    previewBaseTx + pos));
            previewSettleOldPage.setTranslationX(mx(tx));
            previewSettleOldPage.setAlpha(1f - 0.22f * p);
            float scale = 1f - 0.015f * p;
            previewSettleOldPage.setScaleX(scale);
            previewSettleOldPage.setScaleY(scale);
        }
        if (previewSettleNewPage != null) {
            previewSettleNewPage.setTranslationX(mx(
                    TabSwipeLogic.previewOffsetPx(pos, width,
                            previewSettleDirection)));
            previewSettleNewPage.setAlpha(TabSwipeLogic.previewAlpha(p));
            float scale = TabSwipeLogic.previewScale(p);
            previewSettleNewPage.setScaleX(scale);
            previewSettleNewPage.setScaleY(scale);
        }
    }

    /**
     * Settle commit/cancel from the exact drag pose, seeded with
     * finger velocity. One spring offset drives both pages so
     * they stay adjacent the whole way; watchdog + reduced-motion
     * snap guarantee it can never strand a page mid-pose.
     */
    private void startPreviewSettle(boolean commit, int direction,
                                    int width, float velocityX,
                                    View oldPage, View newPage) {
        Choreographer.getInstance().removeFrameCallback(previewSettleFrame);
        previewSettleRunning = false;
        previewSettleCommit = commit;
        previewSettleDirection = direction;
        previewSettleWidth = Math.max(1, width);
        previewSettleOldPage = oldPage;
        previewSettleNewPage = newPage;
        // V4.3.4: cap seeding at 1.2 widths/s (was 7) so a
        // hard fling can't erase the settle's weight.
        float vel = MotionLogic.cappedSwipeVelocity(velocityX,
                previewSettleWidth);
        previewSettleState = new MotionLogic.State(previewShownOffset, vel);
        if (Motion.reducedMotion(this)) {
            finishPreviewSettle();
            return;
        }
        previewSettleRunning = true;
        previewSettleStartNanos = 0L;
        previewSettleLastNanos = 0L;
        Choreographer.getInstance().postFrameCallback(previewSettleFrame);
    }

    private final Choreographer.FrameCallback previewSettleFrame =
            new Choreographer.FrameCallback() {
        @Override
        public void doFrame(long frameTimeNanos) {
            if (!previewSettleRunning || previewSettleState == null) return;
            try {
                boolean firstFrame = previewSettleStartNanos == 0L;
                if (firstFrame) {
                    previewSettleStartNanos = frameTimeNanos;
                    previewSettleLastNanos = frameTimeNanos;
                }
                float rawDt = (frameTimeNanos - previewSettleLastNanos)
                        / 1e9f;
                previewSettleLastNanos = frameTimeNanos;
                float target = previewSettleCommit
                        ? -previewSettleDirection * previewSettleWidth : 0f;
                // Watchdog: no settle may run unbounded.
                if (frameTimeNanos - previewSettleStartNanos
                        > 1_400_000_000L) {
                    finishPreviewSettle();
                    return;
                }
                // V4.3.5: first frame rawDt is 0 by construction;
                // frameDtSec steps it nominally instead of the
                // old dt==0 snap that teleported every settle.
                // Only real reduce-motion finishes instantly.
                if (Motion.reducedMotion(MainActivity.this)) {
                    finishPreviewSettle();
                    return;
                }
                float dt = MotionLogic.frameDtSec(firstFrame, rawDt,
                        Motion.durationScale(MainActivity.this));
                // Soft weighted SWIPE_SETTLE (V4.3.7 k=120,
                // t90 ~333ms half-drag — perceived travel, not
                // formal settle); commit, fling and cancel all
                // ride this spring (Calendar edge-swipe
                // included, same routes). Drag pose unchanged.
                MotionLogic.step(previewSettleState, target,
                        MotionLogic.SWIPE_SETTLE, dt);
                posePreviewSettle(previewSettleState.pos);
                // Loose tolerance: the soft spring's last ~3px
                // are invisible; snapping there keeps the next
                // swipe unblocked instead of tail-watching.
                if (MotionLogic.settled(previewSettleState.pos,
                        previewSettleState.vel, target, 3f, 120f)) {
                    finishPreviewSettle();
                } else {
                    Choreographer.getInstance()
                            .postFrameCallback(this);
                }
            } catch (Exception e) {
                finishPreviewSettle();
            }
        }
    };

    /** Snap a running settle to its end state (tap/render interrupt). */
    private void finishPreviewSettleIfRunning() {
        if (previewSettleState != null) finishPreviewSettle();
    }

    private void finishPreviewSettle() {
        if (previewSettleState == null) return;
        Choreographer.getInstance().removeFrameCallback(previewSettleFrame);
        previewSettleRunning = false;
        float target = previewSettleCommit
                ? -previewSettleDirection * previewSettleWidth : 0f;
        posePreviewSettle(target);
        View old = previewSettleOldPage;
        View page = previewSettleNewPage;
        boolean commit = previewSettleCommit;
        previewSettleState = null;
        previewSettleOldPage = null;
        previewSettleNewPage = null;
        if (commit) {
            if (page != null) {
                page.setAlpha(1f);
                page.setTranslationX(0f);
                page.setTranslationY(0f);
                page.setScaleX(1f);
                page.setScaleY(1f);
            }
            if (old != null && old != page) {
                Motion.cancel(old);
                content.removeView(old);
            }
            if (fadingOutPage == old) fadingOutPage = null;
            commitInProgress = false;
            previewBaseTx = 0f;
        } else {
            if (old != null) {
                old.setAlpha(1f);
                old.setTranslationX(0f);
                old.setTranslationY(0f);
                old.setScaleX(1f);
                old.setScaleY(1f);
            }
            previewBaseTx = 0f;
            dropPreview(); // removes preview page + runs its cleanup
        }
    }

    /**
     * A new drag grabs the pages mid-cancel-settle: stop the
     * spring where it is (pose continuity via previewBaseTx,
     * captured by the caller) without snapping. Commit settles
     * are never grabbed (swipeEnabled/dock block them).
     */
    private void cancelPreviewSettleForGrab() {
        Choreographer.getInstance().removeFrameCallback(previewSettleFrame);
        previewSettleRunning = false;
        previewSettleState = null;
        previewSettleOldPage = null;
        previewSettleNewPage = null;
    }

    /** Open a sub-screen; Back returns to parentTab. Highlight stays on parentTab. */
    public void openSub(String parentTab, ScreenBuilder b) {
        if (backTab == null) { // leaving a tab page: remember the spot
            boolean same = parentTab.equals(tab) && currentPage != null;
            returnTab = same ? parentTab : null;
            returnScrollY = same ? currentPage.getScrollY() : 0;
            listScrollOf = null;
        } else if (isListPage() && currentPage != null) {
            boolean own = parentTab.equals(tab);
            listScrollOf = own ? parentTab : null;
            listScrollY = own ? currentPage.getScrollY() : 0;
        }
        tab = parentTab;
        backTab = parentTab;
        hideKeyboard();
        ClockScreen.forgetPicked();
        render(b, true, 1, 0, false);
        refreshNav(false);
    }

    /** Rebuild the current screen in place (after data changes). */
    public void rerender() {
        if (builtArabic != CurrencyScreen.arabic()) { // e.g. a backup import
            reopenSettings = "settings".equals(tab);
            recreate();
            return;
        }
        if (currentBuilder != null) render(currentBuilder, false, 0, 0, false);
    }

    public String currentTab() { return tab; }

    /**
     * @param direction  +1 page enters from the right, -1 from the left,
     *                   0 rises from below (or crossfades when crossfade set)
     * @param enterOffsetPx slide-in start offset; 0 = default (25% width, capped)
     */
    private void render(ScreenBuilder b, boolean animate, int direction,
                        int enterOffsetPx, boolean crossfade) {
        // Any direct render supersedes preview/settle state.
        finishPreviewSettleIfRunning();
        dropPreview();
        pendingRenderToken++; // any direct render supersedes a deferred one
        renderGen++;
        commitInProgress = false;
        runCleanup();
        currentBuilder = b;
        LinearLayout root = Ui.column(this);
        pageSky = null;
        cleanup = b.build(this, root);
        View page = Ui.page(this, root);
        applyDockInset(page);
        updateDockVisibility();
        if (pageSky != null) {
            page.setBackground(pageSky);
            page.setTag(pageSky); // marks the page as immersive
            pageSky = null;
        }
        View old = currentPage;
        // Drop any older page still fading under `old` (rapid taps
        // must never stack underlays or leak a stale page).
        if (fadingOutPage != null && fadingOutPage != old) {
            Motion.cancel(fadingOutPage);
            content.removeView(fadingOutPage);
        }
        fadingOutPage = null;
        // v4.2: animated transitions keep the old page underneath
        // until the new one settles — direction-aware slide +
        // crossfade with no blank/background frame. Swipe commits
        // (enterOffsetPx > 0) keep the old page's exit spring
        // running; tap/sub-screen/theme transitions rest it first.
        boolean keepOld = old != null && old != page && (crossfade || animate);
        if (!keepOld) {
            if (old != null) Motion.cancel(old);
            content.removeAllViews();
        } else if (enterOffsetPx <= 0) {
            Motion.cancel(old);
            old.setTranslationX(0f);
            old.setTranslationY(0f);
            old.setAlpha(1f);
            old.setScaleX(1f);
            old.setScaleY(1f);
        }
        content.addView(page, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        currentPage = page;
        applyImmersive(page);
        applyWindowBars();
        final View oldPage = keepOld ? old : null;
        if (keepOld) fadingOutPage = old;
        Runnable dropOld = oldPage == null ? null : () -> {
            if (fadingOutPage == oldPage) fadingOutPage = null;
            content.removeView(oldPage);
        };
        if (crossfade) {
            page.setAlpha(0f);
            Motion.to(page, 1f, Float.NaN, Float.NaN, Float.NaN,
                    MotionLogic.GENTLE, 0L, dropOld);
        } else if (animate && direction != 0) {
            int offset = enterOffsetPx > 0 ? enterOffsetPx
                    : Math.min(Math.round(content.getWidth() * 0.25f), Ui.dp(this, 120));
            if (offset <= 0) offset = Ui.dp(this, 64);
            page.setAlpha(0.25f);
            page.setTranslationX(mx(direction * offset));
            // enterOffsetPx > 0 only from goTabSwipe's fast-fling
            // fallback: that enter is a swipe settle (V4.3 weight,
            // V4.3.2). Tap/sub-screen enters keep SNAPPY speed.
            Motion.to(page, 1f, 0f, Float.NaN, Float.NaN,
                    enterOffsetPx > 0 ? MotionLogic.SWIPE_SETTLE
                            : MotionLogic.SNAPPY, 0L, dropOld);
            Ui.stagger(root);
        } else if (animate) {
            page.setAlpha(0f);
            page.setTranslationY(Ui.dp(this, 16));
            Motion.to(page, 1f, Float.NaN, 0f, Float.NaN,
                    MotionLogic.GENTLE, 0L, dropOld);
            Ui.stagger(root);
        }
    }

    /** Saves the open editor's draft without leaving it (process may die). */
    Runnable draftSaver;

    @Override
    protected void onStop() {
        if (draftSaver != null) draftSaver.run();
        TasksScreen.saveAddDraft(this);
        seenData = dataSnapshot();
        super.onStop();
    }

    private void runCleanup() {
        draftSaver = null;
        if (cleanup != null) {
            try { cleanup.run(); } catch (Exception ignored) {}
            cleanup = null;
        }
    }

    private int tabIndex() {
        return indexOfTab(tab);
    }

    /** Set by a screen's builder to get an edge-to-edge background. */
    void setPageSky(android.graphics.drawable.Drawable sky) {
        pageSky = sky;
    }

    private static boolean isImmersive(View page) {
        return page != null
                && page.getTag() instanceof android.graphics.drawable.Drawable;
    }

    /**
     * Stretch an immersive page over content's safe-area padding, then pad
     * the scroll view by the same amount: the sky is edge-to-edge, content rests
     * clear of the status bar and cutouts, and scrolls past them unclipped.
     */
    private void applyImmersive(View page) {
        if (!isImmersive(page)) return;
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) page.getLayoutParams();
        lp.setMargins(-insetLeft, -insetTop, -insetRight, 0);
        page.setLayoutParams(lp);
        page.setPadding(insetLeft, insetTop, insetRight, 0);
        // Padding only sets where content starts: scrolled content must
        // not be cut off at a hard line under the status bar or cutout.
        ((ViewGroup) page).setClipToPadding(false);
    }

    /**
     * V4.3.2 floating dock: give a page root dockInsetPx of
     * extra bottom padding (on top of its own, captured once)
     * so its last items scroll clear above the dock while the
     * rest of the page scrolls behind the frosted glass. Every
     * screen (5 tabs + sub-screens/editors + swipe preview) is
     * a Ui.page ScrollView built in render()/buildPreview(),
     * so this one hook covers all of them. Calc is the careful
     * case: its root minimum height is the full page height and
     * refitUpper budgets root padding, so the extra inset
     * shrinks its upper region and the keypad lands exactly
     * where it did when the dock sat below the content.
     */
    private void applyDockInset(View page) {
        if (!(page instanceof ViewGroup)) return;
        ViewGroup g = (ViewGroup) page;
        if (g.getChildCount() == 0) return;
        View root = g.getChildAt(0);
        Integer base = pageBaseBottomPad.get(root);
        if (base == null) {
            base = root.getPaddingBottom();
            pageBaseBottomPad.put(root, base);
        }
        root.setPadding(root.getPaddingLeft(), root.getPaddingTop(),
                root.getPaddingRight(), base + pageInsetPx());
    }

    /** Re-apply the inset to every live page (inset changed). */
    private void applyDockInsetToPages() {
        if (content == null) return;
        for (int i = 0; i < content.getChildCount(); i++) {
            applyDockInset(content.getChildAt(i));
        }
    }

    private void buildNav() {
        dockLabelMode = computeDockLabelMode();
        navBar.removeAllViews();
        for (int i = 0; i < TABS.length; i++) {
            final String id = TABS[i][0];
            LinearLayout cell = Ui.column(this);
            cell.setGravity(Gravity.CENTER);
            cell.setClickable(true);
            cell.setFocusable(true);
            final String tabName = "today".equals(id) ? SettingsScreen.t("Today", "اليوم")
                    : "tools".equals(id) ? SettingsScreen.t("Tools", "الأدوات")
                    : SettingsScreen.t("Settings", "الإعدادات");
            cell.setContentDescription(tabName);
            Icons.IconView icon = new Icons.IconView(this, TABS[i][1],
                    Ui.DOCK_UNSELECTED);
            // Icons grow a touch when labels hide, so the dock stays clear.
            int iconSize = Ui.dp(this,
                    dockLabelMode == TabSwipeLogic.DOCK_LABEL_HIDDEN ? 30 : 26);
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(iconSize, iconSize);
            // v4.3: 9dp margin = real 5dp capsule-to-label gap
            // (capsule extends 4dp below the 26dp icon; the old
            // 3dp margin overlapped it by 1dp — LayoutLogic).
            ilp.bottomMargin = Ui.dp(this, LayoutLogic
                    .dockIconLabelMarginDp(dockLabelMode
                            == TabSwipeLogic.DOCK_LABEL_HIDDEN));
            cell.addView(icon, ilp);
            TextView label = Ui.text(this, tabName, 11.5f,
                    Ui.DOCK_UNSELECTED, true);
            Ui.singleLine(label);
            label.setGravity(Gravity.CENTER);
            // No extra font padding: the capsule-to-label gap is
            // the measured 5dp (LayoutLogic), not 5dp + padding.
            label.setIncludeFontPadding(false);
            // Widget text-shadow halo (radius 3, dy 1), alpha
            // raised 0x59->0x80 in V4.3.2: labels now sit over
            // real scrolling content behind the frosted dock.
            label.setShadowLayer(3f, 0f, 1f,
                    isDark ? 0x80000000 : 0x80FFFFFF);
            // v4.1: label is dp-sized and capped in EVERY mode (not
            // just SMALL), so it stays readable and never clips or
            // balloons the capsule whatever the font scale; autosize
            // is the belt-and-braces fit inside the tab cell.
            float labelDp = LayoutLogic.dockLabelSizeDp(
                    Ui.fontScale(this), Ui.widthDp(this));
            label.setTextSize(TypedValue.COMPLEX_UNIT_DIP, labelDp);
            label.setAutoSizeTextTypeUniformWithConfiguration(
                    9, Math.max(10, (int) Math.floor(labelDp)), 1,
                    TypedValue.COMPLEX_UNIT_DIP);
            label.setLayoutParams(Ui.matchWrap());
            if (dockLabelMode == TabSwipeLogic.DOCK_LABEL_HIDDEN) {
                label.setVisibility(View.GONE);
            }
            cell.addView(label);
            navIcons[i] = icon;
            navLabels[i] = label;
            cell.setOnClickListener(v -> {
                if (!id.equals(tab)) Motion.tick(v);
                goTab(id);
            });
            Ui.pressFeedback(cell);
            navBar.addView(cell, new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        }
        // Flexible dock height: label mode decides the minimum content
        // height; the nav-bar inset is added on top by the insets listener.
        // v4.3 top pad rebalances capsule-top vs label-bottom space
        // inside the unchanged dock height (LayoutLogic.dockTopPadDp).
        navBar.setPadding(0, Ui.dp(this, LayoutLogic.dockTopPadDp(
                dockLabelMode == TabSwipeLogic.DOCK_LABEL_HIDDEN)), 0, 0);
        navBar.setMinimumHeight(Ui.dp(this, dockHeightDp()));
        if (navWrap != null && navWrap.getLayoutParams() != null) {
            FrameLayout.LayoutParams navLp = (FrameLayout.LayoutParams)
                    navWrap.getLayoutParams();
            int h = Ui.dp(this, dockHeightDp()) + navBottomInset;
            if (navLp.height != h) {
                navLp.height = h;
                navWrap.setLayoutParams(navLp);
            }
        }
        // Label-mode height feeds the page bottom inset too.
        int inset = Ui.dp(this, dockHeightDp()) + navBottomInset;
        if (dockInsetPx != inset) {
            dockInsetPx = inset;
            applyDockInsetToPages();
        }
        refreshNav(false);
        // Fresh icons aren't laid out yet; re-anchor the capsule
        // to their measured centres once layout lands.
        if (navWrap != null) {
            navWrap.post(() -> {
                if (!pillSpringRunning && !Float.isNaN(pillPosTabs)) {
                    applyPill(pillPosTabs, 0f);
                }
            });
        }
    }

    private void refreshNav(boolean animatePill) {
        refreshNav(animatePill, false);
    }

    /**
     * @param swipeDriven true when a swipe release (commit or
     *        cancel) drives the capsule: its settle runs at
     *        the restored V4.3 weight (PILL_TIME_SCALE_SWIPE
     *        1.18, V4.3.3) in sync with the page SWIPE_SETTLE
     *        spring. Tap-switch passes false and keeps the
     *        exact current capsule speed.
     */
    private void refreshNav(boolean animatePill, boolean swipeDriven) {
        // Colours/icon pop are driven by capsule position in
        // applyPill (so they transition while it slides/follows
        // the finger), not snapped here.
        positionPill(animatePill, swipeDriven);
    }

    /**
     * Move the capsule to the selected tab: spring-settle slide
     * when animate, snap otherwise (first layout, theme/font
     * rebuild, returning from a sub-screen). While a content drag
     * owns the capsule, leave it to the finger.
     */
    private void positionPill(boolean animate) {
        positionPill(animate, false);
    }

    private void positionPill(boolean animate, boolean swipeDriven) {
        if (navWrap == null || navPill == null) return;
        // Synchronous when laid out (v4.1.2): posting delayed the
        // spring start a frame behind the tap + screen build.
        if (navWrap.getWidth() <= 0) {
            navWrap.post(() -> positionPill(animate, swipeDriven));
            return;
        }
        if (Float.isNaN(pillPosTabs)) {
            pillPosTabs = tabIndex();
            pillVelTabs = 0f;
            applyPill(pillPosTabs, 0f);
            return;
        }
        // Gesture owns the capsule mid-drag (content OR dock).
        // v4.2.1: release paths MUST clear their dragging flag
        // before committing (finishDrag/finishDockDrag/springBack/
        // springPill do) — in v4.2 finishDrag committed while
        // dragging was still true (cleared only after dispatch
        // returned), so this guard silently dropped the settle
        // spring and the capsule stuck wherever the finger left
        // it. Tap path never sets dragging, hence tap was fine.
        if ((content != null && content.isDragging())
                || (navWrap != null && navWrap.isDragging())) return;
        if (Motion.reducedMotion(this)) {
            cancelPillAnimator();
            pillPosTabs = tabIndex();
            applyPill(pillPosTabs, 0f);
            return;
        }
        if (animate && (Math.abs(pillPosTabs - tabIndex()) > 0.01f
                || Math.abs(pillVelTabs) > 0.02f)) {
            animatePillTo(tabIndex(), swipeDriven);
        } else if (!pillSpringRunning) {
            cancelPillAnimator();
            pillPosTabs = tabIndex();
            pillVelTabs = 0f;
            applyPill(pillPosTabs, 0f);
        }
    }

    /** Stop the spring (drag taking over, snap, rebuild). */
    private void cancelPillAnimator() {
        if (pillSpringRunning) {
            Choreographer.getInstance().removeFrameCallback(pillFrame);
            pillSpringRunning = false;
        }
        pillVelTabs = 0f;
        pillPopArmed = false;
        pillPopPhase = 1f;
    }

    /**
     * Retargetable spring slide: if already moving, only the
     * target changes — position and velocity carry over, so
     * rapid taps / swipe-then-tap stay fluid instead of
     * restarting a fixed-duration animation from zero velocity
     * (the v4.1 "stuck" feel). Jelly stretch follows velocity.
     */
    private void animatePillTo(final float targetTabs) {
        animatePillTo(targetTabs, false);
    }

    private void animatePillTo(final float targetTabs,
                               boolean swipeDriven) {
        if (navPill == null) return;
        // Set even on retarget: a tap interrupting a swipe
        // settle (or vice versa) adopts the new intent's speed;
        // position/velocity carry over untouched.
        pillTimeScale = swipeDriven
                ? PILL_TIME_SCALE_SWIPE : PILL_TIME_SCALE;
        if (Float.isNaN(pillPosTabs)) pillPosTabs = targetTabs;
        pillTargetTabs = targetTabs;
        if (Motion.reducedMotion(this)
                || LayoutLogic.dockSpringSettled(pillPosTabs, pillVelTabs,
                        targetTabs)) {
            cancelPillAnimator();
            pillPosTabs = targetTabs;
            applyPill(pillPosTabs, 0f);
            return;
        }
        float dist = targetTabs - pillPosTabs;
        pillPopArmed = Math.abs(dist) > 0.3f;
        pillPopPhase = 1f; // retarget cancels any landing pop
        if (!pillSpringRunning) {
            // Velocity feed-forward: fresh taps start with a kick
            // toward the target (instant jelly, crisper arrival).
            // Swipe releases get NO kick and a clamped handoff
            // velocity (V4.3.4): the kick + uncapped finger
            // velocity made the capsule race ahead of the page.
            if (swipeDriven) {
                pillVelTabs = Math.max(-2.5f,
                        Math.min(2.5f, pillVelTabs));
            } else if (Math.abs(pillVelTabs) < 0.5f) {
                pillVelTabs += Math.signum(dist)
                        * Math.min(3f, 1.2f * Math.abs(dist));
            }
            pillSpringRunning = true;
            pillLastFrameNanos = 0L;
            Choreographer.getInstance().postFrameCallback(pillFrame);
        }
    }

    private final Choreographer.FrameCallback pillFrame =
            new Choreographer.FrameCallback() {
        @Override
        public void doFrame(long frameTimeNanos) {
            if (!pillSpringRunning) return;
            float rawDt = pillLastFrameNanos == 0L ? 1f / 60f
                    : (frameTimeNanos - pillLastFrameNanos) / 1e9f;
            pillLastFrameNanos = frameTimeNanos;
            if (pillPopPhase < 1f) {
                // Landing pop on the target icon (~220ms sine bump,
                // applied in applyPill); capsule already at rest.
                pillPopPhase = Math.min(1f,
                        pillPopPhase + rawDt / 0.22f);
                applyPill(pillPosTabs, 0f);
                if (pillPopPhase < 1f) {
                    Choreographer.getInstance().postFrameCallback(this);
                } else {
                    pillSpringRunning = false;
                }
                return;
            }
            float dt = MotionLogic.scaledDt(rawDt * pillTimeScale,
                    Motion.durationScale(MainActivity.this));
            if (dt == 0f) { // reduce-motion turned on mid-flight
                pillSpringRunning = false;
                pillPosTabs = pillTargetTabs;
                pillVelTabs = 0f;
                applyPill(pillPosTabs, 0f);
                return;
            }
            float[] next = LayoutLogic.dockSpringStep(
                    pillPosTabs, pillVelTabs, pillTargetTabs, dt);
            pillPosTabs = next[0];
            pillVelTabs = next[1];
            if (LayoutLogic.dockSpringSettled(pillPosTabs, pillVelTabs,
                    pillTargetTabs)) {
                pillPosTabs = pillTargetTabs;
                pillVelTabs = 0f;
                if (pillPopArmed) {
                    pillPopArmed = false;
                    pillPopPhase = 0f;
                    applyPill(pillPosTabs, 0f);
                    Choreographer.getInstance().postFrameCallback(this);
                    return;
                }
                pillSpringRunning = false;
                applyPill(pillPosTabs, 0f);
                return;
            }
            applyPill(pillPosTabs,
                    LayoutLogic.jellyFromVelocity(pillVelTabs));
            Choreographer.getInstance().postFrameCallback(this);
        }
    };

    /**
     * Render the capsule at a tab-unit position with jelly travel
     * (0 at rest, 1 mid-flight), and transition every tab's icon
     * colour/pop and label colour by its selection weight. Capsule
     * size is fixed (LayoutLogic) — identical for every tab and
     * font scale, centred on the icon, label below it.
     */
    private void applyPill(float posTabs, float travel) {
        if (navWrap == null || navPill == null) return;
        int width = navWrap.getWidth() - navWrap.getPaddingLeft()
                - navWrap.getPaddingRight();
        if (width <= 0) return;
        float density = getResources().getDisplayMetrics().density;
        float tabWDp = width / density / TABS.length;
        boolean hidden = dockLabelMode == TabSwipeLogic.DOCK_LABEL_HIDDEN;
        int pillW = Ui.dp(this, LayoutLogic.dockPillWidthDp(tabWDp));
        int pillH = Ui.dp(this, LayoutLogic.dockPillHeightDp(hidden));
        FrameLayout.LayoutParams lp =
                (FrameLayout.LayoutParams) navPill.getLayoutParams();
        if (lp.width != pillW || lp.height != pillH
                || lp.topMargin != 0 || lp.leftMargin != 0) {
            lp.width = pillW;
            lp.height = pillH;
            lp.topMargin = 0;
            lp.leftMargin = 0;
            lp.gravity = Gravity.TOP | Gravity.LEFT;
            navPill.setLayoutParams(lp);
        }
        // v4.1.2 exact centring: anchor to each icon's REAL
        // laid-out centre (+ per-glyph optical offset), not an
        // estimate from label size — the estimate drifted with
        // font scale / label metrics and left icons visibly
        // off-centre in the capsule. Translation only, no
        // per-frame layout.
        float iconDp = hidden ? 30f : 26f;
        float[] cx = new float[TABS.length];
        float[] cy = new float[TABS.length];
        boolean measured = true;
        for (int i = 0; i < TABS.length; i++) {
            View icon = navIcons[i];
            if (icon == null || icon.getWidth() <= 0
                    || !(icon.getParent() instanceof View)) {
                measured = false;
                break;
            }
            View cell = (View) icon.getParent();
            // icon -> cell -> navBar -> navWrap coordinates.
            float x = navBar.getLeft() + cell.getLeft() + icon.getLeft()
                    + icon.getWidth() / 2f
                    + LayoutLogic.dockGlyphOffsetXDp(GLYPH_SLOT[i], iconDp) * density;
            float y = navBar.getTop() + cell.getTop() + icon.getTop()
                    + icon.getHeight() / 2f
                    + LayoutLogic.dockGlyphOffsetYDp(GLYPH_SLOT[i], iconDp) * density;
            cx[i] = x;
            cy[i] = y;
        }
        float centerX, centerY;
        if (measured) {
            centerX = LayoutLogic.interpCenter(cx, posTabs);
            centerY = LayoutLogic.interpCenter(cy, posTabs);
        } else {
            // Pre-layout fallback: even tab geometry, icon row
            // centred in the dock content height.
            float tabW = width / (float) TABS.length;
            centerX = navWrap.getPaddingLeft()
                    + (posTabs + 0.5f) * tabW;
            int availH = navWrap.getHeight() - navWrap.getPaddingBottom();
            if (availH <= 0) availH = Ui.dp(this, dockHeightDp());
            // v4.3 stack: icon centre sits ~10dp above dock centre
            // (9dp icon-label margin + 4dp top pad, LayoutLogic).
            centerY = availH / 2f - (hidden ? 0 : Ui.dp(this, 10));
        }
        // Pill layout origin sits inside navWrap padding; centres
        // above are in navWrap coordinates.
        navPill.setTranslationX(centerX - pillW / 2f
                - navWrap.getPaddingLeft());
        navPill.setTranslationY(centerY - pillH / 2f
                - navWrap.getPaddingTop());
        float jelly = Math.max(travel, LayoutLogic.pillTravel(posTabs)
                * (pillSpringRunning ? 1f : 0.7f));
        navPill.setPivotX(pillW / 2f);
        navPill.setPivotY(pillH / 2f);
        navPill.setScaleX(LayoutLogic.jellyScaleX(jelly));
        navPill.setScaleY(LayoutLogic.jellyScaleY(jelly));
        for (int i = 0; i < TABS.length; i++) {
            float w = LayoutLogic.pillWeight(posTabs, i);
            if (navIcons[i] instanceof Icons.IconView) {
                // V4.3.2 contrast: unselected MUTED (was FAINT,
                // washed over busy content), selected the
                // brighter/deeper DOCK_SELECTED (was TEAL,
                // washed inside the capsule).
                ((Icons.IconView) navIcons[i]).setColor(
                        LayoutLogic.lerpColor(Ui.DOCK_UNSELECTED,
                                Ui.DOCK_SELECTED, w));
                // Selected-only stroke weight (V4.3.6): unselected
                // stays the thin 1.35 units the owner approved; the
                // icon inside the capsule firms up to 1.70 so it
                // reads at a glance over the glass.
                ((Icons.IconView) navIcons[i]).setStrokeUnits(
                        Icons.STROKE_UNITS + 0.35f * w);
            }
            if (navIcons[i] != null) {
                // Pop pivot pinned to icon centre so scaling can
                // never shift the glyph inside the capsule. Cell
                // pivot pinned to its centre too, so the press
                // micro-scale (Ui.pressFeedback, whole cell) shrinks
                // symmetrically and capsule centring (anchored to
                // laid-out icon centres) is unaffected.
                navIcons[i].setPivotX(navIcons[i].getWidth() / 2f);
                navIcons[i].setPivotY(navIcons[i].getHeight() / 2f);
                if (navIcons[i].getParent() instanceof View) {
                    View cell = (View) navIcons[i].getParent();
                    if (cell.getWidth() > 0) {
                        cell.setPivotX(cell.getWidth() / 2f);
                        cell.setPivotY(cell.getHeight() / 2f);
                    }
                }
                float sc = LayoutLogic.dockIconScale(w);
                if (pillPopPhase < 1f
                        && i == Math.round(pillTargetTabs)) {
                    sc *= 1f + 0.055f * (float) Math.sin(
                            Math.PI * pillPopPhase);
                }
                navIcons[i].setScaleX(sc);
                navIcons[i].setScaleY(sc);
            }
            if (navLabels[i] != null) {
                navLabels[i].setTextColor(
                        LayoutLogic.lerpColor(Ui.DOCK_UNSELECTED,
                                Ui.TEXT, w));
            }
        }
    }

    private void hideKeyboard() {
        try {
            InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (imm != null && getCurrentFocus() != null) {
                imm.hideSoftInputFromWindow(getCurrentFocus().getWindowToken(), 0);
            }
        } catch (Exception ignored) {}
    }

    // ---- Shared helpers for screens ----

    private Toast lastToast;
    private String lastToastMsg;
    private long lastToastAt;

    /** Single-toast policy: never stack/spam; identical repeats are dropped. */
    public void toast(String msg) {
        long now = System.currentTimeMillis();
        if (msg != null && msg.equals(lastToastMsg) && now - lastToastAt < 1600) return;
        if (lastToast != null) lastToast.cancel();
        lastToastMsg = msg;
        lastToastAt = now;
        lastToast = Toast.makeText(this, msg, Toast.LENGTH_SHORT);
        lastToast.show();
    }

    public void copyText(String label, String text) {
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) {
            cm.setPrimaryClip(ClipData.newPlainText(label, text));
            toast(SettingsScreen.t("Copied to clipboard", "تم النسخ إلى الحافظة"));
        } else {
            toast(SettingsScreen.t("Clipboard unavailable", "الحافظة غير متاحة"));
        }
    }

    public void shareText(String text) {
        Intent i = new Intent(Intent.ACTION_SEND);
        i.setType("text/plain");
        i.putExtra(Intent.EXTRA_TEXT, text);
        startActivity(Intent.createChooser(i, SettingsScreen.t("Share via", "مشاركة عبر")));
    }

    public void confirm(String title, String msg, Runnable onYes) {
        confirm(title, msg, SettingsScreen.t("Delete", "حذف"), onYes);
    }

    /** Confirm dialog; destructive styling when the positive label is Delete. */
    public void confirm(String title, String msg, String positive, Runnable onYes) {
        GlassDialog.confirm(this, title, msg, positive,
                "Delete".equals(positive) || "حذف".equals(positive), onYes);
    }

    public static String dateKey(Calendar c) {
        return String.format(Locale.US, "%04d-%02d-%02d",
                c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH));
    }

    public static String todayKey() {
        return dateKey(Calendar.getInstance());
    }

    public static String prettyDate(Calendar c) {
        // Arabic month and day names, Western digits like the rest of the app.
        Locale locale = CurrencyScreen.arabic()
                ? Locale.forLanguageTag("ar-u-nu-latn") : Locale.ENGLISH;
        return new SimpleDateFormat("EEEE, d MMMM yyyy", locale).format(c.getTime());
    }

    // ---- Swipe between main tabs ----

    /**
     * Swipe is live only on dock tab roots (Today, Tools, Settings).
     */
    private boolean swipeEnabled() {
        // V4.4: no tab-swipe while editing Today tiles (drag owns
        // the gesture; confirmed swipe timings untouched otherwise).
        return backTab == null && currentPage != null && !commitInProgress
                && !TodayScreen.isEditing();
    }

    /** Views that own horizontal gestures / text selection: never swipe off them. */
    private boolean isSwipeBlockedView(View v) {
        if (v instanceof EditText || v instanceof GraphView
                || v instanceof HorizontalScrollView || v instanceof SeekBar) {
            return true;
        }
        if ("no-tab-swipe".equals(v.getTag())) return true;
        return v.getClass().getSimpleName().contains("Slider");
    }

    /**
     * Hit-test the hierarchy at a point (in v's coordinates): blocked if the
     * topmost view under the finger, or any ancestor of it, is swipe-blocked.
     */
    private boolean hitTestBlocked(View v, float x, float y) {
        if (v.getVisibility() != View.VISIBLE) return false;
        if (v == previewPage) return false; // preview never blocks/steals
        if (isSwipeBlockedView(v)) return true;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = g.getChildCount() - 1; i >= 0; i--) {
                View child = g.getChildAt(i);
                if (child.getVisibility() != View.VISIBLE) continue;
                float cx = x + g.getScrollX() - child.getLeft() - child.getTranslationX();
                float cy = y + g.getScrollY() - child.getTop() - child.getTranslationY();
                if (cx >= 0 && cx < child.getWidth()
                        && cy >= 0 && cy < child.getHeight()) {
                    return hitTestBlocked(child, cx, cy);
                }
            }
        }
        return false;
    }

    /**
     * Content container that finger-follows horizontal drags between tabs.
     * Intercepts only after a horizontal direction lock, so vertical
     * ScrollViews keep their gestures untouched (they also get ACTION_CANCEL
     * when we do intercept, which resets press feedback on cards).
     */
    private final class SwipeFrameLayout extends BlurTarget {
        private final int touchSlop;
        private float downX;
        private float downY;
        private int activePointerId = -1;
        private boolean dragging = false;
        private boolean blocked = true;
        private VelocityTracker tracker;
        private float dragBaseTx = 0f;
        private float pillAnchorPos = Float.NaN;

        SwipeFrameLayout(Context c) {
            super(c);
            touchSlop = ViewConfiguration.get(c).getScaledTouchSlop();
        }

        boolean isDragging() { return dragging; }

        @Override
        public boolean dispatchTouchEvent(MotionEvent ev) {
            try {
                if (ev.getActionMasked() == MotionEvent.ACTION_DOWN) begin(ev);
                if (tracker != null) tracker.addMovement(ev);
                boolean handled = super.dispatchTouchEvent(ev);
                int action = ev.getActionMasked();
                if (action == MotionEvent.ACTION_UP
                        || action == MotionEvent.ACTION_CANCEL) {
                    endGesture();
                }
                return handled;
            } catch (Exception e) {
                // Gesture code must never crash the shell.
                try { springBack(); } catch (Exception ignored) {}
                endGesture();
                return true;
            }
        }

        private void begin(MotionEvent ev) {
            if (tracker != null) { tracker.recycle(); tracker = null; }
            tracker = VelocityTracker.obtain();
            downX = ev.getX();
            downY = ev.getY();
            activePointerId = ev.getPointerId(0);
            dragging = false;
            swipeReleaseVelocityX = 0f;
            blocked = !swipeEnabled() || hitTestBlocked(this, downX, downY);
        }

        private void endGesture() {
            if (tracker != null) { tracker.recycle(); tracker = null; }
            dragging = false;
            blocked = true;
            activePointerId = -1;
        }

        @Override
        public boolean onInterceptTouchEvent(MotionEvent ev) {
            if (dragging) return true;
            if (blocked) return false;
            switch (ev.getActionMasked()) {
                case MotionEvent.ACTION_MOVE: {
                    TabSwipeLogic.Lock lock = lockFor(ev);
                    if (lock == TabSwipeLogic.Lock.HORIZONTAL) {
                        startDrag(ev);
                        return true;
                    }
                    if (lock == TabSwipeLogic.Lock.VERTICAL) blocked = true;
                    return false;
                }
                case MotionEvent.ACTION_POINTER_DOWN:
                    blocked = true; // multi-touch: no swipe this gesture
                    return false;
                default:
                    return false;
            }
        }

        @Override
        public boolean onTouchEvent(MotionEvent ev) {
            switch (ev.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    return !blocked;
                case MotionEvent.ACTION_MOVE: {
                    if (blocked) return false;
                    if (!dragging) {
                        TabSwipeLogic.Lock lock = lockFor(ev);
                        if (lock == TabSwipeLogic.Lock.VERTICAL) {
                            blocked = true;
                            return false;
                        }
                        if (lock == TabSwipeLogic.Lock.NONE) return true;
                        startDrag(ev);
                    }
                    updateDrag(ev);
                    return true;
                }
                case MotionEvent.ACTION_UP:
                    if (dragging) finishDrag(ev);
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    if (dragging) springBack();
                    return true;
                case MotionEvent.ACTION_POINTER_DOWN:
                    if (dragging) springBack();
                    blocked = true;
                    return true;
                case MotionEvent.ACTION_POINTER_UP:
                    if (ev.getPointerId(ev.getActionIndex()) == activePointerId) {
                        if (dragging) springBack();
                        blocked = true;
                    }
                    return true;
                default:
                    return false;
            }
        }

        private TabSwipeLogic.Lock lockFor(MotionEvent ev) {
            int idx = ev.findPointerIndex(activePointerId);
            if (idx < 0) return TabSwipeLogic.Lock.VERTICAL;
            return TabSwipeLogic.lockDirection(
                    ev.getX(idx) - downX, ev.getY(idx) - downY, touchSlop);
        }

        private float dragDx(MotionEvent ev) {
            int idx = ev.findPointerIndex(activePointerId);
            return idx < 0 ? 0f : mx(ev.getX(idx) - downX);
        }

        private int pageWidth() {
            if (currentPage != null && currentPage.getWidth() > 0) {
                return currentPage.getWidth();
            }
            return Math.max(1, getWidth() - getPaddingLeft() - getPaddingRight());
        }

        private void startDrag(MotionEvent ev) {
            dragging = true;
            // Grabbing mid-cancel-settle: stop the spring in place,
            // discard its preview; this drag builds its own.
            cancelPreviewSettleForGrab();
            dropPreview();
            swipeReleaseVelocityX = 0f;
            if (fadingOutPage != null) {
                Motion.cancel(fadingOutPage);
                removeView(fadingOutPage);
                fadingOutPage = null;
            }
            if (currentPage != null) {
                Motion.cancel(currentPage);
                dragBaseTx = mx(currentPage.getTranslationX());
            } else {
                dragBaseTx = 0f;
            }
            previewBaseTx = dragBaseTx;
            if (navPill != null) {
                cancelPillAnimator();
                pillAnchorPos = Float.isNaN(pillPosTabs)
                        ? tabIndex() : pillPosTabs;
            }
            // Build the preview early: schedule it on this very
            // direction-lock move and pose both pages now, so the
            // incoming page is live from the first drag frame.
            float dx = dragDx(ev);
            int width = pageWidth();
            float shown = displayedDragOffset(dx, width);
            updatePreviewDrag(dx, shown, width);
            posePages(shown, width);
            dragPill(shown, width);
        }

        private void updateDrag(MotionEvent ev) {
            if (currentPage == null) return;
            float dx = dragDx(ev);
            int width = pageWidth();
            // Past the first/last tab: elastic rubber-band, no
            // preview. Toward a neighbour both pages track the
            // finger 1:1, exactly adjacent (v4.3 preview; this
            // route also serves Calendar edge swipes).
            float shown = displayedDragOffset(dx, width);
            updatePreviewDrag(dx, shown, width);
            posePages(shown, width);
            // Capsule follows the DISPLAYED offset, so it
            // rubber-bands at the ends in sync with the page.
            dragPill(shown, width);
        }

        /** Capsule tracks the finger toward the neighbouring tab. */
        private void dragPill(float dx, int width) {
            if (navPill == null || Float.isNaN(pillAnchorPos)
                    || width <= 0) return;
            // Direct function of swipe progress (LayoutLogic,
            // shared with dock route); jelly follows finger
            // velocity as well as mid-tab travel.
            pillPosTabs = LayoutLogic.pillPosForDrag(
                    pillAnchorPos, dx, width, TABS.length);
            float jelly = LayoutLogic.pillTravel(pillPosTabs);
            if (tracker != null) {
                tracker.computeCurrentVelocity(1000);
                jelly = Math.max(jelly, LayoutLogic.jellyFromVelocity(
                        LayoutLogic.pillVelForRelease(
                                mx(tracker.getXVelocity(activePointerId)),
                                width)));
            }
            applyPill(pillPosTabs, jelly);
        }

        private void finishDrag(MotionEvent ev) {
            float dx = dragDx(ev);
            float velocityX = 0f;
            if (tracker != null) {
                tracker.computeCurrentVelocity(1000);
                velocityX = mx(tracker.getXVelocity(activePointerId));
            }
            int width = pageWidth();
            int idx = ev.findPointerIndex(activePointerId);
            float dy = idx < 0 ? 0f : ev.getY(idx) - downY;
            // ~350dp/s fling, density-scaled into px/s for the pure logic.
            TabSwipeLogic.Decision decision = TabSwipeLogic.decide(
                    dx, velocityX, width, tabIndex(), TABS.length,
                    Ui.dp(MainActivity.this, 350));
            if (decision == TabSwipeLogic.Decision.SPRING_BACK
                    && MotionLogic.flingCommits(dx, velocityX,
                            TabSwipeLogic.COMMIT_FRACTION * width)
                    && ((dx < 0f && tabIndex() < TABS.length - 1)
                            || (dx > 0f && tabIndex() > 0))) {
                // Decisive fling the density-scaled threshold
                // missed; ends still never wrap.
                decision = dx < 0f
                        ? TabSwipeLogic.Decision.COMMIT_NEXT
                        : TabSwipeLogic.Decision.COMMIT_PREV;
            }
            // v4.2.1 ownership handoff: gesture ends HERE, before
            // commit/spring-back. Clearing dragging only in
            // dispatchTouchEvent (after this returns) made
            // positionPill's drag guard drop the settle spring on
            // commit — capsule stuck mid-switch. Hand finger
            // velocity to the capsule spring either way.
            dragging = false;
            pillVelTabs = LayoutLogic.pillVelForRelease(velocityX, width);
            // v4.3: settle starts from the exact release pose with
            // finger velocity (preview adopt / cancel slide-out).
            previewShownOffset = displayedDragOffset(dx, width);
            previewWidthPx = width;
            swipeReleaseVelocityX = velocityX;
            if (decision == TabSwipeLogic.Decision.SPRING_BACK) {
                springBack();
                return;
            }
            int direction = decision == TabSwipeLogic.Decision.COMMIT_NEXT ? 1 : -1;
            int target = TabSwipeLogic.targetIndex(tabIndex(), decision, TABS.length);
            commitSwipe(TABS[target][0], direction, width);
        }

        private void springBack() {
            dragging = false; // gesture over: spring owns capsule
            animatePillTo(tabIndex(), true); // cancel settle synced (V4.3.4)
            if (previewPage != null) {
                // Slide both pages back together from the drag
                // pose; preview is discarded at settle end.
                startPreviewSettle(false, previewDirection,
                        previewWidthPx, swipeReleaseVelocityX,
                        currentPage, previewPage);
            } else {
                dropPreview(); // invalidate any scheduled build
                if (currentPage != null) {
                    Motion.to(currentPage, 1f, 0f, 0f, 1f,
                            MotionLogic.SWIPE_SETTLE);
                }
            }
        }

        /**
         * Commit a swipe. v4.3: with a live preview for the
         * target, goTabSwipe adopts it and settles both pages
         * from the drag pose. Without one (fast fling beat the
         * deferred build), spring the old page out and swap via
         * the deferred render exactly as v4.2 did.
         */
        private void commitSwipe(final String targetTab, final int direction, int width) {
            final View page = currentPage;
            if (page == null || (previewPage != null
                    && previewTarget == indexOfTab(targetTab))) {
                goTabSwipe(targetTab, direction);
                return;
            }
            commitInProgress = true;
            fadingOutPage = page; // render() adopts + drops it
            Motion.to(page, 0.3f, mx(-direction * width), 0f, 1f,
                    MotionLogic.SWIPE_SETTLE);
            goTabSwipe(targetTab, direction);
        }
    }

    /**
     * Bottom dock container: a horizontal drag on the dock itself switches
     * tabs (same sign convention as content swipe: drag left = next tab),
     * everywhere including Calendar and sub-screens. Intercepts only after
     * a horizontal direction lock past touch slop, so tap selection on the
     * cells is untouched; the pill follows the finger while dragging.
     */
    private final class DockFrameLayout extends FrameLayout {
        private final int touchSlop;
        private float downX;
        private float downY;
        private int activePointerId = -1;
        private boolean dragging = false;
        private boolean blocked = true;
        private VelocityTracker tracker;
        private float pillAnchorPos = Float.NaN;

        DockFrameLayout(Context c) {
            super(c);
            touchSlop = ViewConfiguration.get(c).getScaledTouchSlop();
        }

        boolean isDragging() { return dragging; }

        @Override
        public boolean dispatchTouchEvent(MotionEvent ev) {
            try {
                if (ev.getActionMasked() == MotionEvent.ACTION_DOWN) {
                    if (tracker != null) { tracker.recycle(); tracker = null; }
                    tracker = VelocityTracker.obtain();
                    downX = ev.getX();
                    downY = ev.getY();
                    activePointerId = ev.getPointerId(0);
                    dragging = false;
                    swipeReleaseVelocityX = 0f;
                    blocked = commitInProgress;
                }
                if (tracker != null) tracker.addMovement(ev);
                boolean handled = super.dispatchTouchEvent(ev);
                int action = ev.getActionMasked();
                if (action == MotionEvent.ACTION_UP
                        || action == MotionEvent.ACTION_CANCEL) {
                    if (tracker != null) { tracker.recycle(); tracker = null; }
                    dragging = false;
                    blocked = true;
                    activePointerId = -1;
                }
                return handled;
            } catch (Exception e) {
                // Gesture code must never crash the shell.
                try { springPill(); } catch (Exception ignored) {}
                dragging = false;
                blocked = true;
                return true;
            }
        }

        @Override
        public boolean onInterceptTouchEvent(MotionEvent ev) {
            if (dragging) return true;
            if (blocked) return false;
            switch (ev.getActionMasked()) {
                case MotionEvent.ACTION_MOVE: {
                    int idx = ev.findPointerIndex(activePointerId);
                    if (idx < 0) return false;
                    TabSwipeLogic.Lock lock = TabSwipeLogic.lockDirection(
                            ev.getX(idx) - downX, ev.getY(idx) - downY, touchSlop);
                    if (lock == TabSwipeLogic.Lock.HORIZONTAL) {
                        dragging = true;
                        // v4.3: dock drag previews pages too; grab
                        // mid-cancel-settle like the content route.
                        cancelPreviewSettleForGrab();
                        dropPreview();
                        swipeReleaseVelocityX = 0f;
                        if (fadingOutPage != null
                                && fadingOutPage != currentPage) {
                            Motion.cancel(fadingOutPage);
                            content.removeView(fadingOutPage);
                            fadingOutPage = null;
                        }
                        if (currentPage != null) {
                            Motion.cancel(currentPage);
                            previewBaseTx = mx(currentPage.getTranslationX());
                        } else {
                            previewBaseTx = 0f;
                        }
                        if (navPill != null) {
                            cancelPillAnimator();
                            pillAnchorPos = Float.isNaN(pillPosTabs)
                                    ? tabIndex() : pillPosTabs;
                        }
                        // Schedule preview on the lock move itself.
                        float dx = mx(ev.getX(idx) - downX);
                        int pageWidth = contentPageWidth();
                        float shown = displayedDragOffset(dx, pageWidth);
                        updatePreviewDrag(dx, shown, pageWidth);
                        posePages(shown, pageWidth);
                        return true;
                    }
                    if (lock == TabSwipeLogic.Lock.VERTICAL) blocked = true;
                    return false;
                }
                case MotionEvent.ACTION_POINTER_DOWN:
                    blocked = true; // multi-touch: no dock swipe this gesture
                    return false;
                default:
                    return false;
            }
        }

        @Override
        public boolean onTouchEvent(MotionEvent ev) {
            switch (ev.getActionMasked()) {
                case MotionEvent.ACTION_MOVE:
                    if (dragging) dragPill(ev);
                    return true;
                case MotionEvent.ACTION_UP:
                    if (dragging) finishDockDrag(ev);
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    if (dragging) springPill();
                    return true;
                case MotionEvent.ACTION_POINTER_DOWN:
                    if (dragging) springPill();
                    blocked = true;
                    return true;
                default:
                    return super.onTouchEvent(ev);
            }
        }

        private int navContentWidth() {
            return Math.max(1, getWidth() - getPaddingLeft() - getPaddingRight());
        }

        private void dragPill(MotionEvent ev) {
            if (navPill == null || Float.isNaN(pillAnchorPos)) return;
            int idx = ev.findPointerIndex(activePointerId);
            if (idx < 0) return;
            float dx = mx(ev.getX(idx) - downX);
            // Same shared mapping as content route (v4.2.1).
            int width = navContentWidth();
            pillPosTabs = LayoutLogic.pillPosForDrag(
                    pillAnchorPos, dx, width, TABS.length);
            float jelly = LayoutLogic.pillTravel(pillPosTabs);
            if (tracker != null) {
                tracker.computeCurrentVelocity(1000);
                jelly = Math.max(jelly, LayoutLogic.jellyFromVelocity(
                        LayoutLogic.pillVelForRelease(
                                mx(tracker.getXVelocity(activePointerId)),
                                width)));
            }
            applyPill(pillPosTabs, jelly);
            // v4.3: pages follow the dock drag with live preview,
            // same adjacency/pose as the content route.
            int pageWidth = contentPageWidth();
            float shown = displayedDragOffset(dx, pageWidth);
            updatePreviewDrag(dx, shown, pageWidth);
            posePages(shown, pageWidth);
        }

        private void finishDockDrag(MotionEvent ev) {
            int idx = ev.findPointerIndex(activePointerId);
            float dx = idx < 0 ? 0f : mx(ev.getX(idx) - downX);
            float dy = idx < 0 ? 0f : ev.getY(idx) - downY;
            float velocityX = 0f;
            if (tracker != null) {
                tracker.computeCurrentVelocity(1000);
                velocityX = mx(tracker.getXVelocity(activePointerId));
            }
            TabSwipeLogic.Decision decision = TabSwipeLogic.decideDock(
                    dx, dy, velocityX, navContentWidth(), tabIndex(),
                    TABS.length, Ui.dp(MainActivity.this, 350),
                    Ui.dp(MainActivity.this, 40));
            // Ownership handoff before commit/spring (v4.2.1,
            // same as content route) + finger velocity.
            dragging = false;
            pillVelTabs = LayoutLogic.pillVelForRelease(
                    velocityX, navContentWidth());
            // v4.3 settle seed: exact release pose + velocity.
            previewWidthPx = contentPageWidth();
            previewShownOffset = displayedDragOffset(dx, previewWidthPx);
            swipeReleaseVelocityX = velocityX;
            if (decision == TabSwipeLogic.Decision.SPRING_BACK) {
                springPill();
                return;
            }
            int direction = decision == TabSwipeLogic.Decision.COMMIT_NEXT ? 1 : -1;
            int target = TabSwipeLogic.targetIndex(tabIndex(), decision, TABS.length);
            goTabSwipe(TABS[target][0], direction);
        }

        private void springPill() {
            dragging = false; // gesture over: spring owns capsule
            animatePillTo(tabIndex(), true); // cancel settle synced (V4.3.4)
            if (previewPage != null) {
                startPreviewSettle(false, previewDirection,
                        previewWidthPx, swipeReleaseVelocityX,
                        currentPage, previewPage);
            } else {
                dropPreview(); // invalidate any scheduled build
                if (currentPage != null
                        && Math.abs(currentPage.getTranslationX()) > 0.5f) {
                    Motion.to(currentPage, 1f, 0f, 0f, 1f,
                            MotionLogic.SWIPE_SETTLE);
                }
            }
        }
    }
}
