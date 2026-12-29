// SPDX-License-Identifier: GPL-3.0-only
package org.powervoice.android.ui;

import android.app.Activity;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;
import org.powervoice.android.R;
import org.powervoice.android.motion.EdgeOptions;
import org.powervoice.android.theme.Appearance;
import org.powervoice.android.theme.R.attr;
import org.powervoice.android.theme.R.id;

final class LightStudio {
    private final Activity activity;
    private final LinearLayout panel;
    private final Runnable replay;
    private EdgeOptions options;
    private final Button[][] choices = new Button[3][3];

    LightStudio(Activity activity, Runnable replay) {
        this.activity = activity;
        this.replay = replay;
        panel = activity.requireViewById(id.light_studio);
        options = EdgeOptions.read(activity);
        group(0, R.string.light_style, R.string.aurora, R.string.orbit, R.string.prism);
        group(1, R.string.light_tempo, R.string.fast, R.string.normal, R.string.slow);
        group(2, R.string.light_strength, R.string.soft, R.string.vivid, R.string.bold);
        Switch rate = new Switch(activity);
        rate.setMinHeight(dp(activity, 52));
        rate.setText(R.string.high_rate);
        rate.setTextColor(Appearance.color(activity, attr.pvText));
        rate.setTextSize(14);
        rate.setChecked(options.highRate());
        rate.setOnCheckedChangeListener((v, on) -> apply(new EdgeOptions(
                options.style(), options.tempo(), options.intensity(), on)));
        panel.addView(rate);
        refresh();
    }

    private void group(int row, int title, int... labels) {
        TextView heading = new TextView(activity);
        heading.setText(title);
        heading.setTextSize(14);
        heading.setTextColor(Appearance.color(activity, attr.pvMuted));
        heading.setTypeface(Typeface.DEFAULT_BOLD);
        heading.setPadding(0, row == 0 ? 0 : dp(activity, 12), 0, dp(activity, 6));
        panel.addView(heading);
        LinearLayout track = new LinearLayout(activity);
        panel.addView(track);
        for (int i = 0; i < labels.length; i++) {
            final int index = i;
            Button item = chip(activity, activity.getText(labels[i]));
            if (row == 0) {
                int[] colors = i == 2 ? new int[]{Appearance.color(activity, attr.pvPulseGlow),
                        Appearance.color(activity, attr.pvPulseRim), Appearance.color(activity, attr.pvPulseOutline)}
                        : EdgeOptions.palette(i);
                var swatch = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, colors);
                swatch.setSize(dp(activity, 62), dp(activity, 7));
                swatch.setCornerRadius(dp(activity, 4));
                item.setCompoundDrawablesWithIntrinsicBounds(null, swatch, null, null);
                item.setCompoundDrawablePadding(dp(activity, 6));
            }
            item.setOnClickListener(v -> apply(new EdgeOptions(
                    row == 0 ? index : options.style(), row == 1 ? index : options.tempo(),
                    row == 2 ? index : options.intensity(), options.highRate())));
            choices[row][i] = item;
            LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(0, -1, 1);
            if (i != 0) size.setMarginStart(dp(activity, 6));
            track.addView(item, size);
        }
    }

    private void apply(EdgeOptions next) {
        options = next;
        next.save(activity);
        refresh();
        replay.run();
    }

    private void refresh() {
        int[] selected = {options.style(), options.tempo(), options.intensity()};
        for (int row = 0; row < choices.length; row++) {
            for (int i = 0; i < choices[row].length; i++) mark(choices[row][i], selected[row] == i);
        }
    }

    static int dp(Context c, int value) {
        return Math.round(value * c.getResources().getDisplayMetrics().density);
    }

    static Button chip(Context c, CharSequence label) {
        Button b = new Button(c);
        b.setAllCaps(false);
        b.setText(label);
        b.setTextSize(13);
        b.setGravity(Gravity.CENTER);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setMinimumWidth(0);
        b.setMinWidth(0);
        b.setMinHeight(dp(c, 48));
        b.setPadding(dp(c, 8), dp(c, 9), dp(c, 8), dp(c, 9));
        b.setStateListAnimator(null);
        b.setBackgroundTintList(null);
        return b;
    }

    static void mark(Button b, boolean active) {
        Context c = b.getContext();
        b.setSelected(active);
        b.setTextColor(Appearance.color(c, active ? attr.pvOnAccent : attr.pvText));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Appearance.color(c, active ? attr.pvAccent : attr.pvSurfaceAlt));
        bg.setCornerRadius(dp(c, 14));
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(Appearance.color(c, attr.pvRipple)), bg, null));
    }
}
