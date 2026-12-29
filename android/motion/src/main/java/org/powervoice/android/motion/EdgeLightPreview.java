// SPDX-License-Identifier: GPL-3.0-only
package org.powervoice.android.motion;

import android.app.Activity;
import android.os.Build;
import android.widget.FrameLayout;

public final class EdgeLightPreview {
    private EdgeLightPreview() {}

    public static void show(Activity activity, EdgeLightView.Colors colors) {
        show(activity, colors, null);
    }

    public static void show(Activity activity, EdgeLightView.Colors colors, Runnable completion) {
        FrameLayout content = activity.findViewById(android.R.id.content);
        if (content.findViewWithTag(EdgeLightPreview.class) != null) {
            return;
        }
        EdgeLightView pulse = new EdgeLightView(activity, colors);
        pulse.setTag(EdgeLightPreview.class);
        pulse.setAlpha(EdgeLightView.DEFAULT_OPACITY);
        var window = activity.getWindow();
        var params = window.getAttributes();
        int oldMode = params.preferredDisplayModeId;
        float oldRate = params.preferredRefreshRate;
        boolean balanced = Build.VERSION.SDK_INT >= 35 && params.isFrameRatePowerSavingsBalanced();
        boolean changed = pulse.requestMode(content.getDisplay(), params);
        if (changed) window.setAttributes(params);
        content.addView(pulse, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        pulse.play(() -> {
            content.removeView(pulse);
            if (changed && !activity.isDestroyed()) {
                var current = window.getAttributes();
                current.preferredDisplayModeId = oldMode;
                current.preferredRefreshRate = oldRate;
                if (Build.VERSION.SDK_INT >= 35) current.setFrameRatePowerSavingsBalanced(balanced);
                window.setAttributes(current);
            }
            if (completion != null) {
                completion.run();
            }
        });
    }

    public static void cancel(Activity activity) {
        FrameLayout content = activity.findViewById(android.R.id.content);
        EdgeLightView pulse = content.findViewWithTag(EdgeLightPreview.class);
        if (pulse != null) {
            pulse.cancel();
        }
    }
}
