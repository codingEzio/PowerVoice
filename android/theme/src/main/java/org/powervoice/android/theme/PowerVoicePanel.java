// SPDX-License-Identifier: GPL-3.0-only
package org.powervoice.android.theme;

import android.app.Activity;
import android.graphics.Insets;
import android.os.Build;
import android.view.View;
import android.view.WindowInsets;

/** Mounts the shared visual panel. The activity supplies labels, state and click handlers. */
public final class PowerVoicePanel {
    private PowerVoicePanel() {}

    public static void mount(Activity activity) {
        activity.setContentView(R.layout.activity_powervoice);
        View screen = activity.requireViewById(R.id.screen);
        screen.setOnApplyWindowInsetsListener((view, windowInsets) -> {
            if (Build.VERSION.SDK_INT >= 30) {
                Insets bars = windowInsets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            }
            return windowInsets;
        });
        screen.requestApplyInsets();
    }
}
