package com.ahmed.zenallinone;

import android.app.Dialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Calculator module (Orbit v3): Basic | Scientific | Solve | Graph.
 *
 * Layout: Basic/Scientific (V4.4.6) are plain flow too: pinned
 * history header, the history rows that fit the plan budget
 * (rest behind Show-all, expanding in flow), a flex spacer, then
 * display + budget-fitted keypad. The old nested budgeted history
 * ScrollView painted rows over the display/keypad on the owner's
 * device even after V4.4.5's elevation/clipping fix, so the
 * nested region is gone — sequential children cannot overlap.
 * Solve/Graph (v4.1.1) are plain
 * vertical flow inside the outer page ScrollView: every section and
 * the keypad are wrap_content children of root in order, no nested
 * scroll region, no weight spacer, no height budget, clipping on
 * everywhere — overlap is structurally impossible. (v4.1's nested
 * budgeted upper ScrollView still overlapped on the owner's device and
 * squeezed the graph plot to ~120dp.) Chip rows fade at the edge
 * instead of hard-cutting. The display
 * is a Canvas-rendered structured
 * expression ({@link MathView} over {@link MathExpr}): superscript
 * exponents, √ with vinculum, stacked fractions, π/e glyphs, a blinking
 * cursor, tap-to-place editing and ←/→ arrow navigation in every mode.
 */
public final class CalcScreen {
    private CalcScreen() {}

    private static final int MODE_BASIC = 0, MODE_SCI = 1, MODE_SOLVE = 2, MODE_GRAPH = 3;
    private static int mode = MODE_BASIC;
    private static final MathExpr calcExpr = new MathExpr();
    private static final MathExpr solveExpr = MathExpr.parse("x^2 − 5x + 6 = 0");
    private static final MathExpr graphExpr = MathExpr.parse("sin(x)");
    private static String lastEquation = "";
    private static boolean justEvaluated = false;
    private static boolean degrees = true;
    private static boolean degreesLoaded = false;
    private static boolean inv = false;
    private static String solveOutcome = null;
    private static boolean solveIsError = false;
    private static String graphCaption = null;
    private static double savedXMin = -10, savedXMax = 10;
    private static double savedYMin = -5, savedYMax = 5;
    private static boolean savedYAuto = true;
    private static boolean animateNext = false;
    private static boolean historyExpanded = false; // V4.4.6 Show-all
    private static int animateDir = 1; // mode-switch slide direction
    private static GraphView currentGraph = null;

    public static void open(MainActivity a, String parent) {
        a.openSub(parent, CalcScreen::build);
    }

    public static Runnable build(final MainActivity a, LinearLayout root) {
        if (!degreesLoaded) {
            degrees = a.store.getBool("calc_degrees", true);
            degreesLoaded = true;
        }
        // Tighter page padding than the generic Ui.page default
        // (22/30dp vertical): the keypad needs every dp at large
        // font, and the budget in CalcLayoutLogic assumes 10+10.
        root.setPadding(Ui.dp(a, 16), Ui.dp(a, 10),
                Ui.dp(a, 16), Ui.dp(a, 10));
        // Ui.page disables clipping on the page+root for glass
        // shadows; re-enable it here so nothing in this stack can
        // ever draw over a sibling region or the dock.
        root.setClipChildren(true);
        root.setClipToPadding(true);
        // Fill the viewport so the keypad sits at the bottom and the
        // scrollable upper region absorbs spare height.
        root.post(() -> {
            if (root.getParent() instanceof View) {
                int parentH = ((View) root.getParent()).getHeight();
                if (parentH > 0) root.setMinimumHeight(parentH);
            }
        });
        final CalcLayoutLogic.Plan plan =
                CalcLayoutLogic.plan(mode, fontScale(a),
                        // the 44dp Back row is up to 16dp taller than a bare title
                        Math.max(0, availDp(a) - 16));

        LinearLayout titleRow = Ui.row(a);
        titleRow.addView(Ui.backButton(a, false));
        if (!Ui.largeFont(a)) titleRow.addView(Ui.headerWell(a, "calc"));
        LinearLayout titles = Ui.column(a);
        titles.setPaddingRelative(Ui.dp(a, Ui.BACK_GAP_DP), 0, 0, 0);
        TextView title = Ui.title(a, SettingsScreen.t("Calculator", "الآلة الحاسبة"));
        title.setTextSize(largeFont(a) ? 20 : 24);
        singleLine(title);
        LinearLayout.LayoutParams titleLp = Ui.matchWrap();
        titleLp.bottomMargin = 0;
        title.setLayoutParams(titleLp);
        titles.addView(title);
        TextView subtitle = Ui.subtitle(a, mode == MODE_SOLVE
                ? SettingsScreen.t("Solve equations for x — then graph them.", "حلّ المعادلات لإيجاد x ثم ارسمها بيانيًا.")
                : mode == MODE_GRAPH
                ? SettingsScreen.t("Plot f(x), pinch and pan, then listen to the curve.", "ارسم f(x)، وكبّر وحرّك، ثم استمع إلى المنحنى.")
                : SettingsScreen.t("Written maths: tap any part to edit it.", "كتابة رياضية: اضغط على أي جزء لتعديله."));
        subtitle.setTextSize(13);
        singleLine(subtitle);
        LinearLayout.LayoutParams subLp = Ui.matchWrap();
        subLp.topMargin = Ui.dp(a, 2);
        subtitle.setLayoutParams(subLp);
        // At large font / short height the subtitle is the first
        // thing to give up its height (plan.headerDp assumes this).
        if (plan.showSubtitle) titles.addView(subtitle);
        titleRow.addView(titles, Ui.weight(1f));
        LinearLayout.LayoutParams headLp = Ui.matchWrap();
        headLp.bottomMargin = Ui.dp(a, plan.showSubtitle ? 8 : 4);
        root.addView(titleRow, headLp);

        String[] modes = {SettingsScreen.t("Basic", "أساسي"), SettingsScreen.t("Scientific", "علمي"), SettingsScreen.t("Solve", "حل"), SettingsScreen.t("Graph", "رسم بياني")};
        // Segmented row: pills share the width, each at least as wide as
        // its label. It scrolls only if the labels truly cannot fit.
        LinearLayout chipRow = Ui.row(a);
        chipRow.setPadding(Ui.dp(a, 2), Ui.dp(a, 2), Ui.dp(a, 2), Ui.dp(a, 2));
        chipRow.setClipChildren(false);
        chipRow.setClipToPadding(false);
        for (int i = 0; i < modes.length; i++) {
            final int m = i;
            Button chip = Ui.chip(a, modes[i], mode == i);
            chip.setTextSize(largeFont(a) ? 12.5f : 13);
            singleLine(chip);
            chip.setEllipsize(null);
            chip.setMinHeight(Ui.dp(a, 40));
            chip.setMinimumHeight(Ui.dp(a, 40));
            // The platform Button keeps an 88dp minimum on the View itself;
            // four of those overflow a 360dp phone.
            chip.setMinimumWidth(0);
            chip.setPadding(Ui.dp(a, 8), Ui.dp(a, 6), Ui.dp(a, 8), Ui.dp(a, 6));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lp.setMarginStart(i == 0 ? 0 : Ui.dp(a, 3));
            lp.setMarginEnd(i == modes.length - 1 ? 0 : Ui.dp(a, 3));
            chip.setLayoutParams(lp);
            chip.setOnClickListener(v -> {
                if (mode != m) {
                    animateDir = m > mode ? 1 : -1;
                    mode = m;
                    animateNext = true;
                    Ui.armSelector("calcMode");
                    a.rerender();
                }
            });
            chipRow.addView(chip);
        }
        Ui.slideSelector(chipRow, "calcMode", chipRow.getChildAt(mode), Ui.chipIdle(a));
        HorizontalScrollView segScrollView = new HorizontalScrollView(a);
        segScrollView.setHorizontalScrollBarEnabled(false);
        segScrollView.setFillViewport(true);
        // No fading edge: it washed out the outer pills.
        segScrollView.setClipToPadding(false);
        segScrollView.setClipChildren(false);
        segScrollView.addView(chipRow, new HorizontalScrollView.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams chipRowLp = Ui.matchWrap();
        chipRowLp.bottomMargin = Ui.dp(a, 4); // plus 2dp row padding each side
        segScrollView.setLayoutParams(chipRowLp);
        root.addView(segScrollView);
        // Reveal the selected chip fully and leave a faded peek of
        // the next one, instead of v4's hard cut through "Graph".
        final View selectedChip = chipRow.getChildAt(mode);
        segScrollView.post(() -> {
            int density = Math.max(1, Ui.dp(a, 1));
            int offsetDp = CalcLayoutLogic.chipScrollOffset(
                    selectedChip.getLeft() / density,
                    selectedChip.getRight() / density,
                    segScrollView.getWidth() / density,
                    chipRow.getWidth() / density, 36);
            if (offsetDp > 0) {
                segScrollView.scrollTo(Ui.dp(a, offsetDp), 0);
            }
        });

        int contentStart = root.getChildCount();
        if (mode == MODE_SOLVE) buildSolve(a, root, plan);
        else if (mode == MODE_GRAPH) buildGraph(a, root, plan);
        else buildCalc(a, root, mode == MODE_SCI, plan);

        if (animateNext) {
            animateNext = false;
            // Mode switch: directional slide/fade of the mode CONTENT
            // only — title + segmented chips stay put (no page
            // flash). Transform/alpha only; Solve/Graph flow layout
            // is untouched and root clipping contains the slide.
            if (!Motion.reducedMotion(a)) {
                int dir = animateDir == 0 ? 1 : animateDir;
                for (int i = contentStart; i < root.getChildCount(); i++) {
                    View child = root.getChildAt(i);
                    child.setAlpha(0f);
                    child.setTranslationX(dir * Ui.dp(a, 26));
                    child.setTranslationY(Ui.dp(a, 8));
                    long delay = Math.min((i - contentStart) * 28L, 168L);
                    Motion.to(child, 1f, 0f, 0f, Float.NaN,
                            MotionLogic.GENTLE, delay, null);
                }
            }
            animateDir = 1;
        }
        return () -> {
            if (currentGraph != null) {
                saveGraphState(currentGraph);
                currentGraph = null;
            }
            stopSonify();
        };
    }

    private static void saveGraphState(GraphView g) {
        savedXMin = g.xMin();
        savedXMax = g.xMax();
        savedYMin = g.yMin();
        savedYMax = g.yMax();
        savedYAuto = g.yAuto();
    }

    // ---- large-font / small-height layout helpers (Orbit v4) ----
    // Local equivalents of the Ui font helpers so this screen compiles
    // standalone; behaviour: respect the system font scale, never wrap
    // a label mid-word, and compress fixed heights so the pinned
    // display+keypad (incl. = and Copy result) fit without scrolling.

    private static float fontScale(MainActivity a) {
        return a.getResources().getConfiguration().fontScale;
    }

    private static boolean largeFont(MainActivity a) {
        return fontScale(a) > 1.12f;
    }

    private static void singleLine(TextView t) {
        t.setSingleLine(true);
        t.setMaxLines(1);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        t.setIncludeFontPadding(false);
    }

    /**
     * Estimated content height in dp for budgeting: display height
     * minus status bar, 3-button nav, dock and this screen's root
     * padding (10+10). v4 reserved only 148dp total, over-claiming
     * ~50dp. This estimate sizes the keypad and the default
     * visible history-row count; plain flow absorbs any error by
     * scrolling the outer page, never by overlapping.
     */
    private static int availDp(MainActivity a) {
        float density = a.getResources().getDisplayMetrics().density;
        float heightDp = a.getResources().getDisplayMetrics().heightPixels
                / Math.max(0.1f, density);
        return Math.max(0, (int) heightDp - 176);
    }

    /**
     * Scroll containers in this screen clip their content to their
     * own bounds, always. Ui.page disables clipping on the page and
     * root (glass shadows), and v4's inner ScrollView overflow drew
     * unclipped over the display/keypad on the owner's device; never
     * rely on the default again. Horizontal rows also get a fading
     * edge so a cut-off chip reads as "scroll for more".
     */
    private static void clipScroll(ScrollView sv, MainActivity a) {
        sv.setClipChildren(true);
        sv.setClipToPadding(true);
        sv.setVerticalFadingEdgeEnabled(true);
        sv.setFadingEdgeLength(Ui.dp(a, 18));
    }

    private static void clipScroll(HorizontalScrollView sv, MainActivity a) {
        sv.setClipChildren(true);
        sv.setClipToPadding(true);
        sv.setHorizontalFadingEdgeEnabled(true);
        sv.setFadingEdgeLength(Ui.dp(a, 28));
    }

    /**
     * v4.1.1 flow modes (Solve/Graph): smooth-scroll the OUTER page
     * ScrollView so a direct child of root sits near the top.
     */
    private static void scrollFlowTo(final MainActivity a,
                                     final LinearLayout root,
                                     final View child) {
        if (child == null) return;
        root.post(() -> {
            if (root.getParent() instanceof ScrollView) {
                ScrollView page = (ScrollView) root.getParent();
                page.smoothScrollTo(0,
                        Math.max(0, child.getTop() - Ui.dp(a, 12)));
            }
        });
    }

    /**
     * Force clipChildren/clipToPadding on every container in the
     * subtree. Ui.page and several Ui helpers disable clipping for
     * glass shadows; in the flow modes nothing may ever draw over a
     * sibling, so clipping wins over shadows here.
     */
    private static void clipTree(View v) {
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            g.setClipChildren(true);
            g.setClipToPadding(true);
            for (int i = 0; i < g.getChildCount(); i++) {
                clipTree(g.getChildAt(i));
            }
        }
    }

    // ---- shared small components ----

    private static final class ActionBtn {
        LinearLayout view;
        TextView label;
        View icon;

        void setIcon(MainActivity a, String kind, int color) {
            Icons.IconView iv = (Icons.IconView) icon;
            iv.setKind(kind);
            iv.setColor(color);
        }
    }

    /** Glass pill button with a drawn icon + label. */
    private static ActionBtn actionBtn(MainActivity a, String icon, String label,
                                       int color, View.OnClickListener click) {
        ActionBtn ab = new ActionBtn();
        ab.view = Ui.row(a);
        ab.view.setBackground(Ui.glassBg(a, 16));
        ab.view.setGravity(Gravity.CENTER);
        int padV = Ui.dp(a, largeFont(a) ? 8 : 12);
        int padH = Ui.dp(a, largeFont(a) ? 8 : 12);
        ab.view.setPadding(padH, padV, padH, padV);
        ab.view.setMinimumHeight(Ui.dp(a, 40));
        ab.view.setClickable(true);
        ab.view.setFocusable(true);
        ab.icon = Icons.make(a, icon, color, 20);
        ab.view.addView(ab.icon);
        ab.label = Ui.text(a, label, 14, Ui.TEXT, true);
        singleLine(ab.label);
        ab.label.setPadding(Ui.dp(a, largeFont(a) ? 6 : 8), 0, 0, 0);
        ab.view.addView(ab.label);
        ab.view.setOnClickListener(click);
        Ui.pressFeedback(ab.view);
        return ab;
    }

    private static LinearLayout.LayoutParams weightMargin(MainActivity a, float w) {
        LinearLayout.LayoutParams lp = Ui.weight(w);
        lp.setMargins(Ui.dp(a, 4), Ui.dp(a, 4), Ui.dp(a, 4), Ui.dp(a, 4));
        return lp;
    }

    /**
     * Horizontally scrollable row of example/challenge chips: chips
     * keep natural width, the row clips to its bounds and fades at
     * the edge so a partially visible chip reads as a scroll hint.
     */
    private static View exampleChips(MainActivity a, String[] examples,
                                     Consumer<String> onPick) {
        LinearLayout row = Ui.row(a);
        row.setClipChildren(true);
        row.setPadding(0, Ui.dp(a, 2), Ui.dp(a, 12), Ui.dp(a, 2));
        for (String ex : examples) {
            Button chip = Ui.chip(a, ex, false);
            singleLine(chip);
            chip.setEllipsize(null);
            chip.setMinHeight(Ui.dp(a, 40));
            chip.setMinimumHeight(Ui.dp(a, 40));
            chip.setOnClickListener(v -> onPick.accept(ex));
            row.addView(chip);
        }
        HorizontalScrollView hsv = new HorizontalScrollView(a);
        hsv.setHorizontalScrollBarEnabled(false);
        clipScroll(hsv, a);
        hsv.addView(row, new HorizontalScrollView.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams lp = Ui.matchWrap();
        lp.bottomMargin = Ui.dp(a, largeFont(a) ? 6 : 10);
        hsv.setLayoutParams(lp);
        return hsv;
    }

    private static void toggleDegrees(MainActivity a) {
        degrees = !degrees;
        a.store.putBool("calc_degrees", degrees);
    }

    private static Button degreesChip(MainActivity a, Runnable afterToggle) {
        Button chip = Ui.chip(a, degrees ? "DEG" : "RAD", true);
        singleLine(chip);
        chip.setEllipsize(null);
        // Clean, stable size at any font scale: one line, real touch
        // height, no squeezing from neighbours (callers weight the
        // label next to it, never the chip).
        chip.setMinHeight(Ui.dp(a, 40));
        chip.setMinimumHeight(Ui.dp(a, 40));
        chip.setPadding(Ui.dp(a, 16), Ui.dp(a, 6),
                Ui.dp(a, 16), Ui.dp(a, 6));
        chip.setOnClickListener(v -> {
            toggleDegrees(a);
            chip.setText(degrees ? "DEG" : "RAD");
            a.toast(degrees ? SettingsScreen.t("Degrees", "درجات") : SettingsScreen.t("Radians", "راديان"));
            if (afterToggle != null) afterToggle.run();
        });
        return chip;
    }

    // ---- keypad ----

    private static final int KEY_NUM = 0, KEY_OP = 1, KEY_FUNC = 2,
            KEY_DANGER = 3, KEY_EQ = 4, KEY_AMBER = 5;

    private static Button key(MainActivity a, String label, int kind, int heightDp,
                              View.OnClickListener click) {
        Button b = Ui.button(a, label, kind == KEY_EQ);
        float keySp = label.length() > 3 ? 15 : label.length() > 1 ? 17 : 20;
        // Multi-char keys shrink a little at large font so the label
        // stays on one line inside a compressible key.
        if (label.length() > 1 && largeFont(a)) {
            keySp = keySp / (float) Math.sqrt(fontScale(a));
        }
        b.setTextSize(keySp);
        singleLine(b);
        b.setEllipsize(null);
        b.setPadding(0, 0, 0, 0);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        if (kind == KEY_OP) {
            b.setTextColor(Ui.TEAL);
            b.setBackground(Ui.glassTint(a, 16, Ui.TEAL));
        } else if (kind == KEY_FUNC) {
            b.setTextColor(Ui.VIOLET);
            b.setBackground(Ui.glassTint(a, 16, Ui.VIOLET));
        } else if (kind == KEY_DANGER) {
            b.setTextColor(Ui.RED);
        } else if (kind == KEY_AMBER) {
            b.setTextColor(Ui.AMBER);
        } else if (kind == KEY_EQ) {
            b.setTextSize(largeFont(a) ? 22 : 24);
        }
        LinearLayout.LayoutParams lp = weightMargin(a, 1f);
        lp.height = Ui.dp(a, heightDp);
        b.setLayoutParams(lp);
        b.setOnClickListener(click);
        return b;
    }

    private static int keyKind(String label) {
        if ("C".equals(label)) return KEY_DANGER;
        if ("⌫".equals(label)) return KEY_AMBER;
        if ("÷×−+%()=".contains(label)) return KEY_OP;
        if (label.length() == 1 && Character.isDigit(label.charAt(0))) return KEY_NUM;
        if (".".equals(label) || "0".equals(label)) return KEY_NUM;
        return KEY_FUNC;
    }

    private static void addKeyRow(MainActivity a, LinearLayout root, String[] labels,
                                  int heightDp, Consumer<String> onKey) {
        LinearLayout row = Ui.row(a);
        for (String label : labels) {
            Button b = key(a, label, keyKind(label), heightDp,
                    v -> onKey.accept(((Button) v).getText().toString()));
            row.addView(b);
        }
        root.addView(row);
    }

    /** Insert a keypad label into the structured editor at the cursor. */
    private static void insertLabel(MathExpr expr, String label) {
        switch (label) {
            case "sin": case "cos": case "tan": case "ln": case "log":
            case "abs":
                expr.insertFunction(label);
                return;
            case "sin⁻¹": expr.insertFunction("asin"); return;
            case "cos⁻¹": expr.insertFunction("acos"); return;
            case "tan⁻¹": expr.insertFunction("atan"); return;
            case "|x|": expr.insertFunction("abs"); return;
            case "√": expr.insertSqrt(); return;
            case "x²": expr.insertPowerPreset("2"); return;
            case "x^y": case "^": expr.insertPower(); return;
            case "e^x":
                expr.insertChar('e');
                expr.insertPower();
                return;
            case "10^x":
                expr.insertText("10");
                expr.insertPower();
                return;
            case "EXP":
                expr.insertText("×10");
                expr.insertPower();
                return;
            case "÷": expr.insertFraction(); return;
            case "(": expr.insertParen(); return;
            case ")": expr.closeScope(); return;
            default:
                if (label.length() == 1) expr.insertChar(label.charAt(0));
                else expr.insertText(label);
        }
    }

    /** Labels that start a fresh expression after '=' instead of chaining. */
    private static boolean startsFresh(String label) {
        if (label.length() == 1 && Character.isDigit(label.charAt(0))) return true;
        switch (label) {
            case ".": case "(": case "π": case "e": case "x": case "√":
            case "sin": case "cos": case "tan": case "ln": case "log":
            case "sin⁻¹": case "cos⁻¹": case "tan⁻¹": case "|x|":
            case "abs": case "e^x": case "10^x":
                return true;
            default:
                return false;
        }
    }

    // ---- pinned display (typeset editor + preview + arrows) ----

    private static final class Display {
        LinearLayout card;
        MathView math;
        TextView topLine;
        TextView preview;
    }

    /**
     * Display card: optional top line (last equation / caption), the
     * typeset editor, then a row with the live preview and ←/→ cursor
     * arrows. Pinned above the keypad in Basic/Scientific/Graph; in
     * Solve it is the first item of the scrollable upper region.
     * Editor height comes from the plan so the card height matches
     * the budget at every font scale.
     */
    private static Display buildDisplay(MainActivity a, LinearLayout parent,
                                        CalcLayoutLogic.Plan plan,
                                        MathExpr expr, String placeholder,
                                        boolean alignRight, String prefix,
                                        Runnable onCursorMoved) {
        Display d = new Display();
        LinearLayout card = Ui.card(a);
        d.card = card;
        card.setClipChildren(true);
        int cardPadV = Ui.dp(a, largeFont(a) ? 6 : 10);
        card.setPadding(Ui.dp(a, 16), cardPadV, Ui.dp(a, 16), cardPadV);
        LinearLayout.LayoutParams cardLp = Ui.matchWrap();
        cardLp.topMargin = Ui.dp(a, largeFont(a) ? 3 : 6);
        cardLp.bottomMargin = Ui.dp(a, largeFont(a) ? 3 : 6);
        card.setLayoutParams(cardLp);

        d.topLine = Ui.text(a, "", 13, Ui.FAINT, false);
        d.topLine.setGravity(alignRight ? Gravity.END : Gravity.START);
        d.topLine.setMinHeight(Ui.dp(a, largeFont(a) ? 0 : 18));
        singleLine(d.topLine);
        d.topLine.setSingleLine(true);
        d.topLine.setEllipsize(android.text.TextUtils.TruncateAt.START);
        card.addView(d.topLine);

        LinearLayout mathRow = Ui.row(a);
        if (prefix != null) {
            TextView p = Ui.text(a, prefix, 19, Ui.TEAL, true);
            p.setPadding(0, 0, Ui.dp(a, 8), 0);
            mathRow.addView(p);
        }
        d.math = new MathView(a);
        d.math.setExpr(expr, placeholder, alignRight);
        d.math.setOnCursorChanged(onCursorMoved);
        // v4.1.1: wrap_content height — MathView measures its real
        // typeset content (fractions/powers taller than one line get
        // the height they need instead of drawing outside a fixed
        // plan height); plan.mathDp is only the minimum.
        d.math.setMinimumHeight(Ui.dp(a, plan.mathDp));
        mathRow.addView(d.math, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        card.addView(mathRow);

        LinearLayout bottomRow = Ui.row(a);
        d.preview = Ui.text(a, "", 16, Ui.TEAL, false);
        d.preview.setMinHeight(Ui.dp(a, largeFont(a) ? 20 : 24));
        singleLine(d.preview);
        d.preview.setSingleLine(true);
        d.preview.setEllipsize(android.text.TextUtils.TruncateAt.END);
        d.preview.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams previewLp = Ui.weight(1f);
        d.preview.setLayoutParams(previewLp);
        bottomRow.addView(d.preview);
        for (String arrow : new String[]{"←", "→"}) {
            Button b = key(a, arrow, KEY_OP, 38, v -> {
                if ("←".equals(arrow)) expr.moveLeft();
                else expr.moveRight();
                d.math.refresh(true);
                if (onCursorMoved != null) onCursorMoved.run();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    Ui.dp(a, 52), Ui.dp(a, 38));
            lp.setMargins(Ui.dp(a, 4), Ui.dp(a, 2), 0, Ui.dp(a, 2));
            b.setLayoutParams(lp);
            bottomRow.addView(b);
        }
        card.addView(bottomRow);
        parent.addView(card);
        return d;
    }

    // ---- Basic / Scientific ----

    private static void buildCalc(final MainActivity a, LinearLayout root,
                                  boolean scientific,
                                  CalcLayoutLogic.Plan plan) {
        // Rows: scientific 3 function + 4 pad + =/Copy; basic 5 pad + =.
        // Key heights come from the plan (budget-fitted, floor 34dp)
        // so = and Copy result stay pinned on screen; the history
        // upper region absorbs spare height and shrinks first.
        final int keyH = plan.keyDp;
        final int sciH = plan.funcKeyDp;
        // V4.4.6: NO nested history ScrollView. V4.4.5 pinned this
        // header and de-elevated/clipped the rows, yet on the owner's
        // device the rows still painted over the display/keypad
        // ("the history is not going to the background") — clipping
        // inside that nested region inside the clipChildren=false
        // page could not be trusted. History is now plain flow in
        // root, exactly like Solve/Graph: header, then only the
        // rows that fit the plan budget (CalcLayoutLogic
        // .historyVisibleRows), the rest behind Show-all which
        // expands in flow and lets the OUTER page scroll. A
        // vFlexSpacer after the rows absorbs spare height so the
        // display/keypad stay pinned at the bottom; it collapses
        // to 0 when expanded. Sequential wrap_content children in
        // one LinearLayout cannot overlap at any font/history count.
        final LinearLayout historyBox = Ui.column(a);
        // V4.4.8: header stacks ALWAYS. V4.4.7 gated stacking on
        // Ui.largeFont (>=1.15), but the owner's V4.4.7 screenshot
        // ("Nothing changed?") showed the one-row header still
        // cramped — his fontScale is below the gate yet the wide
        // Show-all/Clear chips still crush the label. No gate now:
        // label on its own line, Show-all + Clear on a wrapping
        // row below with real gaps, every font scale.
        // CalcLayoutLogic.historyHeaderDp budgets the stacked
        // height for all scales, so fewer rows show by default
        // rather than display/keypad pushing under the dock.
        final LinearLayout historyHeader = Ui.column(a);
        TextView historyLabel = Ui.sectionLabel(a, SettingsScreen.t("History — tap to reuse", "السجل — اضغط لإعادة الاستخدام"));
        singleLine(historyLabel);
        final Runnable[] fillHistoryRef = new Runnable[1];
        final Button showAll = Ui.chip(a, SettingsScreen.t("Show all", "عرض الكل"), false);
        showAll.setOnClickListener(v -> {
            historyExpanded = !historyExpanded;
            if (fillHistoryRef[0] != null) fillHistoryRef[0].run();
        });
        ActionBtn clearHistory = actionBtn(a, "trash", SettingsScreen.t("Clear history", "مسح السجل"),
                Ui.RED, v -> {
                    historyExpanded = false;
                    a.store.saveCalcHistory(new JSONArray());
                    if (fillHistoryRef[0] != null) fillHistoryRef[0].run();
                });
        LinearLayout.LayoutParams labelLp = Ui.matchWrap();
        labelLp.topMargin = Ui.dp(a, 6);
        labelLp.bottomMargin = Ui.dp(a, 4);
        historyHeader.addView(historyLabel, labelLp);
        LinearLayout chips = Ui.wrapRow(a);
        if (chips instanceof Ui.FlowRow) {
            ((Ui.FlowRow) chips).setGapsDp(10, 8);
        }
        LinearLayout.LayoutParams chipsLp = Ui.matchWrap();
        chipsLp.bottomMargin = Ui.dp(a, 6);
        chips.setLayoutParams(chipsLp);
        chips.addView(Ui.noMargins(showAll));
        chips.addView(clearHistory.view);
        historyHeader.addView(chips);
        root.addView(historyHeader);
        root.addView(historyBox);
        root.addView(Ui.vFlexSpacer(a));

        final Display[] displayRef = new Display[1];
        final Consumer<String> refresh = error -> {
            Display d = displayRef[0];
            if (d == null) return;
            d.topLine.setText(lastEquation);
            d.math.refresh(true);
            if (error != null) {
                d.preview.setTextColor(Ui.RED);
                d.preview.setText(error);
            } else if (calcExpr.isEmpty() || justEvaluated) {
                d.preview.setText("");
            } else {
                try {
                    double v = Calc.evaluate(calcExpr.serialize(), degrees);
                    d.preview.setTextColor(Ui.TEAL);
                    d.preview.setText("= " + Calc.format(v));
                } catch (Calc.CalcException e) {
                    d.preview.setText("");
                }
            }
        };

        final Runnable fillHistory = () -> fillHistory(a, historyBox,
                historyHeader, showAll, plan, reused -> {
            calcExpr.setFromPlain(reused);
            lastEquation = "";
            justEvaluated = false;
            refresh.accept(null);
        });
        fillHistoryRef[0] = fillHistory;

        Display display = buildDisplay(a, root, plan, calcExpr, "0", true, null,
                () -> refresh.accept(null));
        displayRef[0] = display;

        final List<Button> invButtons = new ArrayList<>();
        final Button[] degBtn = new Button[1];
        final Button[] invBtn = new Button[1];

        Consumer<String> onKey = label -> {
            switch (label) {
                case "C":
                    calcExpr.clear();
                    lastEquation = "";
                    justEvaluated = false;
                    refresh.accept(null);
                    return;
                case "⌫":
                    calcExpr.backspace();
                    justEvaluated = false;
                    refresh.accept(null);
                    return;
                case "INV":
                    inv = !inv;
                    updateInvLabels(invButtons);
                    if (invBtn[0] != null) {
                        invBtn[0].setTextColor(inv ? Ui.TEAL : Ui.VIOLET);
                    }
                    return;
                case "DEG": case "RAD":
                    toggleDegrees(a);
                    if (degBtn[0] != null) degBtn[0].setText(degrees ? "DEG" : "RAD");
                    a.toast(degrees ? SettingsScreen.t("Degrees", "درجات") : SettingsScreen.t("Radians", "راديان"));
                    refresh.accept(null);
                    return;
                default:
                    break;
            }
            if (justEvaluated && startsFresh(label)) {
                calcExpr.clear();
                lastEquation = "";
            }
            insertLabel(calcExpr, label);
            justEvaluated = false;
            refresh.accept(null);
        };

        final int firstKeyRow = root.getChildCount();
        if (scientific) {
            LinearLayout sciRow1 = Ui.row(a);
            invBtn[0] = key(a, "INV", KEY_FUNC, sciH, v -> onKey.accept("INV"));
            if (inv) invBtn[0].setTextColor(Ui.TEAL);
            sciRow1.addView(invBtn[0]);
            degBtn[0] = key(a, degrees ? "DEG" : "RAD", KEY_FUNC, sciH,
                    v -> onKey.accept(((Button) v).getText().toString()));
            sciRow1.addView(degBtn[0]);
            for (String label : new String[]{"π", "e", "x", "!"}) {
                sciRow1.addView(key(a, label, KEY_FUNC, sciH,
                        v -> onKey.accept(((Button) v).getText().toString())));
            }
            root.addView(sciRow1);

            String[][] sciRows = {
                    {"sin", "cos", "tan", "ln", "log", "EXP"},
                    {"√", "x²", "x^y", "|x|", "(", ")"},
            };
            for (String[] labels : sciRows) {
                LinearLayout row = Ui.row(a);
                for (String label : labels) {
                    Button b = key(a, label, KEY_FUNC, sciH,
                            v -> onKey.accept(((Button) v).getText().toString()));
                    b.setTag(label);
                    invButtons.add(b);
                    row.addView(b);
                }
                root.addView(row);
            }
            updateInvLabels(invButtons);
        }

        // Scientific gets a compact 5-column pad (parens live in the
        // function rows above); basic keeps the classic 4-column pad.
        String[][] rows = scientific
                ? new String[][]{
                        {"7", "8", "9", "C", "⌫"},
                        {"4", "5", "6", "×", "÷"},
                        {"1", "2", "3", "+", "−"},
                        {"0", ".", "%", "(", ")"},
                }
                : new String[][]{
                        {"C", "(", ")", "÷"},
                        {"7", "8", "9", "×"},
                        {"4", "5", "6", "−"},
                        {"1", "2", "3", "+"},
                        {"%", "0", ".", "⌫"},
                };
        for (String[] labels : rows) {
            addKeyRow(a, root, labels, keyH, onKey);
        }

        LinearLayout eqRow = Ui.row(a);
        ActionBtn copy = actionBtn(a, "copy", SettingsScreen.t("Copy result", "نسخ النتيجة"), Ui.TEAL, v -> {
            try {
                a.copyText("result",
                        Calc.format(Calc.evaluate(calcExpr.serialize(), degrees)));
            } catch (Calc.CalcException e) {
                a.toast(e.getMessage());
            }
        });
        if (largeFont(a)) copy.label.setTextSize(13);
        LinearLayout.LayoutParams copyLp = weightMargin(a, 1f);
        copyLp.height = Ui.dp(a, keyH);
        copy.view.setLayoutParams(copyLp);
        eqRow.addView(copy.view);
        Button eq = key(a, "=", KEY_EQ, keyH, v -> {
            if (calcExpr.isEmpty()) return;
            try {
                String plain = calcExpr.plainText();
                double val = Calc.evaluate(calcExpr.serialize(), degrees);
                String result = Calc.format(val);
                JSONArray hist = a.store.calcHistory();
                JSONArray out = new JSONArray();
                out.put(plain + " = " + result);
                for (int i = 0; i < hist.length() && out.length() < 10; i++) {
                    String entry = hist.optString(i);
                    if (!entry.equals(plain + " = " + result)) out.put(entry);
                }
                a.store.saveCalcHistory(out);
                historyExpanded = false; // keypad back in view
                lastEquation = plain + " =";
                calcExpr.setFromPlain(result.replace(",", ""));
                justEvaluated = true;
                refresh.accept(null);
                Ui.bounce(display.math);
                fillHistory.run();
            } catch (Calc.CalcException e) {
                refresh.accept(e.getMessage());
            }
        });
        eqRow.addView(eq);
        root.addView(eqRow);

        refresh.accept(null);
        fillHistory.run();

        final List<View> keyRowViews = new ArrayList<>();
        for (int i = firstKeyRow; i < root.getChildCount(); i++) {
            keyRowViews.add(root.getChildAt(i));
        }
        keepKeysAboveDock(a, root, historyHeader, historyBox, keyRowViews);
    }

    /**
     * The plan only estimates the screen, so check the real layout before
     * each draw. If "=" would sit under the dock: drop the spare bottom
     * padding, move collapsed history below the keypad (scroll to reach it),
     * then shorten the keys down to the touch floor.
     */
    private static void keepKeysAboveDock(final MainActivity a,
            final LinearLayout root, final View historyHeader,
            final View historyBox, final List<View> keyRows) {
        final android.view.ViewTreeObserver.OnPreDrawListener fit =
                new android.view.ViewTreeObserver.OnPreDrawListener() {
            int width;

            @Override public boolean onPreDraw() {
                if (!(root.getParent() instanceof View)) return true;
                View page = (View) root.getParent();
                int viewport = page.getHeight();
                if (viewport <= 0) return true;
                // Rotation keeps the views: rebuild for the new shape.
                if (width != 0 && width != page.getWidth()) {
                    width = page.getWidth();
                    root.post(a::rerender);
                    return true;
                }
                width = page.getWidth();

                int core = root.getPaddingTop() + root.getPaddingBottom();
                int history = 0;
                for (int i = 0; i < root.getChildCount(); i++) {
                    View v = root.getChildAt(i);
                    LinearLayout.LayoutParams lp =
                            (LinearLayout.LayoutParams) v.getLayoutParams();
                    if (v.getVisibility() == View.GONE || lp.weight > 0) continue;
                    int h = v.getMeasuredHeight() + lp.topMargin + lp.bottomMargin;
                    if (v == historyHeader || v == historyBox) history += h;
                    else core += h;
                }
                boolean historyAbove = root.indexOfChild(historyBox)
                        < root.indexOfChild(keyRows.get(0));
                if (core + (historyAbove ? history : 0) <= viewport) return true;

                int tight = a.dockInset() + Ui.dp(a, 8);
                if (root.getPaddingBottom() > tight) {
                    root.setPadding(root.getPaddingLeft(), root.getPaddingTop(),
                            root.getPaddingRight(), tight);
                    return false;
                }
                if (historyAbove && !historyExpanded) {
                    root.removeView(historyHeader);
                    root.removeView(historyBox);
                    root.addView(historyHeader);
                    root.addView(historyBox);
                    // A mode-switch slide may still be running on them.
                    for (View v : new View[]{historyHeader, historyBox}) {
                        Motion.cancel(v);
                        v.setAlpha(1f);
                        v.setTranslationX(0f);
                        v.setTranslationY(0f);
                    }
                    return false;
                }
                return !shortenKeys(a, keyRows, core - viewport);
            }
        };
        root.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View v) {
                v.getViewTreeObserver().addOnPreDrawListener(fit);
            }
            @Override public void onViewDetachedFromWindow(View v) {
                v.getViewTreeObserver().removeOnPreDrawListener(fit);
            }
        });
    }

    /** True if any key got shorter (another layout pass is needed). */
    private static boolean shortenKeys(MainActivity a, List<View> rows, int over) {
        boolean changed = false;
        int min = Ui.dp(a, CalcLayoutLogic.MIN_KEY_DP);
        for (View row : rows) {
            ViewGroup g = (ViewGroup) row;
            boolean rowChanged = false;
            for (int i = 0; i < g.getChildCount(); i++) {
                View key = g.getChildAt(i);
                ViewGroup.LayoutParams lp = key.getLayoutParams();
                int h = CalcLayoutLogic.shrinkKey(lp.height, min, rows.size(), over);
                if (h != lp.height) {
                    lp.height = h;
                    key.setLayoutParams(lp);
                    rowChanged = true;
                }
            }
            changed |= rowChanged;
        }
        return changed;
    }

    private static void updateInvLabels(List<Button> buttons) {
        for (Button b : buttons) {
            String base = (String) b.getTag();
            if (base == null) continue;
            switch (base) {
                case "sin": b.setText(inv ? "sin⁻¹" : "sin"); break;
                case "cos": b.setText(inv ? "cos⁻¹" : "cos"); break;
                case "tan": b.setText(inv ? "tan⁻¹" : "tan"); break;
                case "ln": b.setText(inv ? "e^x" : "ln"); break;
                case "log": b.setText(inv ? "10^x" : "log"); break;
                default: break;
            }
        }
    }

    private static void fillHistory(MainActivity a, LinearLayout box,
                                    View historyHeader, Button showAll,
                                    CalcLayoutLogic.Plan plan,
                                    Consumer<String> onReuse) {
        box.removeAllViews();
        JSONArray hist = a.store.calcHistory();
        // Label + Show-all + Clear live in the pinned header; it
        // only shows when there is history to label/clear.
        if (historyHeader != null) {
            historyHeader.setVisibility(hist.length() == 0
                    ? View.GONE : View.VISIBLE);
        }
        if (hist.length() == 0) {
            historyExpanded = false;
            box.addView(Ui.text(a,
                    SettingsScreen.t("History will appear here — tap an entry to reuse it.", "سيظهر السجل هنا — اضغط على عملية لإعادة استخدامها."),
                    13, Ui.FAINT, false));
            clipTree(box);
            return;
        }
        // Plain flow: lay out only the rows that fit the budget
        // (all of them when expanded). Rows not laid out cannot
        // paint over anything — the V4.4.5 failure mode is gone
        // by construction, not by clipping.
        int cap = CalcLayoutLogic.historyVisibleRows(
                plan.upperDp, fontScale(a));
        int shown = historyExpanded
                ? hist.length() : Math.min(hist.length(), cap);
        if (showAll != null) {
            boolean more = hist.length() > cap;
            showAll.setVisibility(more ? View.VISIBLE : View.GONE);
            showAll.setText(historyExpanded
                    ? SettingsScreen.t("Show less", "عرض أقل") : SettingsScreen.t("Show all (", "عرض الكل (") + hist.length() + ")");
        }
        for (int i = 0; i < shown; i++) {
            final String entry = hist.optString(i);
            LinearLayout card = Ui.card(a);
            card.setPadding(Ui.dp(a, 16), Ui.dp(a, 8), Ui.dp(a, 16), Ui.dp(a, 8));
            LinearLayout.LayoutParams lp = Ui.matchWrap();
            lp.bottomMargin = Ui.dp(a, 6);
            card.setLayoutParams(lp);
            card.addView(Ui.text(a, entry, 15, Ui.MUTED, false));
            card.setClickable(true);
            card.setOnClickListener(v -> {
                int eqIdx = entry.lastIndexOf(" = ");
                onReuse.accept(eqIdx > 0 ? entry.substring(0, eqIdx) : entry);
            });
            Ui.pressFeedback(card);
            box.addView(card);
        }
        // Children were just added: force clipping on the whole
        // subtree so nothing can draw over a sibling region.
        clipTree(box);
    }

    // ---- mini keypad for Solve / Graph ----

    /**
     * Solve/Graph keypad pinned at the bottom: 6 columns x 6 rows
     * (v4 was 5x7 — the seventh row is what pushed everything off
     * screen at large font). Every v4 key is still here; key height
     * is budget-fitted by the plan.
     */
    private static void addMiniKeypad(MainActivity a, LinearLayout root,
                                      CalcLayoutLogic.Plan plan,
                                      MathExpr expr, boolean includeEquals,
                                      Runnable onEdit) {
        String[][] rows = includeEquals
                ? new String[][]{
                        {"x", "=", "(", ")", "⌫", "^"},
                        {"sin", "cos", "tan", "√", "abs", "!"},
                        {"π", "e", "ln", "log", "EXP", "x²"},
                        {"7", "8", "9", "÷", "×", "%"},
                        {"4", "5", "6", "−", "+", "e^x"},
                        {"C", "1", "2", "3", ".", "0"},
                }
                : new String[][]{
                        {"x", "(", ")", "⌫", "^", "√"},
                        {"sin", "cos", "tan", "abs", "!", "x²"},
                        {"π", "e", "ln", "log", "EXP", "e^x"},
                        {"7", "8", "9", "÷", "×", "%"},
                        {"4", "5", "6", "−", "+", "."},
                        {"C", "1", "2", "3", "0", "10^x"},
                };
        int miniH = plan.keyDp;
        for (String[] labels : rows) {
            addKeyRow(a, root, labels, miniH, label -> {
                if ("C".equals(label)) {
                    expr.clear();
                } else if ("⌫".equals(label)) {
                    expr.backspace();
                } else if ("=".equals(label)
                        && expr.plainText().contains("=")) {
                    a.toast(SettingsScreen.t("Only one = sign, please", "علامة = واحدة فقط من فضلك"));
                    return;
                } else {
                    insertLabel(expr, label);
                }
                if (onEdit != null) onEdit.run();
            });
        }
    }

    // ---- Solve ----

    private static void buildSolve(final MainActivity a, LinearLayout root,
                                   CalcLayoutLogic.Plan plan) {
        // v4.1.1 FLOW layout: everything is a wrap_content child of
        // root (itself inside the outer page ScrollView) in order —
        // equation, DEG/RAD, Solve/Graph, outcome, keypad, examples,
        // challenges, caption. No nested scroll region, no spacer,
        // no height budget: sections cannot overlap, period. The
        // equation + Solve button are on the first screenful; the
        // keypad follows the outcome so typing stays near the
        // equation, and examples/challenges sit below the keypad.
        final LinearLayout upper = root;
        final LinearLayout outcomeBox = Ui.column(a);
        final Display[] displayRef = new Display[1];
        final TextView[] captionRef = new TextView[1];

        final Runnable refresh = () -> {
            Display d = displayRef[0];
            if (d != null) {
                d.topLine.setText(SettingsScreen.t("Equation in x", "معادلة بالمتغير x"));
                d.preview.setTextColor(Ui.FAINT);
                d.preview.setTextSize(13);
                d.preview.setText(SettingsScreen.t("Tap a part to edit · ← → move", "اضغط على جزء لتعديله · ← → للتنقل"));
                d.math.refresh(true);
            }
            if (captionRef[0] != null) {
                String plain = solveExpr.plainText();
                int eq = plain.indexOf('=');
                captionRef[0].setText(eq >= 0
                        ? SettingsScreen.t("Graphing y = LHS − RHS; roots are x-intercepts", "رسم y = الطرف الأيسر − الطرف الأيمن؛ الجذور على محور x")
                        : SettingsScreen.t("Graph it plots y = ", "«ارسمها» ترسم y = ") + (plain.isEmpty() ? "…" : plain));
            }
        };
        final Runnable onEdit = () -> {
            solveOutcome = null;
            solveIsError = false;
            fillSolveOutcome(a, outcomeBox);
            refresh.run();
        };

        final Button[] degChipRef = new Button[1];
        final Runnable doSolve = () -> {
            try {
                List<Double> roots = Solver.solve(solveExpr.serialize(), degrees);
                StringBuilder sb = new StringBuilder();
                for (double r : roots) {
                    if (sb.length() > 0) sb.append('\n');
                    sb.append("x = ").append(Calc.format(r));
                }
                solveOutcome = sb.toString();
                solveIsError = false;
            } catch (Calc.CalcException e) {
                solveOutcome = e.getMessage();
                solveIsError = true;
            }
            fillSolveOutcome(a, outcomeBox);
            Motion.enter(outcomeBox, 0);
            scrollFlowTo(a, root, outcomeBox);
        };

        // Equation card first in the upper region.
        displayRef[0] = buildDisplay(a, upper, plan, solveExpr,
                "x² − 5x + 6 = 0", false, null, refresh);

        LinearLayout degRow = Ui.row(a);
        degRow.setGravity(Gravity.CENTER_VERTICAL);
        degChipRef[0] = degreesChip(a, () -> {
            fillSolveOutcome(a, outcomeBox);
            refresh.run();
        });
        degRow.addView(degChipRef[0]);
        TextView degLabel = Ui.text(a, SettingsScreen.t("Angle mode for trig", "وحدة الزوايا للدوال المثلثية"), 13,
                Ui.MUTED, false);
        singleLine(degLabel);
        degLabel.setPadding(Ui.dp(a, 4), 0, 0, 0);
        degLabel.setLayoutParams(Ui.weight(1f));
        degRow.addView(degLabel);
        upper.addView(degRow);

        LinearLayout btnRow = Ui.row(a);
        ActionBtn solveBtn = actionBtn(a, "sigma", SettingsScreen.t("Solve for x", "أوجد x"),
                Ui.ON_ACCENT, v -> doSolve.run());
        solveBtn.view.setBackground(Ui.accentGradient(a, 16));
        solveBtn.label.setTextColor(Ui.ON_ACCENT);
        solveBtn.label.setTextSize(largeFont(a) ? 14 : 16);
        LinearLayout.LayoutParams solveLp = weightMargin(a, 1f);
        solveLp.height = Ui.dp(a, largeFont(a) ? 48 : 56);
        solveBtn.view.setLayoutParams(solveLp);
        btnRow.addView(solveBtn.view);

        ActionBtn graphBtn = actionBtn(a, "graph", SettingsScreen.t("Graph it", "ارسمها"), Ui.TEAL, v -> {
            try {
                String plain = solveExpr.plainText();
                String converted = Solver.graphExpression(solveExpr.serialize());
                graphExpr.setFromPlain(converted);
                int eq = plain.indexOf('=');
                graphCaption = eq >= 0
                        ? SettingsScreen.t("Graphing y = ", "رسم y = ") + plain.substring(0, eq).trim()
                                + " − (" + plain.substring(eq + 1).trim()
                                + SettingsScreen.t("); roots are x-intercepts", "): الجذور هي نقاط التقاطع مع محور x")
                        : SettingsScreen.t("Graphing y = ", "رسم y = ") + plain;
                mode = MODE_GRAPH;
                animateDir = 1;
                animateNext = true;
                a.rerender();
            } catch (Calc.CalcException e) {
                solveOutcome = e.getMessage();
                solveIsError = true;
                fillSolveOutcome(a, outcomeBox);
                scrollFlowTo(a, root, outcomeBox);
            }
        });
        graphBtn.label.setTextSize(largeFont(a) ? 14 : 16);
        LinearLayout.LayoutParams graphLp = weightMargin(a, 1f);
        graphLp.height = Ui.dp(a, largeFont(a) ? 48 : 56);
        graphBtn.view.setLayoutParams(graphLp);
        btnRow.addView(graphBtn.view);
        upper.addView(btnRow);

        LinearLayout.LayoutParams outcomeLp = Ui.matchWrap();
        outcomeLp.topMargin = Ui.dp(a, 6);
        outcomeBox.setLayoutParams(outcomeLp);
        upper.addView(outcomeBox);
        fillSolveOutcome(a, outcomeBox);

        // Keypad in flow, directly under the outcome.
        addMiniKeypad(a, root, plan, solveExpr, true, onEdit);

        TextView examplesLabel = Ui.text(a, SettingsScreen.t("Examples", "أمثلة"), 13, Ui.TEAL, true);
        singleLine(examplesLabel);
        examplesLabel.setPadding(0, Ui.dp(a, 8), 0, Ui.dp(a, 4));
        upper.addView(examplesLabel);
        upper.addView(exampleChips(a,
                new String[]{"2x + 3 = 7", "x^2 \u2212 5x + 6 = 0", "sin(x) = 0.5",
                        "(x \u2212 2)^2 = 0", "ln(x) = 1"},
                ex -> {
                    solveExpr.setFromPlain(ex);
                    onEdit.run();
                    scrollFlowTo(a, root, displayRef[0].card);
                }));

        // Try a challenge: harder equations, tap to load + solve.
        // Labels mirror Solver.CHALLENGES order (typeset on load:
        // |x-2| renders with bars, sqrt with a vinculum).
        TextView challengeLabel = Ui.text(a, SettingsScreen.t("Try a challenge", "جرّب تحديًا"), 13,
                Ui.TEAL, true);
        singleLine(challengeLabel);
        challengeLabel.setPadding(0, Ui.dp(a, 4), 0, Ui.dp(a, 4));
        upper.addView(challengeLabel);
        final String[] challengeLabels = {
                "x\u00b3 \u2212 2x \u2212 5 = 0",
                "x^4 \u2212 5x\u00b2 + 4 = 0",
                "\u221a(x+3) = x \u2212 1",
                "|x \u2212 2| = 3",
                "2^x = x + 4",
                "ln(x) + x = 2",
                "sin(x) = x/2",
        };
        upper.addView(exampleChips(a, challengeLabels, label -> {
            int idx = Arrays.asList(challengeLabels).indexOf(label);
            if (idx < 0 || idx >= Solver.CHALLENGES.length) return;
            solveExpr.setFromPlain(Solver.CHALLENGES[idx]);
            // sin(x)=x/2 is a radians challenge (in degrees x is huge).
            if (idx == Solver.CHALLENGES.length - 1 && degrees) {
                degrees = false;
                a.store.putBool("calc_degrees", false);
                if (degChipRef[0] != null) degChipRef[0].setText("RAD");
                a.toast(SettingsScreen.t("Radians for this challenge", "هذا التحدي بالراديان"));
            }
            refresh.run();
            doSolve.run();
        }));

        TextView caption = Ui.text(a, "", 13, Ui.FAINT, false);
        caption.setGravity(Gravity.CENTER);
        caption.setPadding(0, Ui.dp(a, 2), 0, Ui.dp(a, 6));
        singleLine(caption);
        captionRef[0] = caption;
        upper.addView(caption);

        clipTree(root);
        refresh.run();
    }

    private static void fillSolveOutcome(MainActivity a, LinearLayout box) {
        box.removeAllViews();
        if (solveOutcome == null) {
            box.addView(Ui.text(a,
                    SettingsScreen.t("Roots are searched numerically", "يُبحث عن الجذور عدديًا")
                            + (degrees ? SettingsScreen.t(" between −360 and 360 (degrees).", " بين −360 و360 (بالدرجات).")
                            : SettingsScreen.t(" between −100 and 100.", " بين −100 و100.")),
                    13, Ui.FAINT, false));
            return;
        }
        LinearLayout card = Ui.card(a);
        LinearLayout.LayoutParams lp = Ui.matchWrap();
        lp.bottomMargin = Ui.dp(a, 8);
        card.setLayoutParams(lp);
        if (solveIsError) {
            card.addView(Ui.text(a, solveOutcome, 15, Ui.RED, false));
        } else {
            String[] lines = solveOutcome.split("\n");
            card.addView(Ui.sectionLabel(a,
                    lines.length == 1 ? SettingsScreen.t("Solution", "الحل") : (CurrencyScreen.arabic() ? "عدد الحلول: " + lines.length : lines.length + " solutions")));
            for (String line : lines) {
                TextView t = Ui.text(a, line, 22, Ui.TEAL, true);
                t.setPadding(0, Ui.dp(a, 2), 0, Ui.dp(a, 2));
                card.addView(t);
            }
            ActionBtn copy = actionBtn(a, "copy", SettingsScreen.t("Copy roots", "نسخ الجذور"), Ui.TEAL,
                    v -> a.copyText("roots", solveOutcome));
            LinearLayout.LayoutParams copyLp = Ui.matchWrap();
            copyLp.topMargin = Ui.dp(a, 10);
            copy.view.setLayoutParams(copyLp);
            card.addView(copy.view);
        }
        box.addView(card);
    }

    /**
     * Graph + bottom-overlay zoom slider (Orbit v4). Log scale
     * 10^-6..10^6 relative to the default view, centre detent at 1x,
     * live scale label; equal-axis zoom about the centre. The slider
     * also tracks pinch/slider/reset changes via the view listener.
     */
    private static FrameLayout graphWithSlider(final MainActivity a,
                                               final GraphView graph) {
        FrameLayout frame = new FrameLayout(a);
        frame.setClipChildren(true);
        frame.setClipToPadding(true);
        frame.addView(graph, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout bar = Ui.row(a);
        bar.setBackground(Ui.glassBg(a, 999));
        bar.setPadding(Ui.dp(a, 14), Ui.dp(a, 2), Ui.dp(a, 14), Ui.dp(a, 2));
        TextView zoomGlyph = Ui.text(a, "\u2212", 16, Ui.MUTED, true);
        singleLine(zoomGlyph);
        bar.addView(zoomGlyph);
        final SeekBar slider = new SeekBar(a);
        slider.setMax(GraphTransform.SLIDER_MAX_PROGRESS);
        slider.setProgress(GraphTransform.scaleToSliderProgress(
                graph.zoomScale()));
        slider.setProgressTintList(ColorStateList.valueOf(Ui.TEAL));
        slider.setThumbTintList(ColorStateList.valueOf(Ui.TEAL));
        slider.setProgressBackgroundTintList(ColorStateList.valueOf(Ui.FAINT));
        slider.setMinimumHeight(Ui.dp(a, 40));
        slider.setContentDescription(SettingsScreen.t("Zoom", "التكبير"));
        LinearLayout.LayoutParams sliderLp = Ui.weight(1f);
        slider.setLayoutParams(sliderLp);
        bar.addView(slider);
        TextView plusGlyph = Ui.text(a, "+", 16, Ui.MUTED, true);
        singleLine(plusGlyph);
        bar.addView(plusGlyph);
        final TextView scaleLabel = Ui.text(a,
                GraphTransform.scaleLabel(graph.zoomScale()),
                13, Ui.TEAL, true);
        singleLine(scaleLabel);
        scaleLabel.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        scaleLabel.setMinWidth(Ui.dp(a, 62)); // grows at large font
        bar.addView(scaleLabel);

        final boolean[] updating = {false};
        slider.setOnSeekBarChangeListener(
                new SeekBar.OnSeekBarChangeListener() {
                    @Override
                    public void onProgressChanged(SeekBar sb, int progress,
                                                  boolean fromUser) {
                        if (!fromUser || updating[0]) return;
                        int snapped = GraphTransform
                                .snapSliderProgress(progress);
                        double scale = GraphTransform
                                .sliderProgressToScale(snapped);
                        updating[0] = true;
                        if (snapped != progress) sb.setProgress(snapped);
                        graph.setZoomScale(scale);
                        scaleLabel.setText(
                                GraphTransform.scaleLabel(scale));
                        updating[0] = false;
                    }
                    @Override public void onStartTrackingTouch(SeekBar sb) {}
                    @Override public void onStopTrackingTouch(SeekBar sb) {}
                });
        graph.setOnViewChangedListener(g -> {
            if (updating[0]) return;
            updating[0] = true;
            slider.setProgress(GraphTransform.scaleToSliderProgress(
                    g.zoomScale()));
            scaleLabel.setText(GraphTransform.scaleLabel(g.zoomScale()));
            updating[0] = false;
        });

        FrameLayout.LayoutParams barLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        barLp.gravity = Gravity.BOTTOM;
        barLp.setMargins(Ui.dp(a, 8), 0, Ui.dp(a, 8), Ui.dp(a, 8));
        frame.addView(bar, barLp);
        return frame;
    }

    // ---- Graph ----

    private static void buildGraph(final MainActivity a, LinearLayout root,
                                   CalcLayoutLogic.Plan plan) {
        // v4.1.1 FLOW layout (same as Solve): graph card, display,
        // toolbar, keypad, examples — all wrap_content children of
        // root in the outer page scroll. No nested budgeted region:
        // v4.1 budgeted the plot down to ~120dp with the zoom slider
        // covering a third of it, which read as "graph is fucked up".
        final LinearLayout upper = root;

        final LinearLayout graphCard = Ui.card(a);
        graphCard.setClipChildren(true);
        graphCard.setPadding(Ui.dp(a, 8), Ui.dp(a, 8), Ui.dp(a, 8), Ui.dp(a, 8));
        LinearLayout.LayoutParams gcLp = Ui.matchWrap();
        gcLp.bottomMargin = Ui.dp(a, 8);
        graphCard.setLayoutParams(gcLp);
        final GraphView graph = new GraphView(a);
        graph.setFunction(graphExpr.serialize(), degrees);
        graph.setView(savedXMin, savedXMax, savedYMin, savedYMax, savedYAuto);
        currentGraph = graph;
        // Plot height: near-square from the real screen width,
        // clamped 240-340dp (CalcLayoutLogic.graphPlotDp). The zoom
        // slider overlays the plot's bottom edge inside the clipped
        // frame — the only intentional overlay in this screen.
        float density = a.getResources().getDisplayMetrics().density;
        int widthDp = (int) (a.getResources().getDisplayMetrics()
                .widthPixels / Math.max(0.1f, density));
        int plotDp = CalcLayoutLogic.graphPlotDp(widthDp);
        graphCard.addView(graphWithSlider(a, graph),
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        Ui.dp(a, plotDp)));
        TextView hint = Ui.text(a,
                SettingsScreen.t("Pinch sideways/up-down to stretch axes \u00b7 slider zooms \u00b7 drag pans", "باعد إصبعيك أفقيًا أو رأسيًا لتمديد المحاور · المنزلق للتكبير · اسحب للتحريك"),
                12, Ui.FAINT, false);
        singleLine(hint);
        hint.setGravity(Gravity.CENTER);
        hint.setPadding(0, Ui.dp(a, 8), 0, Ui.dp(a, 2));
        graphCard.addView(hint);
        upper.addView(graphCard);

        final Display[] displayRef = new Display[1];
        final Runnable refresh = () -> {
            graph.setFunction(graphExpr.serialize(), degrees);
            Display d = displayRef[0];
            if (d == null) return;
            d.topLine.setText(graphCaption == null ? "" : graphCaption);
            d.math.refresh(true);
            if (graphExpr.isEmpty()) {
                d.preview.setTextColor(Ui.RED);
                d.preview.setTextSize(13);
                d.preview.setText(SettingsScreen.t("Type f(x) below", "اكتب f(x) أدناه"));
                return;
            }
            try {
                Calc.checkSyntax(graphExpr.serialize());
                d.preview.setTextColor(Ui.FAINT);
                d.preview.setTextSize(13);
                d.preview.setText(SettingsScreen.t("Sound sweeps the visible range; ", "يمرّ الصوت على المجال الظاهر؛ ")
                        + SettingsScreen.t("higher curve = higher pitch", "كلما ارتفع المنحنى ارتفعت النغمة"));
            } catch (Calc.CalcException e) {
                d.preview.setTextColor(Ui.RED);
                d.preview.setTextSize(13);
                d.preview.setText(e.getMessage());
            }
        };
        final Runnable onEdit = () -> {
            graphCaption = null;
            refresh.run();
        };

        // f(x) display directly under the plot, then toolbar, then
        // keypad, then examples — editing stays adjacent to the graph.
        displayRef[0] = buildDisplay(a, root, plan, graphExpr, "sin(x)", false,
                "f(x) =", refresh);

        LinearLayout btnRow1 = Ui.row(a);
        ActionBtn full = actionBtn(a, "graph", SettingsScreen.t("Fullscreen", "ملء الشاشة"), Ui.TEAL,
                v -> showFullscreenGraph(a, graph));
        full.view.setLayoutParams(weightMargin(a, 1f));
        btnRow1.addView(full.view);
        ActionBtn reset = actionBtn(a, "refresh", SettingsScreen.t("Reset view", "إعادة ضبط العرض"), Ui.VIOLET, v -> {
            graph.resetView();
            saveGraphState(graph);
        });
        reset.view.setLayoutParams(weightMargin(a, 1f));
        btnRow1.addView(reset.view);
        upper.addView(btnRow1);

        LinearLayout btnRow2 = Ui.row(a);
        ActionBtn play = makePlayBtn(a, graph);
        play.view.setLayoutParams(weightMargin(a, 1f));
        btnRow2.addView(play.view);
        LinearLayout degWrap = Ui.row(a);
        degWrap.setGravity(Gravity.CENTER);
        degWrap.addView(degreesChip(a, refresh));
        degWrap.setLayoutParams(weightMargin(a, 1f));
        btnRow2.addView(degWrap);
        upper.addView(btnRow2);

        addMiniKeypad(a, root, plan, graphExpr, false, onEdit);

        upper.addView(exampleChips(a,
                new String[]{"sin(x)", "x^2 \u2212 3x + 2", "1/x", "tan(x)",
                        "\u221a(x)", "e^(\u2212x^2)", "abs(x)"},
                ex -> {
                    graphExpr.setFromPlain(ex);
                    onEdit.run();
                    scrollFlowTo(a, root, graphCard);
                }));
        clipTree(root);
        refresh.run();
    }

    /** Play/Stop sonification button bound to a graph's visible range. */
    private static ActionBtn makePlayBtn(final MainActivity a,
                                         final GraphView graph) {
        final ActionBtn[] ref = new ActionBtn[1];
        ActionBtn play = actionBtn(a, "play", SettingsScreen.t("Play sound", "تشغيل الصوت"), Ui.TEAL, v -> {
            if (sonPlaying) {
                stopSonify();
                ref[0].label.setText(SettingsScreen.t("Play sound", "تشغيل الصوت"));
                ref[0].setIcon(a, "play", Ui.TEAL);
            } else {
                startSonify(a, graphExpr.serialize(), degrees, graph, () -> {
                    if (ref[0] != null) {
                        ref[0].label.setText(SettingsScreen.t("Play sound", "تشغيل الصوت"));
                        ref[0].setIcon(a, "play", Ui.TEAL);
                    }
                });
                if (sonPlaying) {
                    ref[0].label.setText(SettingsScreen.t("Stop sound", "إيقاف الصوت"));
                    ref[0].setIcon(a, "pause", Ui.AMBER);
                }
            }
        });
        ref[0] = play;
        return play;
    }

    private static void showFullscreenGraph(final MainActivity a,
                                            final GraphView source) {
        // GlassDialog.custom supplies the glass surface + padding and a
        // near-full-width window; give the graph most of the height.
        LinearLayout content = Ui.column(a);

        TextView title = Ui.text(a, "f(x) = " + graphExpr.plainText(),
                17, Ui.TEXT, true);
        singleLine(title);
        LinearLayout.LayoutParams titleLp = Ui.matchWrap();
        titleLp.bottomMargin = Ui.dp(a, 10);
        title.setLayoutParams(titleLp);
        content.addView(title);

        final GraphView big = new GraphView(a);
        big.setFunction(graphExpr.serialize(), degrees);
        big.setView(source.xMin(), source.xMax(),
                source.yMin(), source.yMax(), source.yAuto());
        LinearLayout.LayoutParams bigLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                (int) (a.getResources().getDisplayMetrics().heightPixels
                        * (largeFont(a) ? 0.48f : 0.55f)));
        content.addView(graphWithSlider(a, big), bigLp);

        TextView hint = Ui.text(a,
                SettingsScreen.t("Pinch sideways/up-down to stretch axes \u00b7 slider zooms \u00b7 drag pans", "باعد إصبعيك أفقيًا أو رأسيًا لتمديد المحاور · المنزلق للتكبير · اسحب للتحريك"),
                12, Ui.FAINT, false);
        singleLine(hint);
        hint.setGravity(Gravity.CENTER);
        hint.setPadding(0, Ui.dp(a, 8), 0, Ui.dp(a, 4));
        content.addView(hint);

        LinearLayout btnRow = Ui.row(a);
        ActionBtn play = makePlayBtn(a, big);
        play.view.setLayoutParams(weightMargin(a, 1f));
        btnRow.addView(play.view);
        ActionBtn reset = actionBtn(a, "refresh", SettingsScreen.t("Reset", "إعادة ضبط"), Ui.VIOLET,
                v -> big.resetView());
        reset.view.setLayoutParams(weightMargin(a, 1f));
        btnRow.addView(reset.view);
        final Dialog[] dialogRef = new Dialog[1];
        ActionBtn close = actionBtn(a, "x", SettingsScreen.t("Close", "إغلاق"), Ui.RED, v -> {
            if (dialogRef[0] != null) dialogRef[0].dismiss();
        });
        close.view.setLayoutParams(weightMargin(a, 1f));
        btnRow.addView(close.view);
        content.addView(btnRow);

        // One entrance animation only: the GlassDialog surface
        // spring. V4.2 also posed content at alpha 0 / scale 0.96
        // with its own spring — nested hardware layers over a
        // near-fullscreen graph plus a second alpha-0 strand risk
        // for zero visual gain. Content stays fully visible.
        Dialog dialog = GlassDialog.custom(a, content);
        dialogRef[0] = dialog;
        if (dialog != null) {
            dialog.setOnDismissListener(d -> {
                stopSonify();
                source.setView(big.xMin(), big.xMax(),
                        big.yMin(), big.yMax(), big.yAuto());
                saveGraphState(big);
            });
        }
    }

    // ---- sonification ----

    private static volatile boolean sonPlaying = false;
    private static volatile AudioTrack sonTrack = null;
    private static Thread sonThread = null;
    private static final Object SON_LOCK = new Object();

    private static void stopSonify() {
        sonPlaying = false;
        AudioTrack track = sonTrack;
        if (track != null) {
            try { track.pause(); } catch (Exception ignored) {}
            try { track.flush(); } catch (Exception ignored) {}
            try { track.stop(); } catch (Exception ignored) {}
        }
        Thread t = sonThread;
        if (t != null && t != Thread.currentThread()) t.interrupt();
    }

    /**
     * ~3s sweep of the CURRENTLY DISPLAYED viewport (Orbit v4):
     * visible x-range -> time, visible y-range -> pitch via
     * {@link GraphTransform#sonifyPoint} (log 110-880 Hz, clamped at
     * the viewport edges, so what you see is what you hear, in both
     * the inline graph and fullscreen). NaN/discontinuities become
     * smoothed silence; fade in/out avoids clicks. Background thread.
     */
    private static void startSonify(final MainActivity a, final String fn,
                                    final boolean deg, GraphView graph,
                                    final Runnable onDoneUi) {
        try {
            Calc.checkSyntax(fn);
        } catch (Calc.CalcException e) {
            a.toast(e.getMessage());
            return;
        }
        final double x0 = graph.xMin(), x1 = graph.xMax();
        final double y0 = graph.yMin(), y1 = graph.yMax();
        final int points = 600;
        final double[] ys = new double[points];
        int finite = 0;
        for (int i = 0; i < points; i++) {
            // Time position of sample i in the sweep is
            // sonifyTime(x, x0, x1) = i/(points-1) * duration.
            double x = x0 + (x1 - x0) * i / (double) (points - 1);
            ys[i] = Calc.evaluateRaw(fn, x, deg);
            if (!Double.isNaN(ys[i])) finite++;
        }
        if (finite < 2) {
            a.toast(SettingsScreen.t("Nothing to play \u2014 f(x) isn't defined in this range", "لا يوجد ما يُشغَّل — الدالة f(x) غير معرّفة في هذا المجال"));
            return;
        }
        double yRange = Math.max(1e-12, y1 - y0);
        final double[] logFreq = new double[points];
        for (int i = 0; i < points; i++) {
            double y = ys[i];
            boolean gap = Double.isNaN(y)
                    || (i > 0 && !Double.isNaN(ys[i - 1])
                    && Math.abs(y - ys[i - 1]) > 1.5 * yRange);
            if (gap) {
                logFreq[i] = Double.NaN;
            } else {
                double x = x0 + (x1 - x0) * i / (double) (points - 1);
                double freq = GraphTransform.sonifyPoint(
                        x, y, x0, x1, y0, y1)[1];
                logFreq[i] = Math.log(freq);
            }
        }

        sonPlaying = true;
        sonThread = new Thread(() -> {
            final int sampleRate = 44100;
            final int total = (int) (sampleRate * GraphTransform.SONIFY_DURATION_SEC);
            AudioTrack track = null;
            try {
                int minBuf = AudioTrack.getMinBufferSize(sampleRate,
                        AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT);
                track = new AudioTrack.Builder()
                        .setAudioAttributes(new AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_MEDIA)
                                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                                .build())
                        .setAudioFormat(new AudioFormat.Builder()
                                .setSampleRate(sampleRate)
                                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                                .build())
                        .setBufferSizeInBytes(Math.max(minBuf, 8192))
                        .setTransferMode(AudioTrack.MODE_STREAM)
                        .build();
                if (track.getState() != AudioTrack.STATE_INITIALIZED) {
                    throw new IllegalStateException("AudioTrack not initialised");
                }
                synchronized (SON_LOCK) { sonTrack = track; }
                track.play();
                short[] chunk = new short[4096];
                double phase = 0, gain = 0;
                int written = 0;
                while (sonPlaying && written < total) {
                    int count = Math.min(chunk.length, total - written);
                    for (int i = 0; i < count; i++) {
                        int idx = written + i;
                        double pos = (double) idx / total * (points - 1);
                        int p0 = Math.min(points - 2, (int) pos);
                        double frac = pos - p0;
                        double lf0 = logFreq[p0], lf1 = logFreq[p0 + 1];
                        double targetGain = 1.0;
                        double freq;
                        if (Double.isNaN(lf0) || Double.isNaN(lf1)) {
                            targetGain = 0;
                            freq = Double.isNaN(lf0)
                                    ? (Double.isNaN(lf1) ? 220 : Math.exp(lf1))
                                    : Math.exp(lf0);
                        } else {
                            freq = Math.exp(lf0 + (lf1 - lf0) * frac);
                        }
                        gain += (targetGain - gain) * 0.002;
                        double env = Math.min(1.0,
                                Math.min(idx, total - idx) / 2205.0);
                        phase += 2 * Math.PI * freq / sampleRate;
                        if (phase > 2 * Math.PI) phase -= 2 * Math.PI;
                        chunk[i] = (short) (Math.sin(phase) * gain * env
                                * 0.45 * Short.MAX_VALUE);
                    }
                    int res = track.write(chunk, 0, count);
                    if (res < 0) break;
                    written += count;
                }
            } catch (Exception e) {
                if (sonPlaying) {
                    a.runOnUiThread(() ->
                            a.toast(SettingsScreen.t("Couldn't start audio on this device", "تعذّر تشغيل الصوت على هذا الجهاز")));
                }
            } finally {
                sonPlaying = false;
                synchronized (SON_LOCK) {
                    if (sonTrack == track) sonTrack = null;
                }
                if (track != null) {
                    try { track.stop(); } catch (Exception ignored) {}
                    try { track.release(); } catch (Exception ignored) {}
                }
                a.runOnUiThread(onDoneUi);
            }
        }, "orbit-sonify");
        sonThread.setDaemon(true);
        sonThread.start();
    }

    // ---- typeset math display ----

    /**
     * Canvas-rendered structured expression: superscript exponents,
     * √ with vinculum over the radicand, stacked fractions with a bar,
     * function names, π/e glyphs, blinking caret, highlight on the token
     * after the cursor, auto-scale to fit then horizontal scroll keeping
     * the cursor visible, tap-to-place cursor (drag scrolls instead).
     * Colours are read from {@link Ui} on every draw (theme-aware).
     */
    static final class MathView extends View {
        private MathExpr expr;
        private String placeholder = "0";
        private boolean alignRight;
        private Runnable onCursorChanged;

        private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        /** Scratch for slot/highlight boxes; consumed before any recursion. */
        private final RectF slotRect = new RectF();
        private final Path path = new Path();
        private final float density;
        private final float baseSize; // px at scale 1

        private float scrollX;
        private boolean ensureCursor = true;
        private long blinkEpoch = System.currentTimeMillis();

        // Per-draw layout records.
        private static final class Hit {
            float x, top, bottom;
            int stopIndex;
        }
        private final List<Hit> hits = new ArrayList<>();
        private final Map<String, Integer> stopIndexByKey = new HashMap<>();
        private float cursorDrawX, cursorTop, cursorBottom;
        private boolean cursorRecorded;
        private int highlightNodeId = -1;

        MathView(Context c) {
            super(c);
            density = c.getResources().getDisplayMetrics().density;
            baseSize = 30f * density;
            linePaint.setStyle(Paint.Style.STROKE);
            linePaint.setStrokeCap(Paint.Cap.ROUND);
            linePaint.setStrokeJoin(Paint.Join.ROUND);
            setContentDescription(SettingsScreen.t("Math expression editor. ", "محرّر التعابير الرياضية. ")
                    + SettingsScreen.t("Tap a part to place the cursor.", "اضغط على جزء لوضع المؤشر."));
        }

        void setExpr(MathExpr expr, String placeholder, boolean alignRight) {
            this.expr = expr;
            this.placeholder = placeholder;
            this.alignRight = alignRight;
            scrollX = 0;
            invalidate();
        }

        void setOnCursorChanged(Runnable r) { onCursorChanged = r; }

        /** Redraw; ensureCursor scrolls the caret into view. */
        void refresh(boolean ensureCursor) {
            this.ensureCursor = ensureCursor;
            blinkEpoch = System.currentTimeMillis();
            // Content height depends on the expression (fractions /
            // powers are taller): re-measure so the card grows with
            // the typeset content instead of it drawing outside.
            requestLayout();
            invalidate();
        }

        @Override
        protected void onMeasure(int wSpec, int hSpec) {
            int w = MeasureSpec.getSize(wSpec);
            int h;
            if (MeasureSpec.getMode(hSpec) == MeasureSpec.EXACTLY) {
                h = MeasureSpec.getSize(hSpec);
            } else {
                // Measured height >= typeset content height: measure
                // the real box (ascent+descent at scale 1) with the
                // actual paint metrics, clamp via CalcLayoutLogic.
                float contentDp = 0f;
                if (expr != null) {
                    Box box = measureSeq(expr.root(), 1f);
                    contentDp = (box.asc + box.desc) / density;
                }
                h = Ui.dp(getContext(),
                        CalcLayoutLogic.mathHeightDp(contentDp));
                h = Math.max(h, getSuggestedMinimumHeight());
                if (MeasureSpec.getMode(hSpec) == MeasureSpec.AT_MOST) {
                    h = Math.min(h, MeasureSpec.getSize(hSpec));
                }
            }
            setMeasuredDimension(w, h);
        }

        // ---- box layout: width + ascent/descent around the baseline ----
        private static final class Box {
            float w, asc, desc;
            Box(float w, float asc, float desc) {
                this.w = w; this.asc = asc; this.desc = desc;
            }
        }

        private float size(float scale) { return baseSize * scale; }

        private float measureText(String s, float scale, boolean italic) {
            textPaint.setTextSize(size(scale));
            textPaint.setTypeface(italic
                    ? Typeface.create("serif", Typeface.ITALIC)
                    : Typeface.DEFAULT);
            return textPaint.measureText(s);
        }

        private boolean isOperator(String t) {
            return t.equals("+") || t.equals("−") || t.equals("×")
                    || t.equals("=") || t.equals("÷");
        }

        private float textPad(MathExpr.Node n, float scale) {
            return isOperator(n.text) ? size(scale) * 0.16f : size(scale) * 0.015f;
        }

        private Box measureSeq(MathExpr.Seq seq, float scale) {
            if (seq.nodes.isEmpty()) {
                float s = size(scale);
                return new Box(s * 0.55f, s * 0.72f, s * 0.22f);
            }
            float w = 0, asc = 0, desc = 0;
            for (MathExpr.Node n : seq.nodes) {
                Box b = measureNode(n, scale);
                w += b.w;
                asc = Math.max(asc, b.asc);
                desc = Math.max(desc, b.desc);
            }
            return new Box(w, asc, desc);
        }

        private float parenTextSize(Box child, float scale) {
            float need = (child.asc + child.desc) / 0.95f;
            return Math.max(size(scale), Math.min(size(scale) * 2.2f, need));
        }

        private float parenWidth(Box child, float scale) {
            textPaint.setTextSize(parenTextSize(child, scale));
            textPaint.setTypeface(Typeface.DEFAULT);
            return textPaint.measureText("(") + size(scale) * 0.04f;
        }

        private Box measureNode(MathExpr.Node n, float scale) {
            float s = size(scale);
            switch (n.kind) {
                case TEXT: {
                    boolean italic = n.text.equals("x") || n.text.equals("π");
                    float w = measureText(n.text, scale, italic)
                            + 2 * textPad(n, scale);
                    return new Box(w, s * 0.78f, s * 0.24f);
                }
                case POWER: {
                    Box exp = measureSeq(n.children.get(0), scale * 0.66f);
                    float raise = s * 0.52f;
                    return new Box(exp.w + s * 0.05f, raise + exp.asc,
                            Math.max(s * 0.10f, exp.desc - raise));
                }
                case SQRT: {
                    Box child = measureSeq(n.children.get(0), scale);
                    return new Box(s * 0.72f + child.w + s * 0.14f,
                            child.asc + s * 0.30f, child.desc + s * 0.10f);
                }
                case FUNC: {
                    Box child = measureSeq(n.children.get(0), scale);
                    if (n.text.equals("abs")) {
                        return new Box(s * 0.30f + child.w + s * 0.30f,
                                Math.max(child.asc, s * 0.82f) + s * 0.06f,
                                Math.max(child.desc, s * 0.30f) + s * 0.06f);
                    }
                    float nameW = measureText(n.text, scale * 0.92f, false);
                    float pw = parenWidth(child, scale);
                    return new Box(nameW + pw + child.w + pw,
                            Math.max(child.asc + s * 0.05f, s * 0.82f),
                            Math.max(child.desc + s * 0.05f, s * 0.30f));
                }
                case PAREN: {
                    Box child = measureSeq(n.children.get(0), scale);
                    float pw = parenWidth(child, scale);
                    return new Box(pw + child.w + pw,
                            Math.max(child.asc + s * 0.05f, s * 0.82f),
                            Math.max(child.desc + s * 0.05f, s * 0.30f));
                }
                case FRAC: {
                    Box num = measureSeq(n.children.get(0), scale * 0.82f);
                    Box den = measureSeq(n.children.get(1), scale * 0.82f);
                    float w = Math.max(num.w, den.w) + s * 0.42f;
                    float barAbove = s * 0.30f; // bar sits above baseline
                    float asc = barAbove + s * 0.17f + num.desc + num.asc;
                    float desc = den.asc + s * 0.17f + den.desc - barAbove;
                    return new Box(w, asc, Math.max(desc, s * 0.24f));
                }
                default:
                    return new Box(0, s * 0.78f, s * 0.24f);
            }
        }

        private int textColor(MathExpr.Node n) {
            if (isOperator(n.text)) return Ui.TEAL;
            if (n.text.equals("π") || n.text.equals("e")) return Ui.AMBER;
            if (n.text.equals("x")) return Ui.VIOLET;
            if (n.text.equals("!") || n.text.equals("%")) return Ui.VIOLET;
            return Ui.TEXT;
        }

        private void recordHit(MathExpr.Seq seq, int index, float x,
                               float top, float bottom) {
            Integer stop = stopIndexByKey.get(seq.id + ":" + index);
            if (stop == null) return;
            Hit h = new Hit();
            h.x = x;
            h.top = top;
            h.bottom = bottom;
            h.stopIndex = stop;
            hits.add(h);
            if (expr != null && seq == expr.cursorSeq()
                    && index == expr.cursorIndexInSeq()) {
                cursorDrawX = x;
                cursorTop = top;
                cursorBottom = bottom;
                cursorRecorded = true;
            }
        }

        /**
         * Lay out (and optionally draw) a sequence. With canvas == null
         * this is a measuring pass that only records hits/cursor.
         */
        private void layoutSeq(Canvas cv, MathExpr.Seq seq, float x,
                               float baseline, float scale) {
            Box box = measureSeq(seq, scale);
            float top = baseline - box.asc;
            float bottom = baseline + box.desc;
            if (seq.nodes.isEmpty()) {
                recordHit(seq, 0, x + box.w / 2f, top, bottom);
                if (cv != null) {
                    // Faint placeholder slot for the empty scope.
                    fillPaint.setStyle(Paint.Style.STROKE);
                    fillPaint.setStrokeWidth(Math.max(1f, density));
                    fillPaint.setColor(withAlpha(Ui.FAINT, 130));
                    slotRect.set(x + size(scale) * 0.06f, top,
                            x + box.w - size(scale) * 0.06f, bottom);
                    cv.drawRoundRect(slotRect, density * 4, density * 4, fillPaint);
                }
                return;
            }
            float cx = x;
            for (int i = 0; i < seq.nodes.size(); i++) {
                MathExpr.Node n = seq.nodes.get(i);
                Box nb = measureNode(n, scale);
                recordHit(seq, i, cx, top, bottom);
                if (cv != null && n.id == highlightNodeId) {
                    fillPaint.setStyle(Paint.Style.FILL);
                    fillPaint.setColor(withAlpha(Ui.TEAL, 34));
                    slotRect.set(cx - density, baseline - nb.asc - density,
                            cx + nb.w + density, baseline + nb.desc + density);
                    cv.drawRoundRect(slotRect, density * 6, density * 6, fillPaint);
                }
                layoutNode(cv, n, cx, baseline, scale);
                cx += nb.w;
            }
            recordHit(seq, seq.nodes.size(), cx, top, bottom);
        }

        private void drawGlyph(Canvas cv, String glyph, float x, float baseline,
                               float scale, int color, boolean italic) {
            if (cv == null) return;
            textPaint.setTextSize(size(scale));
            textPaint.setTypeface(italic
                    ? Typeface.create("serif", Typeface.ITALIC)
                    : Typeface.DEFAULT);
            textPaint.setColor(color);
            cv.drawText(glyph, x, baseline, textPaint);
        }

        private void drawParen(Canvas cv, String glyph, float x, float baseline,
                               Box child, float scale) {
            if (cv == null) return;
            float ps = parenTextSize(child, scale);
            textPaint.setTextSize(ps);
            textPaint.setTypeface(Typeface.DEFAULT);
            textPaint.setColor(Ui.MUTED);
            // Centre the paren on the child's vertical extent.
            float centre = baseline + (child.desc - child.asc) / 2f;
            cv.drawText(glyph, x, centre + ps * 0.36f, textPaint);
        }

        private void layoutNode(Canvas cv, MathExpr.Node n, float x,
                                float baseline, float scale) {
            float s = size(scale);
            switch (n.kind) {
                case TEXT: {
                    boolean italic = n.text.equals("x") || n.text.equals("π");
                    drawGlyph(cv, n.text, x + textPad(n, scale), baseline,
                            scale, textColor(n), italic);
                    break;
                }
                case POWER: {
                    layoutSeq(cv, n.children.get(0), x + s * 0.02f,
                            baseline - s * 0.52f, scale * 0.66f);
                    break;
                }
                case SQRT: {
                    Box child = measureSeq(n.children.get(0), scale);
                    float childX = x + s * 0.72f;
                    if (cv != null) {
                        float topY = baseline - child.asc - s * 0.24f;
                        float botY = baseline + child.desc + s * 0.06f;
                        path.reset();
                        path.moveTo(x + s * 0.02f, baseline - s * 0.34f);
                        path.lineTo(x + s * 0.18f, baseline - s * 0.34f);
                        path.lineTo(x + s * 0.36f, botY);
                        path.lineTo(x + s * 0.62f, topY);
                        path.lineTo(childX + child.w + s * 0.10f, topY);
                        linePaint.setColor(Ui.TEAL);
                        linePaint.setStrokeWidth(Math.max(1.2f, s * 0.055f));
                        cv.drawPath(path, linePaint);
                    }
                    layoutSeq(cv, n.children.get(0), childX, baseline, scale);
                    break;
                }
                case FUNC: {
                    Box child = measureSeq(n.children.get(0), scale);
                    if (n.text.equals("abs")) {
                        if (cv != null) {
                            linePaint.setColor(Ui.VIOLET);
                            linePaint.setStrokeWidth(Math.max(1.2f, s * 0.05f));
                            float t = baseline - Math.max(child.asc, s * 0.82f);
                            float b = baseline + Math.max(child.desc, s * 0.30f);
                            cv.drawLine(x + s * 0.14f, t, x + s * 0.14f, b, linePaint);
                            float rx = x + s * 0.30f + child.w + s * 0.16f;
                            cv.drawLine(rx, t, rx, b, linePaint);
                        }
                        layoutSeq(cv, n.children.get(0), x + s * 0.30f,
                                baseline, scale);
                    } else {
                        float nameW = measureText(n.text, scale * 0.92f, false);
                        float pw = parenWidth(child, scale);
                        if (cv != null) {
                            textPaint.setTextSize(size(scale * 0.92f));
                            textPaint.setTypeface(Typeface.DEFAULT);
                            textPaint.setColor(Ui.VIOLET);
                            cv.drawText(n.text, x, baseline, textPaint);
                        }
                        drawParen(cv, "(", x + nameW, baseline, child, scale);
                        layoutSeq(cv, n.children.get(0), x + nameW + pw,
                                baseline, scale);
                        drawParen(cv, ")", x + nameW + pw + child.w,
                                baseline, child, scale);
                    }
                    break;
                }
                case PAREN: {
                    Box child = measureSeq(n.children.get(0), scale);
                    float pw = parenWidth(child, scale);
                    drawParen(cv, "(", x, baseline, child, scale);
                    layoutSeq(cv, n.children.get(0), x + pw, baseline, scale);
                    drawParen(cv, ")", x + pw + child.w, baseline, child, scale);
                    break;
                }
                case FRAC: {
                    Box num = measureSeq(n.children.get(0), scale * 0.82f);
                    Box den = measureSeq(n.children.get(1), scale * 0.82f);
                    Box whole = measureNode(n, scale);
                    float barY = baseline - s * 0.30f;
                    if (cv != null) {
                        linePaint.setColor(Ui.TEXT);
                        linePaint.setStrokeWidth(Math.max(1.2f, s * 0.05f));
                        cv.drawLine(x + s * 0.08f, barY,
                                x + whole.w - s * 0.08f, barY, linePaint);
                    }
                    float numBaseline = barY - s * 0.17f - num.desc;
                    float denBaseline = barY + s * 0.17f + den.asc;
                    layoutSeq(cv, n.children.get(0),
                            x + (whole.w - num.w) / 2f, numBaseline, scale * 0.82f);
                    layoutSeq(cv, n.children.get(1),
                            x + (whole.w - den.w) / 2f, denBaseline, scale * 0.82f);
                    break;
                }
                default:
                    break;
            }
        }

        private static int withAlpha(int color, int alpha) {
            return Color.argb(alpha, Color.red(color), Color.green(color),
                    Color.blue(color));
        }

        @Override
        protected void onDraw(Canvas cv) {
            super.onDraw(cv);
            int w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0 || expr == null) return;
            // Never draw outside our own bounds, whatever the
            // expression shape (v4.1.1 overlap hardening).
            cv.clipRect(0, 0, w, h);
            float pad = density * 6;

            List<MathExpr.Stop> stops = expr.cursorStops();
            stopIndexByKey.clear();
            for (int i = 0; i < stops.size(); i++) {
                stopIndexByKey.put(stops.get(i).seq.id + ":"
                        + stops.get(i).index, i);
            }
            MathExpr.Node after = expr.nodeAfterCursor();
            highlightNodeId = after != null ? after.id : -1;

            Box natural = measureSeq(expr.root(), 1f);
            float avail = Math.max(1, w - 2 * pad);
            float fit = natural.w > avail
                    ? Math.max(0.42f, avail / natural.w) : 1f;
            Box box = measureSeq(expr.root(), fit);
            // Shrink further if a tall fraction would clip vertically.
            float availH = h - density * 8;
            if (box.asc + box.desc > availH) {
                fit *= availH / (box.asc + box.desc);
                box = measureSeq(expr.root(), fit);
            }
            float baseline = (h - (box.asc + box.desc)) / 2f + box.asc;

            // Measuring pass at origin 0 to find the cursor, then decide
            // scroll/origin, then draw for real.
            hits.clear();
            cursorRecorded = false;
            layoutSeq(null, expr.root(), 0, baseline, fit);
            float contentW = box.w;
            float origin;
            if (contentW <= avail) {
                scrollX = 0;
                origin = alignRight ? w - pad - contentW : pad;
            } else {
                if (ensureCursor && cursorRecorded) {
                    if (cursorDrawX - scrollX < pad) {
                        scrollX = cursorDrawX - pad;
                    } else if (cursorDrawX - scrollX > avail - pad) {
                        scrollX = cursorDrawX - (avail - pad);
                    }
                }
                scrollX = Math.max(0, Math.min(scrollX, contentW - avail + pad));
                origin = pad - scrollX;
            }

            hits.clear();
            cursorRecorded = false;
            if (expr.isEmpty()) {
                textPaint.setTextSize(baseSize * 0.9f);
                textPaint.setTypeface(Typeface.DEFAULT);
                textPaint.setColor(Ui.FAINT);
                float tw = textPaint.measureText(placeholder);
                float tx = alignRight ? w - pad - tw : pad;
                cv.drawText(placeholder, tx, baseline, textPaint);
                recordHit(expr.root(), 0, tx, baseline - box.asc,
                        baseline + box.desc);
                cursorDrawX = alignRight ? tx + tw + density * 3 : tx;
                cursorTop = baseline - box.asc;
                cursorBottom = baseline + box.desc;
                cursorRecorded = true;
            } else {
                layoutSeq(cv, expr.root(), origin, baseline, fit);
            }

            // Blinking caret.
            long phase = (System.currentTimeMillis() - blinkEpoch) % 1060;
            if (cursorRecorded && phase < 620) {
                linePaint.setColor(Ui.TEAL);
                linePaint.setStrokeWidth(Math.max(1.6f, density * 2.2f));
                cv.drawLine(cursorDrawX, cursorTop - density * 2,
                        cursorDrawX, cursorBottom + density * 2, linePaint);
            }
            postInvalidateDelayed(phase < 620 ? 620 - phase : 1060 - phase);
        }

        // ---- tap to place / drag to scroll ----
        private float touchDownX, touchDownY, lastTouchX;
        private boolean touchScrolling;

        @Override
        public boolean onTouchEvent(MotionEvent ev) {
            switch (ev.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    if (getParent() != null) {
                        getParent().requestDisallowInterceptTouchEvent(true);
                    }
                    touchDownX = lastTouchX = ev.getX();
                    touchDownY = ev.getY();
                    touchScrolling = false;
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (!touchScrolling
                            && Math.abs(ev.getX() - touchDownX) > density * 14) {
                        touchScrolling = true;
                    }
                    if (touchScrolling) {
                        ensureCursor = false;
                        scrollX -= ev.getX() - lastTouchX;
                        if (scrollX < 0) scrollX = 0;
                        invalidate();
                    }
                    lastTouchX = ev.getX();
                    return true;
                case MotionEvent.ACTION_UP:
                    if (getParent() != null) {
                        getParent().requestDisallowInterceptTouchEvent(false);
                    }
                    if (!touchScrolling && expr != null && !hits.isEmpty()) {
                        float x = ev.getX(), y = ev.getY();
                        Hit best = null;
                        float bestScore = Float.MAX_VALUE;
                        for (Hit hit : hits) {
                            float score = Math.abs(x - hit.x);
                            if (y < hit.top) score += (hit.top - y) * 1.6f;
                            else if (y > hit.bottom) {
                                score += (y - hit.bottom) * 1.6f;
                            }
                            if (score < bestScore) {
                                bestScore = score;
                                best = hit;
                            }
                        }
                        if (best != null) {
                            expr.setCursorStop(best.stopIndex);
                            refresh(true);
                            if (onCursorChanged != null) onCursorChanged.run();
                        }
                        performClick();
                    }
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    if (getParent() != null) {
                        getParent().requestDisallowInterceptTouchEvent(false);
                    }
                    return true;
                default:
                    return true;
            }
        }

        @Override
        public boolean performClick() {
            super.performClick();
            return true;
        }
    }
}
