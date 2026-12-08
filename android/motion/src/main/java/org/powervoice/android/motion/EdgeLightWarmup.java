// SPDX-License-Identifier: GPL-3.0-only
package org.powervoice.android.motion;

import android.content.Context;
import android.graphics.HardwareRenderer;
import android.graphics.PixelFormat;
import android.graphics.RenderNode;
import android.media.ImageReader;
import android.os.Build;
import android.util.Log;

import java.util.concurrent.atomic.AtomicBoolean;

/** Warms the shader pipeline once on a worker without creating a screen window. */
public final class EdgeLightWarmup {
    private static final AtomicBoolean ATTEMPTED = new AtomicBoolean();

    private EdgeLightWarmup() {}

    public static void render(Context context, EdgeLightView.Colors colors) {
        if (Build.VERSION.SDK_INT < 33 || !ATTEMPTED.compareAndSet(false, true)) return;
        final int width = 128;
        final int height = 192;
        try (ImageReader output = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 1)) {
            EdgeLightView view = new EdgeLightView(context, colors);
            view.layout(0, 0, width, height);
            RenderNode frame = new RenderNode("PowerVoice edge warmup");
            frame.setPosition(0, 0, width, height);
            view.draw(frame.beginRecording());
            frame.endRecording();

            HardwareRenderer renderer = new HardwareRenderer();
            try {
                renderer.setOpaque(false);
                renderer.setSurface(output.getSurface());
                renderer.setContentRoot(frame);
                renderer.createRenderRequest().setWaitForPresent(true).syncAndDraw();
            } finally {
                renderer.destroy();
            }
        } catch (RuntimeException error) {
            Log.w("PowerVoice", "Could not warm the edge renderer.", error);
        }
    }
}
