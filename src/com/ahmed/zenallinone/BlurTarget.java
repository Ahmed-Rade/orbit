// Orbit · Ahmed Radi
package com.ahmed.zenallinone;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.RecordingCanvas;
import android.graphics.RenderNode;
import android.os.Build;
import android.widget.FrameLayout;

/** Page container whose children are recorded once, so glass above can sample them on the GPU. */
class BlurTarget extends FrameLayout {
    /** Null below API 31. */
    final RenderNode node;

    BlurTarget(Context c) {
        super(c);
        node = Build.VERSION.SDK_INT >= 31 ? new RenderNode("orbit-page") : null;
        if (node != null) node.setClipToBounds(false); // immersive pages reach into the padding
    }

    @Override protected void dispatchDraw(Canvas canvas) {
        if (node == null || !canvas.isHardwareAccelerated()) {
            super.dispatchDraw(canvas);
            return;
        }
        node.setPosition(0, 0, getWidth(), getHeight());
        RecordingCanvas c = node.beginRecording();
        try {
            super.dispatchDraw(c);
        } finally {
            node.endRecording();
        }
        canvas.drawRenderNode(node);
    }
}

