// Orbit · Ahmed Radi
package com.ahmed.zenallinone;

import android.content.Context;
import android.graphics.*;
import android.os.Build;
import android.view.View;
import android.view.ViewOutlineProvider;

/** Dock surface: blurred page behind a tint on API 31+, near-opaque below. */
class DockGlass extends View {
    private final BlurTarget page;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private RenderNode blur;
    private final int[] me = new int[2], under = new int[2];
    private boolean dark;

    DockGlass(Context c, BlurTarget page) {
        super(c);
        this.page = page;
        setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View v, Outline o) {
                o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), v.getHeight() / 2f);
            }
        });
        setClipToOutline(true);
    }

    void setDark(boolean d) {
        dark = d;
        invalidate();
    }

    @Override protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        boolean glass = Build.VERSION.SDK_INT >= 31 && c.isHardwareAccelerated()
                && page.node != null && page.node.hasDisplayList();
        if (glass) {
            if (blur == null) {
                blur = new RenderNode("dock-blur");
                float r = Ui.dp(getContext(), 22);
                blur.setRenderEffect(RenderEffect.createBlurEffect(r, r, Shader.TileMode.CLAMP));
            }
            getLocationInWindow(me);
            page.getLocationInWindow(under);
            blur.setPosition(0, 0, w, h);
            RecordingCanvas rc = blur.beginRecording();
            rc.drawColor(Ui.BG);
            rc.translate(under[0] - me[0], under[1] - me[1]);
            rc.drawRenderNode(page.node);
            blur.endRecording();
            c.drawRenderNode(blur);
        }
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(dark ? (glass ? 0xE613171D : 0xF513171D)
                : (glass ? 0xD9FFFFFF : 0xF5EAECEF));
        c.drawRect(0, 0, w, h, paint);
        float one = Ui.dp(getContext(), 1);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(one);
        paint.setColor(dark ? 0x24FFFFFF : 0x1F11141A);
        c.drawRoundRect(one / 2, one / 2, w - one / 2, h - one / 2, h / 2f, h / 2f, paint);
    }
}
