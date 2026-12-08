// SPDX-License-Identifier: GPL-3.0-only
package org.powervoice.android.ui.feedback;

import android.content.Context;

import org.powervoice.android.motion.EdgeLightView;
import org.powervoice.android.theme.Appearance;
import org.powervoice.android.theme.R;

/** Connects the app theme's named colors to the renderer's color inputs. */
public final class EdgeLightAppearance {
    private EdgeLightAppearance() {}

    public static EdgeLightView.Colors colors(Context context) {
        return new EdgeLightView.Colors(
                Appearance.color(context, R.attr.pvPulseRim),
                Appearance.color(context, R.attr.pvPulseGlow),
                Appearance.color(context, R.attr.pvPulseOutline));
    }
}
