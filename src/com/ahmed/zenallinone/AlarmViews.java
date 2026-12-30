package com.ahmed.zenallinone;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.animation.DecelerateInterpolator;

import java.util.Locale;

/** Orbit · Ahmed Radi. Alarm tool views: switch, time wheel, day grid. */
public final class AlarmViews {
    private AlarmViews() {}

    public interface OnToggle { void onToggle(boolean on); }

    /** Pill switch with a sliding thumb; mirrors itself in RTL. */
    public static final class Toggle extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF track = new RectF();
        private boolean on;
        private float pos;
        private ValueAnimator anim;
        private OnToggle listener;

        public Toggle(Context c, boolean on) {
            super(c);
            this.on = on;
            pos = on ? 1f : 0f;
            setClickable(true);
            setFocusable(true);
            setOnClickListener(v -> {
                setOn(!this.on);
                Motion.tick(this);
                if (listener != null) listener.onToggle(this.on);
            });
        }

        public void setListener(OnToggle l) { listener = l; }

        public void setOn(boolean value) {
            if (on == value) return;
            on = value;
            if (anim != null) anim.cancel();
            float end = on ? 1f : 0f;
            if (!isAttachedToWindow() || Motion.reducedMotion(getContext())) {
                pos = end;
                invalidate();
                return;
            }
            anim = ValueAnimator.ofFloat(pos, end);
            anim.setDuration(180);
            anim.setInterpolator(new DecelerateInterpolator());
            anim.addUpdateListener(a -> {
                pos = (float) a.getAnimatedValue();
                invalidate();
            });
            anim.start();
        }

        @Override
        protected void onMeasure(int w, int h) {
            // 48dp tall touch target around a 32dp track.
            setMeasuredDimension(Ui.dp(getContext(), 56), Ui.dp(getContext(), 48));
        }

        @Override
        protected void onDraw(Canvas cv) {
            float th = Ui.dp(getContext(), 32), w = getWidth();
            float top = (getHeight() - th) / 2f, r = th / 2f;
            track.set(0, top, w, top + th);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(blend(Ui.FAINT, Ui.AMBER, pos));
            paint.setAlpha(Math.round(90 + 165 * pos));
            cv.drawRoundRect(track, r, r, paint);
            float x = r + (w - th) * pos;
            if (getLayoutDirection() == LAYOUT_DIRECTION_RTL) x = w - x;
            paint.setColor(0x33000000);
            cv.drawCircle(x, top + r + Ui.dp(getContext(), 1), r - Ui.dp(getContext(), 3), paint);
            paint.setColor(0xFFFFFFFF);
            cv.drawCircle(x, top + r, r - Ui.dp(getContext(), 4), paint);
        }

        private static int blend(int from, int to, float k) {
            int out = 0xFF000000;
            for (int shift = 0; shift <= 16; shift += 8) {
                int a = from >> shift & 0xFF, b = to >> shift & 0xFF;
                out |= Math.round(a + (b - a) * k) << shift;
            }
            return out;
        }

        @Override
        public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
            super.onInitializeAccessibilityNodeInfo(info);
            info.setClassName("android.widget.Switch");
            info.setCheckable(true);
            info.setChecked(on);
        }
    }

    /** Looping number wheel: swipe, fling, or tap above/below to step. */
    public static final class Wheel extends View {
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint band = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final int min, count, rowPx, slop;
        private final String format;
        private String[] labels;
        private float pos, downY, lastY;
        private int target;
        private boolean dragging;
        private VelocityTracker velocity;
        private ValueAnimator anim;

        public Wheel(Context c, int min, int max, int value, String format, String name) {
            super(c);
            this.min = min;
            this.count = max - min + 1;
            this.format = format;
            rowPx = Ui.dp(c, 56);
            slop = ViewConfiguration.get(c).getScaledTouchSlop();
            target = value - min;
            pos = target;
            text.setTextAlign(Paint.Align.CENTER);
            text.setTypeface(Typeface.create(Typeface.MONOSPACE, Typeface.BOLD));
            band.setColor(Ui.AMBER);
            band.setAlpha(38);
            setFocusable(true);
            setClickable(true);
            this.name = name;
            describe();
        }

        private final String name;

        public int getValue() {
            return min + Math.floorMod(target, count);
        }

        private void describe() {
            setContentDescription(name + " " + getValue());
        }

        @Override
        protected void onMeasure(int w, int h) {
            setMeasuredDimension(resolveSize(Ui.dp(getContext(), 96), w), rowPx * 3);
        }

        @Override
        protected void onDraw(Canvas cv) {
            float cx = getWidth() / 2f, cy = getHeight() / 2f;
            float pad = Ui.dp(getContext(), 4), r = Ui.dp(getContext(), 16);
            rect.set(pad, cy - rowPx / 2f, getWidth() - pad, cy + rowPx / 2f);
            cv.drawRoundRect(rect, r, r, band);
            int centre = Math.round(pos);
            for (int i = centre - 2; i <= centre + 2; i++) {
                float away = i - pos;
                float near = Math.max(0f, 1f - Math.abs(away));
                if (Math.abs(away) >= 1.5f) continue;
                text.setColor(near > 0.5f ? Ui.TEXT : Ui.MUTED);
                text.setAlpha(Math.round(130 + 125 * near));
                text.setTextSize(Ui.dp(getContext(), 24 + 14 * near));
                float y = cy + away * rowPx - (text.ascent() + text.descent()) / 2f;
                int k = Math.floorMod(i, count);
                if (labels == null || labels.length != count) labels = new String[count];
                if (labels[k] == null) labels[k] = String.format(Locale.US, format, min + k);
                cv.drawText(labels[k], cx, y, text);
            }
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    // The dialog scrolls vertically too; keep the gesture here.
                    getParent().requestDisallowInterceptTouchEvent(true);
                    stop();
                    downY = lastY = e.getY();
                    dragging = false;
                    velocity = VelocityTracker.obtain();
                    velocity.addMovement(e);
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (velocity == null) return true;
                    velocity.addMovement(e);
                    if (Math.abs(e.getY() - downY) > slop) dragging = true;
                    if (dragging) move(pos - (e.getY() - lastY) / rowPx);
                    lastY = e.getY();
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    if (velocity == null) return true;
                    int end;
                    if (dragging) {
                        velocity.computeCurrentVelocity(1000);
                        float rows = -velocity.getYVelocity() / rowPx * 0.15f;
                        end = Math.round(pos + Math.max(-12f, Math.min(12f, rows)));
                    } else {
                        int step = e.getActionMasked() == MotionEvent.ACTION_CANCEL ? 0
                                : e.getY() < rowPx ? -1 : e.getY() > 2 * rowPx ? 1 : 0;
                        end = Math.round(pos) + step;
                    }
                    velocity.recycle();
                    velocity = null;
                    settle(end);
                    return true;
                default:
                    return true;
            }
        }

        private void move(float to) {
            if (Math.round(to) != Math.round(pos)) {
                performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            }
            pos = to;
            target = Math.round(to);
            describe();
            invalidate();
        }

        private void settle(int end) {
            stop();
            if (Motion.reducedMotion(getContext())) {
                move(end);
                return;
            }
            anim = ValueAnimator.ofFloat(pos, end);
            anim.setDuration(Math.min(600, 160 + 40 * Math.round(Math.abs(end - pos))));
            anim.setInterpolator(new DecelerateInterpolator(1.6f));
            anim.addUpdateListener(a -> {
                move((float) a.getAnimatedValue());
                target = end; // Save mid-spin takes where it will land.
                describe();
            });
            target = end;
            describe();
            anim.start();
        }

        private void stop() {
            if (anim != null) anim.cancel();
            anim = null;
        }

        @Override
        protected void onDetachedFromWindow() {
            stop();
            super.onDetachedFromWindow();
        }

        @Override
        public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
            super.onInitializeAccessibilityNodeInfo(info);
            info.addAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD);
            info.addAction(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD);
        }

        @Override
        public boolean performAccessibilityAction(int action, Bundle args) {
            if (action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD) {
                settle(target + 1);
                return true;
            }
            if (action == AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD) {
                settle(target - 1);
                return true;
            }
            return super.performAccessibilityAction(action, args);
        }
    }

    /**
     * Equal cells: all children on one row when each gets minCell, else
     * two rows (4 + 3 for the week). Re-measures on rotation by itself.
     */
    public static final class DayGrid extends ViewGroup {
        private final int minCell, cellH, gap;
        private int columns = 1;

        public DayGrid(Context c, int minCellDp) {
            super(c);
            minCell = Ui.dp(c, minCellDp);
            cellH = Ui.dp(c, 44);
            gap = Ui.dp(c, 4);
        }

        @Override
        protected void onMeasure(int widthSpec, int heightSpec) {
            int width = MeasureSpec.getSize(widthSpec), n = getChildCount();
            columns = n * minCell + (n - 1) * gap <= width ? Math.max(1, n) : (n + 1) / 2;
            int cell = Math.max(0, (width - (columns - 1) * gap) / columns);
            for (int i = 0; i < n; i++) {
                getChildAt(i).measure(
                        MeasureSpec.makeMeasureSpec(cell, MeasureSpec.EXACTLY),
                        MeasureSpec.makeMeasureSpec(cellH, MeasureSpec.EXACTLY));
            }
            int rows = (n + columns - 1) / columns;
            setMeasuredDimension(width, rows * cellH + Math.max(0, rows - 1) * gap);
        }

        @Override
        protected void onLayout(boolean changed, int l, int t, int r, int b) {
            boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
            for (int i = 0; i < getChildCount(); i++) {
                View child = getChildAt(i);
                int w = child.getMeasuredWidth();
                int x = (i % columns) * (w + gap);
                if (rtl) x = (r - l) - x - w;
                int y = (i / columns) * (cellH + gap);
                child.layout(x, y, x + w, y + cellH);
            }
        }
    }
}
