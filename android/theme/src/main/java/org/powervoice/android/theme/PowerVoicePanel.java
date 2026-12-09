// SPDX-License-Identifier: GPL-3.0-only
package org.powervoice.android.theme;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Insets;
import android.os.Build;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;

/** Mounts the shared visual panel. The activity supplies labels, state and click handlers. */
public final class PowerVoicePanel {
    private PowerVoicePanel() {}

    public static void mount(Activity activity) {
        activity.setContentView(R.layout.activity_powervoice);
        configureEdgeToEdge(activity);
        View screen = activity.requireViewById(R.id.screen);
        screen.setOnApplyWindowInsetsListener((view, windowInsets) -> {
            if (Build.VERSION.SDK_INT >= 30) {
                Insets bars = windowInsets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            }
            return windowInsets;
        });
        screen.requestApplyInsets();
        new Appearance(activity).bindInline();
    }

    @SuppressWarnings("deprecation")
    private static void configureEdgeToEdge(Activity activity) {
        Window window = activity.getWindow();
        if (window == null) {
            return;
        }
        if (Build.VERSION.SDK_INT < 35) {
            window.setStatusBarColor(Color.TRANSPARENT);
            window.setNavigationBarColor(Color.TRANSPARENT);
        }
        if (Build.VERSION.SDK_INT >= 29) {
            window.setNavigationBarContrastEnforced(false);
        }
        if (Build.VERSION.SDK_INT >= 30) {
            window.setDecorFitsSystemWindows(false);
            WindowInsetsController controller = window.getInsetsController();
            if (controller != null) {
                boolean dark = Appearance.isDarkTheme(activity);
                int mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                        | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                controller.setSystemBarsAppearance(dark ? 0 : mask, mask);
            }
        }
    }
}
