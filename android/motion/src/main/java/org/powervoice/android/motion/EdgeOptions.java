// SPDX-License-Identifier: GPL-3.0-only
package org.powervoice.android.motion;

import android.content.Context;
import android.content.SharedPreferences;

/** Immutable for the lifetime of a pulse. No timers or display changes while idle. */
public record EdgeOptions(int style, int tempo, int intensity, boolean highRate) {
    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("edge_light", Context.MODE_PRIVATE);
    }

    public static EdgeOptions read(Context context) {
        SharedPreferences p = prefs(context);
        return new EdgeOptions(p.getInt("style", 0), p.getInt("tempo", 1),
                p.getInt("intensity", 1), p.getBoolean("highRate", true));
    }

    public void save(Context context) {
        prefs(context).edit().putInt("style", style).putInt("tempo", tempo)
                .putInt("intensity", intensity).putBoolean("highRate", highRate).apply();
    }

    public int durationMs(Context context) {
        return switch (tempo) {
            case 0 -> 920;
            case 2 -> 1980;
            default -> context.getResources().getInteger(R.integer.edge_light_duration_ms);
        };
    }

    float strength() {
        return switch (intensity) {
            case 0 -> 0.52f;
            case 2 -> 1.38f;
            default -> 1f;
        };
    }

    public static int[] palette(int style) {
        return style == 0
                ? new int[]{0xff00e1fa, 0xff606bff, 0xffff47c4, 0xffffa456}
                : new int[]{0xff63ffdf, 0xff1c9eff, 0xff896cff, 0xffc4ffff};
    }
}
