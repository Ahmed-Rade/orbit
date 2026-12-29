package com.ahmed.zenallinone;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.ViewTreeObserver;
import android.view.WindowInsets;
import android.view.animation.DecelerateInterpolator;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.lang.ref.WeakReference;
import java.util.HashMap;

/**
 * Spotlight feature tour. Screens register real views with {@link #mark};
 * the overlay looks them up by id (latest build wins), so nothing depends
 * on child indexes. A missing anchor (e.g. hidden Today tile) skips the step.
 */
public final class Tour {
    /** Store flag (boolean, rides along in backups). */
    public static final String KEY_SEEN = "tour_seen";

    private static final class Step {
        final String screen, title, body, titleAr, bodyAr;
        final String[] ids;
        Step(String screen, String title, String titleAr, String body, String bodyAr,
                String... ids) {
            this.screen = screen;
            this.title = title;
            this.titleAr = titleAr;
            this.bodyAr = bodyAr;
            this.body = body;
            this.ids = ids;
        }
        String title() { return SettingsScreen.t(title, titleAr); }
        String body() { return SettingsScreen.t(body, bodyAr); }
    }

    private static final Step[] STEPS = {
        new Step("today", "Your day, at a glance", "يومك في لمحة",
                "Today gathers what matters now. Long-press any tile to rearrange or hide it.",
                "تجمع صفحة «اليوم» ما يهمّك الآن. اضغط مطوّلًا على أي بطاقة لإعادة ترتيبها أو إخفائها.",
                "today." + TodayLayoutLogic.GREETING),
        new Step("tools", "Everything in Tools", "كل شيء في الأدوات",
                "Clock, Notes, Calendar, Tasks, weather, currency, calculator, quotes and more live here.",
                "الساعة والملاحظات والتقويم والمهام والطقس والعملات والحاسبة والاقتباسات وغيرها، كلها هنا.",
                "tools.clock", "tools.calc"),
        new Step("clock", "One clock, three tools", "ساعة واحدة بثلاث أدوات",
                "Switch between Alarm, Stopwatch and Countdown.",
                "تنقّل بين المنبّه وساعة الإيقاف والعدّ التنازلي.",
                "clock.tabs"),
        new Step("clock", "Always within reach", "في متناولك دائمًا",
                "The time, alarm sound and vibration stay here on all three tabs.",
                "يبقى الوقت وصوت المنبّه والاهتزاز هنا في التبويبات الثلاثة.",
                "clock.top"),
        new Step("notes", "Catch ideas fast", "دوّن أفكارك بسرعة",
                "Tap to write. Long-press a saved note to pin it to the top.",
                "اضغط لتكتب. اضغط مطوّلًا على ملاحظة محفوظة لتثبيتها في الأعلى.",
                "notes.add"),
        new Step("calendar", "See it your way", "اعرضه كما تريد",
                "Switch between day, week, month and year. Swipe to move through time.",
                "بدّل بين اليوم والأسبوع والشهر والسنة. اسحب للتنقّل بين الفترات.",
                "cal.views"),
        new Step("tasks", "Get it off your mind", "أفرغ ذهنك",
                "Type a task and tap Add. It waits here until you check it off.",
                "اكتب مهمة واضغط «إضافة». ستبقى هنا حتى تنجزها.",
                "task.add"),
        new Step("settings", "Make it yours", "اجعله على ذوقك",
                "Choose light, dark or your phone's setting, and 12 or 24-hour time.",
                "اختر المظهر الفاتح أو الداكن أو حسب الهاتف، وتنسيق 12 أو 24 ساعة.",
                "tools.appearance"),
        new Step("settings", "Orbit on your home screen", "Orbit على شاشتك الرئيسية",
                "Choose how your widgets look. Add them from your launcher's widget menu.",
                "اختر شكل الأدوات المصغّرة، ثم أضفها من قائمة الأدوات المصغّرة في هاتفك.",
                "tools.widgets"),
        new Step("settings", "Alarms you can rely on", "منبّهات يمكنك الاعتماد عليها",
                "Check what your phone allows. Tap a row to open its system setting.",
                "تحقّق مما يسمح به هاتفك. اضغط على أي بند لفتح إعداده في النظام.",
                "settings.alarms"),
        new Step("settings", "Keep your data safe", "حافظ على بياناتك",
                "Export a backup file, and restore from it whenever you need.",
                "صدّر ملف نسخة احتياطية، واستعد منه متى احتجت.",
                "tools.backup"),
    };

    private static final HashMap<String, WeakReference<View>> ANCHORS = new HashMap<>();
    private static Tour active;
    /** Step to resume after an activity recreate; -1 = none. */
    private static int resumeStep = -1;

    public static void mark(View v, String id) {
        ANCHORS.put(id, new WeakReference<>(v));
    }

    // ---- Public hooks ----

    public static void start(MainActivity a) { start(a, 0); }

    /** First launch, or resume after rotation/recreate. */
    public static void maybeStart(final MainActivity a, boolean deepLinked) {
        final int resume = resumeStep;
        resumeStep = -1;
        if (resume < 0 && (deepLinked || a.store.getBool(KEY_SEEN, false))) return;
        a.getWindow().getDecorView().postDelayed(() -> start(a, Math.max(0, resume)),
                resume < 0 ? 500L : 100L);
    }

    private static void start(MainActivity a, int step) {
        if (active != null || a.isFinishing() || a.isDestroyed()) return;
        TodayScreen.consumeBack(); // leave Today edit mode if open
        active = new Tour(a);
        active.attach(Math.min(step, STEPS.length - 1));
    }

    public static boolean consumeBack() {
        if (active == null) return false;
        if (active.index > 0) active.go(active.index - 1, -1);
        else active.finish(true);
        return true;
    }

    /** Leave without marking seen (deep link took over). */
    public static void cancel() {
        resumeStep = -1;
        if (active != null) active.remove();
    }

    public static void onConfigChanged() {
        if (active != null) active.restyle();
    }

    public static void onSaveState() {
        resumeStep = active == null ? -1 : active.index;
    }

    public static void onDestroy(MainActivity a) {
        if (active != null && active.a == a) active.remove();
    }

    // ---- Instance ----

    private final MainActivity a;
    private Overlay overlay;
    private View shell;
    private int index = 0, dir = 1;
    private String screen;
    private boolean waiting, scrolled;

    private Tour(MainActivity a) { this.a = a; }

    private final Runnable giveUp = () -> {
        if (!waiting || active != this) return;
        int next = index + dir;
        if (next < 0) { dir = 1; next = index + 1; }
        if (next >= STEPS.length) finish(true);
        else go(next, dir);
    };

    private void attach(int step) {
        ViewGroup root = (ViewGroup) a.findViewById(android.R.id.content);
        shell = root.getChildAt(0);
        // Keyboard and TalkBack focus stay inside the tour.
        shell.setImportantForAccessibility(
                View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        ((ViewGroup) shell).setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        View focused = a.getCurrentFocus();
        if (focused != null) focused.clearFocus();
        overlay = new Overlay(a);
        root.addView(overlay, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        if (!Motion.reducedMotion(a)) {
            overlay.setAlpha(0f);
            Motion.to(overlay, 1f, Float.NaN, Float.NaN, Float.NaN, MotionLogic.SNAPPY);
        }
        go(step, 1);
    }

    private void go(int i, int direction) {
        index = i;
        dir = direction;
        waiting = true;
        scrolled = false;
        Motion.to(overlay.card, 0f, Float.NaN, Float.NaN, Float.NaN, MotionLogic.EXIT);
        Step s = STEPS[i];
        if (!s.screen.equals(screen)) {
            screen = s.screen;
            open(screen);
        }
        overlay.removeCallbacks(giveUp);
        overlay.postDelayed(giveUp, 900L);
        overlay.invalidate();
    }

    /** Today, Tools and Settings are dock tabs; the rest open over Tools. */
    private void open(String target) {
        switch (target) {
            case "clock":    a.openSub("tools", AlarmScreen::build); break;
            case "notes":    a.openSub("tools", NotesScreen::buildList); break;
            case "calendar": a.openSub("tools", CalendarScreen::build); break;
            case "tasks":    a.openSub("tools", TasksScreen::build); break;
            default:         a.goTab(target); // existing tab transition
        }
    }

    private void restyle() {
        overlay.buildCard();
        overlay.goal.setEmpty(); // force re-place
        overlay.invalidate();
    }

    private void finish(boolean seen) {
        if (seen) a.store.putBool(KEY_SEEN, true);
        resumeStep = -1;
        remove();
        a.goTab("today");
    }

    private void remove() {
        active = null;
        overlay.removeCallbacks(giveUp);
        shell.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_AUTO);
        ((ViewGroup) shell).setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
        ViewParent p = overlay.getParent();
        if (p instanceof ViewGroup) ((ViewGroup) p).removeView(overlay);
    }

    // ---- Overlay: scrim, spotlight and tooltip ----

    private final class Overlay extends FrameLayout
            implements ViewTreeObserver.OnPreDrawListener {
        LinearLayout body;
        ScrollView card;
        final Rect goal = new Rect();
        private final Rect found = new Rect(), one = new Rect();
        private final RectF cur = new RectF(), from = new RectF(), ring = new RectF();
        private final Path path = new Path();
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private ValueAnimator morph;
        private int shownStep = -1, lastW, lastH;
        private View anchor;

        Overlay(Context c) {
            super(c);
            setWillNotDraw(false);
            setClickable(true);
            setFocusable(true);
            setElevation(Ui.dp(c, 32)); // above the dock
            setOutlineProvider(null);
            buildCard();
        }

        void buildCard() {
            if (card != null) removeView(card);
            Context c = getContext();
            body = Ui.column(c);
            int p = Ui.dp(c, 18);
            body.setPadding(p, p, p, p);
            body.setLayoutDirection(CurrencyScreen.arabic()
                    ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
            card = new ScrollView(c);
            card.setVerticalScrollBarEnabled(false);
            // Glass: a soft top-to-bottom sheen with a teal hairline.
            GradientDrawable bg = new GradientDrawable(
                    GradientDrawable.Orientation.TL_BR, Ui.DARK
                    ? new int[]{0xF2263859, 0xEE17223A}
                    : new int[]{0xFCFFFFFF, 0xF2EAF6F8});
            bg.setCornerRadius(Ui.dp(c, Ui.R_DIALOG));
            bg.setStroke(Math.max(1, Ui.dp(c, 1)),
                    (Ui.TEAL & 0x00FFFFFF) | 0x66000000);
            card.setBackground(bg);
            card.setClipToOutline(true);
            card.addView(body);
            card.setAlpha(0f);
            addView(card, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.TOP | Gravity.CENTER_HORIZONTAL));
            shownStep = -1;
        }

        private void fill() {
            Context c = getContext();
            body.removeAllViews();
            Step s = STEPS[index];
            body.addView(Ui.text(c, s.title(), 18, Ui.TEXT, true), Ui.matchWrap());
            TextView text = Ui.text(c, s.body(), 15, Ui.MUTED, false);
            text.setPadding(0, Ui.dp(c, 8), 0, Ui.dp(c, 14));
            body.addView(text, Ui.matchWrap());

            LinearLayout dots = Ui.wrapRow(c);
            ((Ui.FlowRow) dots).setGapsDp(5, 5);
            for (int i = 0; i < STEPS.length; i++) {
                View d = new View(c);
                d.setBackground(Ui.shape(i == index ? Ui.TEAL : Ui.STROKE, 999, c));
                dots.addView(d, Ui.lp(Ui.dp(c, i == index ? 16 : 6), Ui.dp(c, 6)));
            }
            dots.setContentDescription(SettingsScreen.t("Step " + (index + 1) + " of " + STEPS.length,
                    "الخطوة " + (index + 1) + " من " + STEPS.length));
            body.addView(dots);

            LinearLayout buttons = Ui.wrapRow(c);
            buttons.setPadding(0, Ui.dp(c, 14), 0, 0);
            boolean last = index == STEPS.length - 1;
            if (!last) buttons.addView(button(SettingsScreen.t("Skip", "تخطّي"), false, () -> finish(true)));
            if (index > 0) buttons.addView(button(SettingsScreen.t("Back", "السابق"), false, () -> go(index - 1, -1)));
            buttons.addView(button(last ? SettingsScreen.t("Done", "تم") : SettingsScreen.t("Next", "التالي"), true,
                    () -> { if (last) finish(true); else go(index + 1, 1); }));
            body.addView(buttons);
        }

        private Button button(String label, boolean primary, Runnable r) {
            Button b = Ui.button(getContext(), label, primary);
            b.setMinWidth(Ui.dp(getContext(), 84));
            b.setOnClickListener(v -> { if (!waiting) r.run(); });
            return b;
        }

        /** Union of the step's anchors in overlay coordinates. */
        private boolean locate(Rect out) {
            out.setEmpty();
            for (String id : STEPS[index].ids) {
                WeakReference<View> ref = ANCHORS.get(id);
                View v = ref == null ? null : ref.get();
                if (v == null || !v.isAttachedToWindow() || !v.isShown()
                        || v.getWidth() == 0 || v.getHeight() == 0) return false;
                // Layout positions only: entrance transforms don't skew the ring.
                int x = 0, y = 0;
                View n = v;
                while (n != getParent()) {
                    x += n.getLeft();
                    y += n.getTop();
                    if (!(n.getParent() instanceof View)) return false;
                    n = (View) n.getParent();
                    x -= n.getScrollX();
                    y -= n.getScrollY();
                }
                one.set(x, y, x + v.getWidth(), y + v.getHeight());
                out.union(one);
            }
            return !out.isEmpty();
        }

        private ScrollView scroller() {
            WeakReference<View> ref = ANCHORS.get(STEPS[index].ids[0]);
            View v = ref == null ? null : ref.get();
            while (v != null && !(v instanceof ScrollView)) {
                v = v.getParent() instanceof View ? (View) v.getParent() : null;
            }
            return (ScrollView) v;
        }

        @SuppressWarnings("deprecation")
        @Override public boolean onPreDraw() {
            int w = getWidth(), h = getHeight();
            if (w == 0 || !locate(found)) return true;
            View first = ANCHORS.get(STEPS[index].ids[0]).get();
            if (first != anchor) { // rebuilt screen: scroll it into view again
                anchor = first;
                scrolled = false;
            }
            Context c = getContext();
            WindowInsets in = getRootWindowInsets();
            int top = (in == null ? 0 : in.getSystemWindowInsetTop()) + Ui.dp(c, 8);
            h -= in == null ? 0 : in.getSystemWindowInsetBottom();
            int bottom = h - a.dockInset() - Ui.dp(c, 4);
            int gap = Ui.dp(c, 12), pad = Ui.dp(c, 8);

            int cardW = Math.min(w - Ui.dp(c, 32), Ui.dp(c, 420));
            if (shownStep != index) fill();
            int maxH = Math.round((h - top) * 0.6f);
            card.measure(MeasureSpec.makeMeasureSpec(cardW, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(maxH, MeasureSpec.AT_MOST));
            int cardH = card.getMeasuredHeight();
            LayoutParams lp = (LayoutParams) card.getLayoutParams();
            if (lp.width != cardW || lp.height != cardH) {
                lp.width = cardW;
                lp.height = cardH;
                card.setLayoutParams(lp);
            }

            if (!scrolled) {
                scrolled = true;
                ScrollView sv = scroller();
                boolean fits = found.top - pad >= top
                        && found.bottom + pad + gap + cardH <= h - gap;
                if (sv != null && !fits) {
                    int before = sv.getScrollY();
                    sv.scrollBy(0, found.top - pad - top);
                    if (sv.getScrollY() != before) return false; // re-measure
                }
            }

            found.inset(-pad, -pad);
            found.left = Math.max(found.left, Ui.dp(c, 6));
            found.right = Math.min(found.right, w - Ui.dp(c, 6));
            found.top = Math.max(found.top, top);
            found.bottom = Math.min(found.bottom, Math.max(bottom, found.top + pad * 4));
            boolean below = found.bottom + gap + cardH <= h - gap;
            boolean above = found.top - gap - cardH >= top;
            // Oversized target: trim the hole so the card never covers it.
            if (!below && !above) {
                found.bottom = Math.max(found.top + pad * 6, h - cardH - gap * 2);
                below = true;
            }
            float cardY = below
                    ? Math.min(found.bottom + gap, h - cardH - gap)
                    : found.top - gap - cardH;

            boolean changed = !found.equals(goal) || w != lastW || h != lastH;
            if (waiting) {
                waiting = false;
                removeCallbacks(giveUp);
                changed = true;
            }
            if (shownStep != index || changed) {
                boolean fresh = shownStep != index;
                shownStep = index;
                goal.set(found);
                lastW = w;
                lastH = h;
                moveHole();
                if (fresh) {
                    Step s = STEPS[index];
                    announceForAccessibility(s.title() + ". " + s.body());
                    Motion.cancel(card); // so the new start pose sticks
                    boolean still = Motion.reducedMotion(c);
                    card.setAlpha(still ? 1f : 0f);
                    card.setTranslationY(still ? cardY : cardY + Ui.dp(c, 8));
                }
                Motion.to(card, 1f, Float.NaN, cardY, Float.NaN, MotionLogic.SNAPPY);
            }
            return true;
        }

        private void moveHole() {
            if (morph != null) morph.cancel();
            if (cur.isEmpty() || Motion.reducedMotion(getContext())) {
                cur.set(goal);
                invalidate();
                return;
            }
            from.set(cur);
            morph = ValueAnimator.ofFloat(0f, 1f);
            morph.setDuration(260L);
            morph.setInterpolator(new DecelerateInterpolator(1.8f));
            morph.addUpdateListener(an -> {
                float f = (Float) an.getAnimatedValue();
                cur.set(from.left + (goal.left - from.left) * f,
                        from.top + (goal.top - from.top) * f,
                        from.right + (goal.right - from.right) * f,
                        from.bottom + (goal.bottom - from.bottom) * f);
                invalidate();
            });
            morph.start();
        }

        @Override protected void onDraw(Canvas cv) {
            Context c = getContext();
            float r = Ui.dp(c, 22);
            path.rewind();
            path.setFillType(Path.FillType.EVEN_ODD);
            path.addRect(0, 0, getWidth(), getHeight(), Path.Direction.CW);
            if (!cur.isEmpty()) path.addRoundRect(cur, r, r, Path.Direction.CW);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Ui.DARK ? 0xBF000000 : 0x99000000);
            cv.drawPath(path, paint);
            if (cur.isEmpty()) return;
            paint.setStyle(Paint.Style.STROKE);
            int teal = Ui.TEAL;
            for (int i = 3; i >= 1; i--) { // soft glow, no blur layer
                float out = Ui.dp(c, 2) * i;
                ring.set(cur);
                ring.inset(-out, -out);
                paint.setStrokeWidth(Ui.dp(c, 2));
                paint.setColor(Color.argb(80 / i, Color.red(teal),
                        Color.green(teal), Color.blue(teal)));
                cv.drawRoundRect(ring, r + out, r + out, paint);
            }
            paint.setStrokeWidth(Ui.dp(c, 2));
            paint.setColor(teal);
            cv.drawRoundRect(cur, r, r, paint);
        }

        /** Everything outside the tooltip buttons is inert. */
        @Override public boolean onTouchEvent(MotionEvent ev) { return true; }

        @Override protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            getViewTreeObserver().addOnPreDrawListener(this);
        }

        @Override protected void onDetachedFromWindow() {
            getViewTreeObserver().removeOnPreDrawListener(this);
            if (morph != null) morph.cancel();
            super.onDetachedFromWindow();
        }
    }
}
