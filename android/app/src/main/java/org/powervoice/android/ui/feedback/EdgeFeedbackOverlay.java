// SPDX-License-Identifier: GPL-3.0-only
package org.powervoice.android.ui.feedback;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.PixelFormat;
import android.hardware.display.DisplayManager;
import android.hardware.input.InputManager;
import android.os.Build;
import android.util.Log;
import android.view.ContextThemeWrapper;
import android.view.Display;
import android.view.WindowManager;

import org.powervoice.android.motion.EdgeLightView;
import org.powervoice.android.motion.EdgeLightWarmup;
import org.powervoice.android.theme.Appearance;

final class EdgeFeedbackOverlay {
    // One window keeps the combined opacity below Android's touch-through limit.
    private static EdgeLightView visible;
    private static long visiblePress;

    static void warmUp(Context context) {
        Context styled = new ContextThemeWrapper(context, Appearance.themeFor(context));
        EdgeLightWarmup.render(styled, EdgeLightAppearance.colors(styled));
    }

    static void show(Context context, long pressId) {
        if (visible != null) {
            visible.cancel();
        }
        try {
            DisplayManager displays = context.getSystemService(DisplayManager.class);
            Display display = displays == null ? null : displays.getDisplay(Display.DEFAULT_DISPLAY);
            Context overlay = windowContext(context, display);
            WindowManager windows = overlay.getSystemService(WindowManager.class);
            if (windows == null) {
                return;
            }
            Context styled = new ContextThemeWrapper(overlay, Appearance.themeFor(context));
            EdgeLightView pulse = new EdgeLightView(styled, EdgeLightAppearance.colors(styled));
            windows.addView(pulse, layoutParams(context, display));
            visible = pulse;
            visiblePress = pressId;
            pulse.play(() -> dismiss(windows, pulse));
        } catch (WindowManager.BadTokenException | WindowManager.InvalidDisplayException
                 | IllegalArgumentException | SecurityException error) {
            Log.w("PowerVoice", "The edge effect could not be shown.", error);
        }
    }

    static void cancel(long pressId) {
        if (visible != null && visiblePress == pressId) {
            visible.cancel();
        }
    }

    private static Context windowContext(Context context, Display display) {
        if (Build.VERSION.SDK_INT >= 30 && display != null) {
            return context.createDisplayContext(display)
                    .createWindowContext(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, null);
        }
        return context;
    }

    private static WindowManager.LayoutParams layoutParams(Context context, Display display) {
        WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                PixelFormat.TRANSLUCENT);
        params.setTitle("PowerVoice Edge Feedback");
        params.alpha = EdgeLightView.DEFAULT_OPACITY;
        if (ValueAnimator.areAnimatorsEnabled()) {
            params.preferredRefreshRate = EdgeLightView.preferredFrameRate(display);
        }
        params.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        if (Build.VERSION.SDK_INT >= 30) {
            params.setFitInsetsTypes(0);
        }
        if (Build.VERSION.SDK_INT >= 31) {
            InputManager input = context.getSystemService(InputManager.class);
            if (input != null) {
                params.alpha = Math.min(params.alpha, input.getMaximumObscuringOpacityForTouch());
            }
        }
        return params;
    }

    private static void dismiss(WindowManager windows, EdgeLightView pulse) {
        visible = null;
        try {
            windows.removeViewImmediate(pulse);
        } catch (IllegalArgumentException detached) {
            // The system can remove the window when the display turns off.
        }
    }
}
