package com.ahmed.zenallinone;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.TextView;

import java.util.List;

/**
 * Orbit v3 dialogs: glass rounded-24dp surface (theme-aware), dim scrim,
 * pill buttons. Replaces AlertDialog everywhere. V4.2: entrance and exit
 * are Motion springs (scale + fade + rise/sink) with the scrim dim synced
 * to the surface alpha; dismiss/cancel land after the exit settles.
 *
 *   GlassDialog.confirm(a, "Delete?", "This can't be undone.",
 *           "Delete", true, () -> { ... });
 *   GlassDialog.input(a, "Your name", "Name", current, "Save",
 *           text -> { ... });           // text is trimmed
 *   Dialog d = GlassDialog.custom(a, myView);  // already shown
 */
public final class GlassDialog {
    private GlassDialog() {}

    public interface OnText { void onText(String text); }

    /**
     * True while {@code a} can still host windows / start
     * activities. Menu and dialog actions run a beat after the
     * tap (exit spring), so every entry point re-checks this
     * instead of trusting the context captured at tap time —
     * showing a dialog or chooser on a finishing activity is a
     * BadToken/ActivityNotFound crash, not a no-op.
     */
    static boolean live(Activity a) {
        return a != null && !a.isFinishing() && !a.isDestroyed();
    }

    public static void confirm(Activity a, String title, String msg,
                               String positive, boolean destructive,
                               final Runnable onPositive) {
        if (!live(a)) return;
        LinearLayout content = Ui.column(a);
        content.addView(titleView(a, title));
        if (msg != null && !msg.isEmpty()) {
            TextView body = Ui.text(a, msg, 15, Ui.MUTED, false);
            body.setPadding(0, Ui.dp(a, 8), 0, 0);
            content.addView(body);
        }
        content.addView(Ui.spacer(a, 22));
        final Dialog[] holder = new Dialog[1];
        // The exit spring keeps the window up briefly; the first tap
        // wins so the callback can never fire twice.
        final boolean[] acted = {false};
        content.addView(buttonRow(a, positive, destructive, () -> {
            if (acted[0]) return;
            acted[0] = true;
            if (holder[0] != null) holder[0].dismiss();
            if (onPositive != null) onPositive.run();
        }, () -> {
            if (acted[0]) return;
            acted[0] = true;
            if (holder[0] != null) holder[0].dismiss();
        }));
        holder[0] = custom(a, content);
    }

    /** Convenience: destructive "Delete" confirm (used by TasksScreen). */
    public static void confirm(Activity a, String title, String msg,
                               Runnable onPositive) {
        confirm(a, title, msg, SettingsScreen.t("Delete", "حذف"), true, onPositive);
    }

    public static void input(Activity a, String title, String hint,
                             String initial, String positive, final OnText cb) {
        if (!live(a)) return;
        LinearLayout content = Ui.column(a);
        content.addView(titleView(a, title));
        content.addView(Ui.spacer(a, 16));
        final EditText field = Ui.input(a, hint, false);
        if (initial != null) {
            field.setText(initial);
            field.setSelection(field.getText().length());
        }
        content.addView(field, Ui.matchWrap());
        content.addView(Ui.spacer(a, 20));
        final Dialog[] holder = new Dialog[1];
        final boolean[] acted = {false};
        content.addView(buttonRow(a, positive, false, () -> {
            if (acted[0]) return;
            acted[0] = true;
            String text = field.getText().toString().trim();
            if (holder[0] != null) holder[0].dismiss();
            if (cb != null) cb.onText(text);
        }, () -> {
            if (acted[0]) return;
            acted[0] = true;
            if (holder[0] != null) holder[0].dismiss();
        }));
        Dialog d = custom(a, content);
        holder[0] = d;
        Window w = d.getWindow();
        if (w != null) {
            w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        }
        field.requestFocus();
    }

    /**
     * Show arbitrary content on the glass surface. Returns the shown dialog
     * (caller dismisses it). Content gets 22dp padding from the surface.
     */
    public static Dialog custom(Activity a, View content) {
        LinearLayout surface = Ui.column(a);
        surface.setBackground(surfaceBg(a));
        surface.setElevation(Ui.dp(a, 12));
        int pad = Ui.dp(a, 22);
        surface.setPadding(pad, pad, pad, pad);
        surface.setLayoutDirection(CurrencyScreen.arabic()
                ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        if (content.getLayoutParams() == null) {
            content.setLayoutParams(Ui.matchWrap());
        }
        surface.addView(content);

        final AnimatedDialog d = new AnimatedDialog(a, surface);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        d.setContentView(surface);

        Window w = d.getWindow();
        if (w != null) {
            w.setWindowAnimations(0);   // Motion owns entrance/exit
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            // Scrim starts clear and is driven by the surface alpha
            // each frame (see AnimatedDialog.syncScrim), so dim and
            // surface always move as one spring.
            w.setDimAmount(0f);
            int screenW = a.getResources().getDisplayMetrics().widthPixels;
            int width = Math.min((int) (screenW * 0.92f), Ui.dp(a, 420));
            w.setLayout(width, ViewGroup.LayoutParams.WRAP_CONTENT);
            w.setGravity(Gravity.CENTER);
        }
        // Pose before show so the first frame is never un-animated.
        if (!Motion.reducedMotion(a)) {
            surface.setAlpha(0f);
            surface.setScaleX(0.96f);
            surface.setScaleY(0.96f);
            surface.setTranslationY(Ui.dp(a, 12));
        }
        try {
            d.show();
        } catch (RuntimeException e) {
            // Activity finished between build and show (BadToken).
            // Return the unshown dialog: callers null-check or
            // dismiss() it, both safe; crashing is not.
            return d;
        }
        d.enter();
        return d;
    }

    /**
     * Dialog whose surface springs in (scale + fade + rise) and out
     * (fade + shrink + sink) through Motion. dismiss()/cancel() start
     * the exit spring; the real dismiss/cancel lands when it settles,
     * so OnDismiss/OnCancel still fire exactly once, after the exit.
     * Touches and keys are swallowed while exiting so a double-tap
     * can't re-fire a caller's action. A Handler fallback guarantees
     * the final dismiss even if the surface detaches mid-spring
     * (Motion drops end actions for detached views).
     */
    private static final class AnimatedDialog extends Dialog {
        private static final float DIM = 0.55f;
        private final View surface;
        private final Handler handler = new Handler(Looper.getMainLooper());
        private boolean exiting = false;
        private boolean finished = false;
        private boolean cancelRequested = false;
        private boolean scrimSyncing = false;
        private float lastDim = -1f;
        private long scrimDeadlineMs = 0L;

        AnimatedDialog(Activity a, View surface) {
            super(a);
            this.surface = surface;
        }

        void enter() {
            if (Motion.reducedMotion(getContext())) {
                Motion.reset(surface);
                setDim(DIM);
                return;
            }
            syncScrim();
            Motion.to(surface, 1f, Float.NaN, 0f, 1f,
                    MotionLogic.SNAPPY, 0L, () -> {
                        scrimSyncing = false;
                        if (!exiting) setDim(DIM);
                    });
            // Enter fallback (mirrors the exit fallback): if the
            // spring's end is ever dropped or stalls, the surface
            // must not stay invisible behind a modal window.
            float scale = Motion.durationScale(getContext());
            handler.postDelayed(() -> {
                if (finished || exiting || !isShowing()) return;
                scrimSyncing = false;
                Motion.reset(surface);
                setDim(DIM);
            }, Math.max(700L, (long) (900f * scale)));
        }

        @Override public void dismiss() {
            if (finished || !isShowing()) { super.dismiss(); return; }
            startExit(false);
        }

        @Override public void cancel() {
            if (finished || !isShowing()) { super.cancel(); return; }
            startExit(true);
        }

        private void startExit(boolean cancel) {
            if (exiting) return;   // first request wins
            exiting = true;
            cancelRequested = cancel;
            hideKeyboard();
            if (Motion.reducedMotion(getContext())) {
                finishExit();
                return;
            }
            syncScrim();
            // Defer out of Motion's ticker: finishExit dismisses
            // the window and fires OnDismiss listeners, which may
            // start/cancel other springs. Mutating Motion's
            // running list from inside its own frame loop is the
            // V4.3.2 menu-crash class (see contextMenu) — never
            // do window/action work in a spring end action.
            Motion.to(surface, 0f, Float.NaN,
                    Ui.dp(getContext(), 8), 0.97f,
                    MotionLogic.EXIT, 0L,
                    () -> handler.post(this::finishExit));
            // Fallback if the spring's end is dropped (detach) or
            // stalls; scaled so slow-motion animator settings still
            // get their full exit.
            float scale = Motion.durationScale(getContext());
            handler.postDelayed(this::finishExit,
                    Math.max(400L, (long) (500f * scale)));
        }

        private void finishExit() {
            if (finished) return;
            finished = true;
            scrimSyncing = false;
            handler.removeCallbacksAndMessages(null);
            Motion.cancel(surface);
            try {
                if (cancelRequested) super.cancel();
                else super.dismiss();
            } catch (Exception ignored) {
                // Window already gone (activity finished mid-exit).
            }
        }

        @Override public boolean dispatchTouchEvent(MotionEvent ev) {
            return exiting || super.dispatchTouchEvent(ev);
        }

        @Override public boolean dispatchKeyEvent(KeyEvent ev) {
            return exiting || super.dispatchKeyEvent(ev);
        }

        /**
         * Drive the window dim from the surface alpha. Bounded and
         * quantized: setDimAmount relayouts the whole dialog window,
         * so per-frame unquantized updates saturate the UI thread on
         * big dialogs (fullscreen graph), and an unbounded loop here
         * (end action dropped) relayouts forever — the V4.2 freeze.
         * Hard deadline + 0.02 steps + detach stop make that class
         * unreachable; the spring end / fallbacks set the final dim.
         */
        private void syncScrim() {
            scrimDeadlineMs = android.os.SystemClock.uptimeMillis()
                    + Math.max(600L,
                            (long) (800f * Motion.durationScale(
                                    getContext())));
            if (scrimSyncing) return;
            scrimSyncing = true;
            surface.postOnAnimation(new Runnable() {
                @Override public void run() {
                    if (!scrimSyncing || finished) return;
                    if (android.os.SystemClock.uptimeMillis()
                            > scrimDeadlineMs
                            || !surface.isAttachedToWindow()) {
                        scrimSyncing = false;
                        if (!exiting && !finished) setDim(DIM);
                        return;
                    }
                    float dim = DIM * surface.getAlpha();
                    if (Math.abs(dim - lastDim) >= 0.02f) {
                        lastDim = dim;
                        setDim(dim);
                    }
                    surface.postOnAnimation(this);
                }
            });
        }

        private void setDim(float amount) {
            Window w = getWindow();
            if (w != null) {
                w.setDimAmount(Math.max(0f, Math.min(DIM, amount)));
            }
        }

        private void hideKeyboard() {
            try {
                InputMethodManager imm = (InputMethodManager)
                        getContext().getSystemService(
                                android.content.Context.INPUT_METHOD_SERVICE);
                if (imm != null && surface.getWindowToken() != null) {
                    imm.hideSoftInputFromWindow(
                            surface.getWindowToken(), 0);
                }
            } catch (Exception ignored) {}
        }
    }

    /** Titled variant: title hierarchy above arbitrary content. */
    public static Dialog custom(Activity a, String title, View content) {
        LinearLayout wrap = Ui.column(a);
        wrap.addView(titleView(a, title));
        wrap.addView(Ui.spacer(a, 16));
        if (content.getLayoutParams() == null) {
            content.setLayoutParams(Ui.matchWrap());
        }
        wrap.addView(content);
        return custom(a, wrap);
    }

    // ================= V4.3.1 premium context menu =================
    // iOS-grade long-press menu shared by Notes + Tasks: dimmed
    // blur-look scrim (radial vignette + faint teal/violet wash —
    // no real blur, so no API/perf risk), a lifted preview card
    // (accent bar, title, snippet, meta) sitting with a compact
    // near-opaque glass menu card, tinted icon circles, hairline
    // dividers inset to the label, Delete red + separated, spring
    // scale/fade out of the anchor with slight overshoot.
    //
    // Dismissal contract (V4.2.2 scrim lesson): ONE menu popup +
    // ONE scrim popup, torn down together exactly once on every
    // path — row action, scrim tap, outside tap, Back, preview
    // tap. The exit spring is bounded by a Handler fallback that
    // snaps both windows away, so no dim can ever be left behind
    // and no action can fire twice (or be swallowed).
    //
    // V4.3.2 (the owner: menu Pin/Share CRASH, tap-away right of the
    // menu doesn't dismiss): (1) Row actions used to run inside
    // the exit spring's Motion end action. The scrim fade and
    // the menu exit are the same SNAPPY alpha spring, so they
    // settle on the SAME frame; finish() then cancelled the
    // still-running scrim spring from inside Motion's ticker
    // loop, shrinking its running list under the loop index —
    // IndexOutOfBounds in the Choreographer callback, right
    // after the action ran. Direct pin/share never went through
    // the ticker, so they worked. Fix: teardown + action are
    // posted to the main Handler, i.e. executed after the ticker
    // frame returns, never inside it. (2) The popup root is as
    // wide as the preview card (up to 348dp) while the menu
    // card is ~252dp left-aligned, leaving a dead strip inside
    // the popup window to the right of the menu: taps there hit
    // neither the scrim (different window, underneath) nor an
    // outside-touch (inside the popup bounds), so nothing
    // dismissed. Fix: the root itself is the dismiss layer for
    // every point not covered by the preview/menu cards, which
    // consume only their own bounds.

    /** One context-menu row. */
    public static final class MenuItem {
        public final String icon;
        public final String label;
        public final int tint;
        public final boolean destructive;
        public final boolean checked;
        public final Runnable action;

        public MenuItem(String icon, String label, int tint,
                        Runnable action) {
            this(icon, label, tint, false, false, action);
        }

        public MenuItem(String icon, String label, int tint,
                        boolean destructive, boolean checked,
                        Runnable action) {
            this.icon = icon;
            this.label = label;
            this.tint = tint;
            this.destructive = destructive;
            this.checked = checked;
            this.action = action;
        }
    }

    /** Lifted preview card content (the long-pressed item). */
    public static final class MenuPreview {
        public final String title;
        public final String snippet;
        public final String meta;
        public final int accent;
        public final int metaColor;

        public MenuPreview(String title, String snippet, String meta,
                           int accent, int metaColor) {
            this.title = title;
            this.snippet = snippet;
            this.meta = meta;
            this.accent = accent;
            this.metaColor = metaColor;
        }
    }

    /** Pure placement / once-guard logic (JVM-testable). */
    static final class MenuLogic {
        private MenuLogic() {}

        /** Fires exactly once, however many paths race to it. */
        static final class Once {
            private boolean fired = false;
            boolean tryFire() {
                if (fired) return false;
                fired = true;
                return true;
            }
            boolean hasFired() { return fired; }
        }

        static final class Placement {
            float x;
            float y;
            float totalH;
            boolean menuAbove;
            boolean showPreview;
        }

        static float clamp(float pos, float size, float screen,
                           float margin) {
            float max = screen - margin - size;
            if (max < margin) return margin;
            return Math.max(margin, Math.min(pos, max));
        }

        /**
         * Place the [preview + gap + menu] block (all dp). The
         * preview tries to stay where the anchor card sits
         * (lifted 6dp); the menu goes below it, or above it when
         * that keeps the preview closer to the anchor (card near
         * the bottom of the screen). Everything is clamped inside
         * the margins. If preview+menu cannot fit the screen
         * height at all (huge font / short screen) the preview is
         * dropped and the menu alone centres on the finger —
         * clamped, never clipped.
         */
        static Placement place(float screenW, float screenH,
                               float margin, float anchorX,
                               float anchorY, float anchorH,
                               float focusY, float contentW,
                               float previewH, float menuH,
                               float gap, float pad) {
            Placement p = new Placement();
            p.x = clamp(anchorX - pad, contentW, screenW, margin);
            float availH = screenH - 2f * margin;
            float total = 2f * pad + previewH + gap + menuH;
            if (previewH <= 0f || total > availH) {
                p.showPreview = false;
                p.totalH = 2f * pad + menuH;
                p.menuAbove = focusY > screenH / 2f;
                p.y = clamp(focusY - p.totalH / 2f, p.totalH,
                        screenH, margin);
                return p;
            }
            p.showPreview = true;
            p.totalH = total;
            // Candidate A: menu below preview, preview at anchor.
            float yBelow = clamp(anchorY - pad - 6f, total,
                    screenH, margin);
            float previewBelowY = yBelow + pad;
            // Candidate B: menu above preview, preview at anchor.
            float yAbove = clamp(anchorY + anchorH + 6f + pad - total,
                    total, screenH, margin);
            float previewAboveY = yAbove + pad + menuH + gap;
            float dispBelow = Math.abs(previewBelowY - anchorY);
            float dispAbove = Math.abs(previewAboveY - anchorY);
            if (dispAbove < dispBelow - 1f) {
                p.menuAbove = true;
                p.y = yAbove;
            } else {
                p.menuAbove = false;
                p.y = yBelow;
            }
            return p;
        }
    }

    // Near-opaque menu glass (readable over any card, both themes;
    // the old translucent glassBg let the note bleed through).
    static final int MENU_BG_TOP_LIGHT = 0xF7FFFFFF;
    static final int MENU_BG_BOT_LIGHT = 0xEDF2F5F2;
    static final int MENU_BG_TOP_DARK = 0xF2233049;
    static final int MENU_BG_BOT_DARK = 0xF0141E30;

    /**
     * Show the context menu for {@code anchor}. {@code rawX/rawY}
     * are the finger's screen coordinates (-1 = unknown, anchor
     * centre is used). Row actions run once, after the short exit
     * spring (bounded by fallback), with the scrim already gone.
     */
    public static void contextMenu(final Activity a, final View anchor,
                                   float rawX, float rawY,
                                   MenuPreview preview,
                                   List<MenuItem> items) {
        if (!live(a) || anchor == null || items == null
                || items.isEmpty() || !anchor.isAttachedToWindow()) {
            return;
        }
        android.util.DisplayMetrics dm =
                a.getResources().getDisplayMetrics();
        final float density = dm.density > 0 ? dm.density : 1f;
        final float margin = 12f;
        final float pad = 6f;
        final float gap = 10f;

        // Clamp inside the usable area (inside status/nav bars),
        // not the physical screen: placement runs in inset space,
        // then the origin is added back for showAtLocation.
        float insetL = 0f, insetT = 0f, insetR = 0f, insetB = 0f;
        android.view.WindowInsets insets = anchor.getRootWindowInsets();
        if (insets != null) {
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets bars = insets.getInsets(
                        android.view.WindowInsets.Type.systemBars());
                insetL = bars.left / density;
                insetT = bars.top / density;
                insetR = bars.right / density;
                insetB = bars.bottom / density;
            } else {
                insetL = insets.getSystemWindowInsetLeft() / density;
                insetT = insets.getSystemWindowInsetTop() / density;
                insetR = insets.getSystemWindowInsetRight() / density;
                insetB = insets.getSystemWindowInsetBottom() / density;
            }
        }
        final float screenW = dm.widthPixels / density - insetL - insetR;
        final float screenH = dm.heightPixels / density - insetT - insetB;

        int[] loc = new int[2];
        anchor.getLocationOnScreen(loc);
        final float anchorX = loc[0] / density - insetL;
        final float anchorY = loc[1] / density - insetT;
        final float anchorW = anchor.getWidth() / density;
        final float anchorH = anchor.getHeight() / density;
        final float focusX = rawX >= 0 ? rawX / density - insetL
                : anchorX + anchorW / 2f;
        final float focusY = rawY >= 0 ? rawY / density - insetT
                : anchorY + anchorH / 2f;

        // Compact menu, widening a little with font scale so labels
        // keep room; preview mirrors the card width (capped).
        float menuW = Math.min(
                252f + Math.max(0f, Ui.fontScale(a) - 1f) * 56f,
                screenW - 2f * margin - 2f * pad);
        float previewW = preview == null ? 0f
                : Math.min(Math.max(menuW, anchorW),
                        Math.min(348f, screenW - 2f * margin - 2f * pad));
        float contentW = Math.max(menuW, previewW) + 2f * pad;

        final LinearLayout menuCard = buildMenuCard(a, items);
        final LinearLayout previewCard = preview == null ? null
                : buildPreviewCard(a, preview);
        menuCard.measure(
                View.MeasureSpec.makeMeasureSpec(Ui.dp(a, menuW),
                        View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0,
                        View.MeasureSpec.UNSPECIFIED));
        float menuH = menuCard.getMeasuredHeight() / density;
        float previewH = 0f;
        if (previewCard != null) {
            previewCard.measure(
                    View.MeasureSpec.makeMeasureSpec(Ui.dp(a, previewW),
                            View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0,
                            View.MeasureSpec.UNSPECIFIED));
            previewH = previewCard.getMeasuredHeight() / density;
        }

        final MenuLogic.Placement place = MenuLogic.place(
                screenW, screenH, margin, anchorX, anchorY, anchorH,
                focusY, contentW, previewH, menuH, gap, pad);

        // Assemble preview + menu in the chosen order.
        final LinearLayout root = Ui.column(a);
        root.setClipChildren(false);
        root.setClipToPadding(false);
        int padPx = Ui.dp(a, pad);
        root.setPadding(padPx, padPx, padPx, padPx);
        LinearLayout.LayoutParams menuLp = new LinearLayout.LayoutParams(
                Ui.dp(a, menuW), ViewGroup.LayoutParams.WRAP_CONTENT);
        menuLp.gravity = Gravity.START;
        if (place.showPreview && previewCard != null) {
            LinearLayout.LayoutParams previewLp =
                    new LinearLayout.LayoutParams(Ui.dp(a, previewW),
                            ViewGroup.LayoutParams.WRAP_CONTENT);
            previewLp.gravity = Gravity.START;
            if (place.menuAbove) {
                root.addView(menuCard, menuLp);
                previewLp.topMargin = Ui.dp(a, gap);
                root.addView(previewCard, previewLp);
            } else {
                root.addView(previewCard, previewLp);
                menuLp.topMargin = Ui.dp(a, gap);
                root.addView(menuCard, menuLp);
            }
        } else {
            root.addView(menuCard, menuLp);
        }

        // Scrim: radial vignette dim + faint accent wash (blur-look
        // without a real blur). One window under the menu.
        final FrameLayout scrimView = new FrameLayout(a);
        GradientDrawable vignette = new GradientDrawable();
        vignette.setShape(GradientDrawable.RECTANGLE);
        vignette.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        vignette.setGradientCenter(0.5f, 0.42f);
        vignette.setGradientRadius(
                Math.max(dm.widthPixels, dm.heightPixels) * 0.78f);
        vignette.setColors(Ui.DARK
                ? new int[]{0x400A0F1E, 0x73000000}
                : new int[]{0x2614201D, 0x4D14201D});
        scrimView.setBackground(vignette);
        View wash = new View(a);
        GradientDrawable washBg = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{withAlpha(Ui.TEAL, Ui.DARK ? 26 : 18),
                        0x00000000,
                        withAlpha(Ui.VIOLET, Ui.DARK ? 30 : 20)});
        wash.setBackground(washBg);
        wash.setClickable(false);   // taps fall through to the scrim
        scrimView.addView(wash, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        final PopupWindow scrim = new PopupWindow(scrimView,
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT, false);
        scrim.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        scrim.setAnimationStyle(0);
        scrim.setTouchable(true);

        final int contentWPx = Ui.dp(a, contentW);
        final int contentHPx = Ui.dp(a, place.totalH);
        final PopupWindow popup = new PopupWindow(root, contentWPx,
                contentHPx, true);
        popup.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        popup.setOutsideTouchable(true);
        popup.setAnimationStyle(0);   // Motion owns entrance/exit
        popup.setElevation(Ui.dp(a, 24));

        final Handler handler = new Handler(Looper.getMainLooper());
        final MenuLogic.Once acted = new MenuLogic.Once();
        final boolean[] exiting = {false};
        final boolean[] finished = {false};
        // Action chosen by a row tap, held across the exit spring
        // so a Back/outside dismiss mid-exit cannot swallow it.
        final Runnable[] pendingAction = new Runnable[1];

        // Single teardown for every path. Sets finished BEFORE
        // dismissing so the OnDismissListener re-entry is a no-op,
        // and always takes the scrim down with the menu.
        final java.util.function.Consumer<Runnable> finish = action -> {
            if (finished[0]) return;
            finished[0] = true;
            handler.removeCallbacksAndMessages(null);
            Motion.cancel(root);
            Motion.cancel(scrimView);
            try { if (popup.isShowing()) popup.dismiss(); }
            catch (Exception ignored) {}
            try { if (scrim.isShowing()) scrim.dismiss(); }
            catch (Exception ignored) {}
            Runnable run = action != null ? action : pendingAction[0];
            pendingAction[0] = null;
            // The action runs with both windows already gone and
            // (see exit) outside Motion's ticker. Re-check the
            // activity is still live — it may have finished
            // during the exit spring — and never let a row action
            // (pin rerender, share chooser, editor, confirm
            // dialog) take the whole app down with it.
            if (run != null && live(a)) {
                try { run.run(); } catch (Exception ignored) {}
            }
        };

        // Exit spring, then finish+action. Handler fallback bounds
        // it: a dropped spring end can never strand the dim or
        // swallow the action (V4.2.2 lesson).
        final java.util.function.Consumer<Runnable> exit = action -> {
            if (exiting[0] || finished[0]) return;
            exiting[0] = true;
            pendingAction[0] = action;
            if (Motion.reducedMotion(a)) {
                finish.accept(action);
                return;
            }
            // CRITICAL (V4.3.2 crash): done must NOT run finish
            // synchronously. As the root spring's end action it
            // executes inside Motion's ticker loop, where finish's
            // Motion.cancel(scrimView) — the scrim spring settles
            // the same frame and is still in the running list —
            // shrinks that list under the loop index and crashes
            // the Choreographer callback after the action ran.
            // Posting to the Handler runs teardown + action once
            // the ticker frame has returned. The 420ms fallback
            // below posts the same way, so every path is safe.
            final Runnable done =
                    () -> handler.post(() -> finish.accept(action));
            Motion.to(scrimView, 0f, Float.NaN, Float.NaN, Float.NaN,
                    MotionLogic.EXIT);
            Motion.to(root, 0f, Float.NaN,
                    Ui.dp(a, place.menuAbove ? -6 : 6), 0.96f,
                    MotionLogic.EXIT, 0L, done);
            handler.postDelayed(done, 420L);
        };

        // Back / outside tap: PopupWindow dismisses itself — take
        // the scrim down synchronously in the same beat.
        popup.setOnDismissListener(() -> {
            if (!finished[0]) finish.accept(null);
        });
        // Dismiss layers, all sides (V4.3.2): the full-screen
        // scrim catches taps outside the popup window, outside-
        // touch/Back dismiss via the listener above, and the
        // popup root catches taps INSIDE its window but outside
        // both cards — the strip right of the (narrower) menu
        // card, the gap between cards, the root padding. That
        // strip used to be dead: inside the popup bounds (no
        // outside-touch) yet above the scrim window (no scrim
        // click), so tap-away on the right did nothing. The
        // preview/menu cards consume only their own bounds
        // (preview tap dismisses by its own listener; menu card
        // background is clickable-but-inert in buildMenuCard),
        // and rows consume theirs, so root only ever sees
        // genuine tap-away.
        scrimView.setClickable(true);
        scrimView.setOnClickListener(v -> exit.accept(null));
        root.setClickable(true);
        root.setFocusable(false);
        root.setOnClickListener(v -> exit.accept(null));
        if (previewCard != null) {
            previewCard.setOnClickListener(v -> exit.accept(null));
        }
        // Rows were built before the exit machinery existed; wire
        // their taps now (tag = MenuItem). First tap wins.
        for (int i = 0; i < menuCard.getChildCount(); i++) {
            View child = menuCard.getChildAt(i);
            Object tag = child.getTag();
            if (tag instanceof MenuItem) {
                final MenuItem item = (MenuItem) tag;
                child.setOnClickListener(v -> {
                    if (!acted.tryFire()) return;
                    Motion.tick(v);
                    exit.accept(item.action);
                });
            }
        }

        final int xPx = Math.round((place.x + insetL) * density);
        final int yPx = Math.round((place.y + insetT) * density);
        // Pose before show: first frame is already mid-entrance,
        // pivoting on the anchor/finger point.
        root.setPivotX(Math.max(0, Math.min(contentWPx,
                (focusX + insetL) * density - xPx)));
        root.setPivotY(Math.max(0, Math.min(contentHPx,
                (focusY + insetT) * density - yPx)));
        boolean reduced = Motion.reducedMotion(a);
        if (!reduced) {
            scrimView.setAlpha(0f);
            root.setAlpha(0f);
            root.setScaleX(0.96f);
            root.setScaleY(0.96f);
            root.setTranslationY(Ui.dp(a, place.menuAbove ? 10 : -10));
            if (previewCard != null && place.showPreview) {
                previewCard.setScaleX(0.98f);
                previewCard.setScaleY(0.98f);
            }
            menuCard.setTranslationY(Ui.dp(a, place.menuAbove ? 8 : -8));
        } else if (previewCard != null && place.showPreview) {
            previewCard.setScaleX(1.02f);
            previewCard.setScaleY(1.02f);
        }
        try {
            scrim.showAtLocation(anchor, Gravity.NO_GRAVITY, 0, 0);
            popup.showAtLocation(anchor, Gravity.NO_GRAVITY, xPx, yPx);
        } catch (Exception e) {
            // Anchor window gone mid-gesture: leave nothing behind.
            finish.accept(null);
            return;
        }
        anchor.performHapticFeedback(
                HapticFeedbackConstants.LONG_PRESS);
        if (!reduced) {
            Motion.to(scrimView, 1f, Float.NaN, Float.NaN, Float.NaN,
                    MotionLogic.SNAPPY);
            Motion.to(root, 1f, Float.NaN, 0f, 1f, MotionLogic.SNAPPY);
            if (previewCard != null && place.showPreview) {
                // Lifted: settles a touch larger than the card was.
                Motion.to(previewCard, Float.NaN, Float.NaN, Float.NaN,
                        1.02f, MotionLogic.SNAPPY);
            }
            Motion.to(menuCard, Float.NaN, Float.NaN, 0f, Float.NaN,
                    MotionLogic.GENTLE);
        }
    }

    private static int withAlpha(int color, int alpha) {
        return Color.argb(Math.max(0, Math.min(255, alpha)),
                Color.red(color), Color.green(color), Color.blue(color));
    }

    /** Blend two ARGB colours (t = weight of {@code over}). */
    private static int blend(int base, int over, float t) {
        float u = 1f - t;
        return Color.argb(
                Math.round(Color.alpha(base) * u + Color.alpha(over) * t),
                Math.round(Color.red(base) * u + Color.red(over) * t),
                Math.round(Color.green(base) * u + Color.green(over) * t),
                Math.round(Color.blue(base) * u + Color.blue(over) * t));
    }

    private static GradientDrawable menuCardBg(Activity a) {
        int[] colors = Ui.DARK
                ? new int[]{MENU_BG_TOP_DARK, MENU_BG_BOT_DARK}
                : new int[]{MENU_BG_TOP_LIGHT, MENU_BG_BOT_LIGHT};
        GradientDrawable g = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR, colors);
        g.setCornerRadius(Ui.dp(a, 22));
        g.setStroke(Math.max(1, Ui.dp(a, 1)),
                Ui.DARK ? 0x66FFFFFF : 0x2A14201D);
        return g;
    }

    /**
     * Compact glass menu card: rows with the icon in a soft tinted
     * circle, hairlines inset to the label, destructive rows red
     * and separated by a wider gap. Row taps are wired by
     * contextMenu() via the MenuItem tag.
     */
    private static LinearLayout buildMenuCard(Activity a,
                                              List<MenuItem> items) {
        LinearLayout card = Ui.column(a);
        card.setBackground(menuCardBg(a));
        card.setElevation(Ui.dp(a, 16));
        card.setClipToOutline(true);
        // Consume taps on the card's own bounds (padding,
        // dividers) so they don't fall through to the root
        // dismiss layer; rows handle their own taps. No
        // listener = inert, exactly like tapping a real menu's
        // background.
        card.setClickable(true);
        card.setFocusable(false);
        int pad = Ui.dp(a, 6);
        card.setPadding(pad, pad, pad, pad);
        for (int i = 0; i < items.size(); i++) {
            MenuItem item = items.get(i);
            if (i > 0) {
                // Hairline inset to the label column; a wider
                // breathing gap separates the destructive row.
                View divider = new View(a);
                divider.setBackgroundColor(Ui.STROKE);
                LinearLayout.LayoutParams dlp =
                        new LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                Math.max(1, Ui.dp(a, 1)));
                dlp.leftMargin = Ui.dp(a, 56);
                dlp.rightMargin = Ui.dp(a, 14);
                int gapDp = item.destructive ? 7 : 2;
                dlp.topMargin = Ui.dp(a, gapDp);
                dlp.bottomMargin = Ui.dp(a, gapDp);
                divider.setLayoutParams(dlp);
                card.addView(divider);
            }
            card.addView(menuRow(a, item));
        }
        return card;
    }

    private static LinearLayout menuRow(Activity a, MenuItem item) {
        LinearLayout row = Ui.row(a);
        row.setTag(item);
        // Press highlight only (no scale dip — a full-width row
        // shrinking reads as a glitch, iOS just highlights).
        StateListDrawable bg = new StateListDrawable();
        bg.addState(new int[]{android.R.attr.state_pressed},
                Ui.shape(Ui.pressedFill(), 16, a));
        bg.addState(new int[]{},
                Ui.shape(Color.TRANSPARENT, 16, a));
        row.setBackground(bg);
        row.setPadding(Ui.dp(a, 10), Ui.dp(a, 8),
                Ui.dp(a, 14), Ui.dp(a, 8));
        // 52dp floor, grows with font scale (padding + label).
        row.setMinimumHeight(Ui.dp(a, 52));
        row.setClickable(true);
        row.setFocusable(true);
        row.setContentDescription(item.label
                + (item.checked ? SettingsScreen.t(", selected", "، محدّد") : ""));

        // Icon in a soft tinted circle.
        FrameLayout circle = new FrameLayout(a);
        GradientDrawable circleBg = new GradientDrawable();
        circleBg.setShape(GradientDrawable.OVAL);
        circleBg.setColor(withAlpha(item.tint, Ui.DARK ? 44 : 34));
        circleBg.setStroke(Math.max(1, Ui.dp(a, 1)),
                withAlpha(item.tint, Ui.DARK ? 80 : 64));
        circle.setBackground(circleBg);
        int circleSize = Ui.dp(a, 34);
        circle.setLayoutParams(new LinearLayout.LayoutParams(
                circleSize, circleSize));
        View icon = Icons.make(a, item.icon, item.tint, 18);
        circle.addView(icon, new FrameLayout.LayoutParams(
                Ui.dp(a, 18), Ui.dp(a, 18), Gravity.CENTER));
        row.addView(circle);

        TextView label = Ui.text(a, item.label, 16,
                item.destructive ? Ui.RED : Ui.TEXT, item.destructive);
        label.setPadding(Ui.dp(a, 12), 0, 0, 0);
        Ui.singleLine(label);
        row.addView(label, Ui.weight(1f));

        if (item.checked) {
            row.addView(Icons.make(a, "check", item.tint, 18));
        }
        return row;
    }

    /** Lifted preview: accent bar, title, snippet, meta line. */
    private static LinearLayout buildPreviewCard(Activity a,
                                                 MenuPreview preview) {
        LinearLayout card = Ui.column(a);
        int top = Ui.DARK ? MENU_BG_TOP_DARK : MENU_BG_TOP_LIGHT;
        int bot = Ui.DARK ? MENU_BG_BOT_DARK : MENU_BG_BOT_LIGHT;
        GradientDrawable bg = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{blend(top, preview.accent, 0.16f),
                        blend(bot, preview.accent, 0.06f)});
        bg.setCornerRadius(Ui.dp(a, 22));
        bg.setStroke(Math.max(1, Ui.dp(a, 1)),
                withAlpha(preview.accent, Ui.DARK ? 110 : 90));
        card.setBackground(bg);
        card.setElevation(Ui.dp(a, 20));
        card.setClipToOutline(true);
        card.setClickable(true);
        card.setContentDescription(preview.title);
        card.setPadding(Ui.dp(a, 16), Ui.dp(a, 15),
                Ui.dp(a, 16), Ui.dp(a, 15));

        LinearLayout row = Ui.row(a);
        row.setGravity(Gravity.TOP);
        View strip = new View(a);
        strip.setBackground(Ui.shape(preview.accent, 999, a));
        LinearLayout.LayoutParams stripLp = new LinearLayout.LayoutParams(
                Ui.dp(a, 4), ViewGroup.LayoutParams.MATCH_PARENT);
        stripLp.rightMargin = Ui.dp(a, 13);
        stripLp.topMargin = Ui.dp(a, 3);
        stripLp.bottomMargin = Ui.dp(a, 3);
        row.addView(strip, stripLp);

        LinearLayout mid = Ui.column(a);
        TextView title = Ui.text(a,
                preview.title == null || preview.title.trim().isEmpty()
                        ? SettingsScreen.t("Untitled", "بلا عنوان") : preview.title.trim(),
                17, Ui.TEXT, true);
        title.setMaxLines(1);
        title.setEllipsize(TextUtils.TruncateAt.END);
        mid.addView(title);
        String snippet = preview.snippet == null ? ""
                : preview.snippet.replaceAll("\\s+", " ").trim();
        if (!snippet.isEmpty()) {
            TextView snip = Ui.text(a, snippet, 14, Ui.MUTED, false);
            snip.setMaxLines(2);
            snip.setEllipsize(TextUtils.TruncateAt.END);
            snip.setPadding(0, Ui.dp(a, 5), Ui.dp(a, 4), 0);
            mid.addView(snip);
        }
        if (preview.meta != null && !preview.meta.trim().isEmpty()) {
            LinearLayout foot = Ui.row(a);
            foot.setPadding(0, Ui.dp(a, 10), 0, 0);
            View dot = new View(a);
            dot.setBackground(Ui.shape(preview.accent, 999, a));
            LinearLayout.LayoutParams dotLp =
                    new LinearLayout.LayoutParams(
                            Ui.dp(a, 7), Ui.dp(a, 7));
            dotLp.rightMargin = Ui.dp(a, 7);
            foot.addView(dot, dotLp);
            TextView meta = Ui.text(a, preview.meta.trim(), 12,
                    preview.metaColor, false);
            Ui.singleLine(meta);
            foot.addView(meta, Ui.weight(1f));
            mid.addView(foot);
        }
        row.addView(mid, Ui.weight(1f));
        card.addView(row);
        return card;
    }

    /** Near-opaque glass so dialog text stays readable over any screen. */
    private static GradientDrawable surfaceBg(Activity a) {
        int[] colors = Ui.DARK
                ? new int[]{0xF21B2740, 0xF2121B2E}
                : new int[]{0xFAFFFFFF, 0xF2F4F8F5};
        GradientDrawable g = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR, colors);
        g.setCornerRadius(Ui.dp(a, Ui.R_DIALOG));
        g.setStroke(Math.max(1, Ui.dp(a, 1)), Ui.STROKE);
        return g;
    }

    private static TextView titleView(Activity a, String title) {
        TextView t = Ui.text(a, title == null ? "" : title, 20, Ui.TEXT, true);
        t.setLetterSpacing(CurrencyScreen.arabic() ? 0f : -0.01f);
        return t;
    }

    /** Cancel (ghost) + positive (accent gradient / destructive red) pills. */
    private static LinearLayout buttonRow(Activity a, String positive,
                                          boolean destructive,
                                          Runnable onPositive,
                                          Runnable onCancel) {
        LinearLayout row = Ui.row(a);
        Button cancel = pill(a, SettingsScreen.t("Cancel", "إلغاء"), false, false);
        LinearLayout.LayoutParams clp = Ui.weight(1f);
        clp.setMarginEnd(Ui.dp(a, 12));
        cancel.setLayoutParams(clp);
        cancel.setOnClickListener(v -> onCancel.run());
        row.addView(cancel);

        Button ok = pill(a, positive == null ? SettingsScreen.t("OK", "موافق") : positive, true, destructive);
        LinearLayout.LayoutParams olp = Ui.weight(1f);
        ok.setLayoutParams(olp);
        ok.setOnClickListener(v -> onPositive.run());
        row.addView(ok);
        return row;
    }

    private static Button pill(Activity a, String label, boolean primary,
                               boolean destructive) {
        Button b = new Button(a);
        b.setText(label);
        b.setTextSize(15);
        b.setAllCaps(false);
        b.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        b.setMinHeight(Ui.dp(a, 50));
        b.setStateListAnimator(null);
        if (destructive) {
            b.setTextColor(Theme.ON_DANGER);
            StateListDrawable s = new StateListDrawable();
            s.addState(new int[]{android.R.attr.state_pressed},
                    Ui.shape(Theme.DANGER_PRESSED, 999, a));
            s.addState(new int[]{}, Ui.shape(Theme.DANGER, 999, a));
            b.setBackground(s);
        } else if (primary) {
            b.setTextColor(Ui.ON_ACCENT);
            StateListDrawable s = new StateListDrawable();
            s.addState(new int[]{android.R.attr.state_pressed},
                    Ui.shape(Ui.ACCENT_1, 999, a));
            s.addState(new int[]{}, Ui.accentGradient(a, 999));
            b.setBackground(s);
        } else {
            b.setTextColor(Ui.TEXT);
            b.setBackground(Ui.pressable(a, Ui.CARD, Ui.pressedFill(), 999));
        }
        Ui.pressFeedback(b);
        return b;
    }
}
