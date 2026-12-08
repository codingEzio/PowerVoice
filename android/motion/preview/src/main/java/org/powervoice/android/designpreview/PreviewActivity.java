// SPDX-License-Identifier: GPL-3.0-only
package org.powervoice.android.designpreview;

import android.app.Activity;
import android.content.res.Configuration;
import android.os.Build;
import android.os.Bundle;
import android.view.WindowInsetsController;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

import org.powervoice.android.motion.EdgeLightPreview;
import org.powervoice.android.motion.EdgeLightView;
import org.powervoice.android.motion.StatusTransition;

public final class PreviewActivity extends Activity {
    private static final EdgeLightView.Colors SAMPLE_COLORS = new EdgeLightView.Colors(
            0xffe2ff93, 0xff79bb22, 0xff203511);
    private boolean dark;
    private boolean listening;

    @Override protected void onCreate(Bundle state) {
        int systemNight = getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        dark = state == null ? systemNight == Configuration.UI_MODE_NIGHT_YES : state.getBoolean("dark");
        listening = state == null || state.getBoolean("listening");
        setTheme(dark ? android.R.style.Theme_Material_NoActionBar : android.R.style.Theme_Material_Light_NoActionBar);
        super.onCreate(state);

        ScrollView scroll = new ScrollView(this);
        scroll.setFitsSystemWindows(true);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        int inset = Math.round(20 * getResources().getDisplayMetrics().density);
        body.setPadding(inset, inset, inset, inset);
        scroll.addView(body);
        setContentView(scroll);
        if (Build.VERSION.SDK_INT >= 30) {
            WindowInsetsController controller = getWindow().getInsetsController();
            if (controller != null) {
                int mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                        | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                controller.setSystemBarsAppearance(dark ? 0 : mask, mask);
            }
        }

        TextView heading = new TextView(this);
        heading.setText(R.string.preview_app_name);
        heading.setTextSize(26);
        heading.setAccessibilityHeading(true);
        body.addView(heading);

        Button play = new Button(this);
        play.setText(R.string.play_edge);
        play.setOnClickListener(view -> {
            EdgeLightPreview.cancel(this);
            EdgeLightPreview.show(this, SAMPLE_COLORS);
        });
        body.addView(play);

        Button stop = new Button(this);
        stop.setText(R.string.stop_edge);
        stop.setOnClickListener(view -> EdgeLightPreview.cancel(this));
        body.addView(stop);

        TextView status = new TextView(this);
        status.setText(listening ? R.string.sample_listening : R.string.sample_paused);
        status.setTextSize(18);
        status.setAccessibilityLiveRegion(TextView.ACCESSIBILITY_LIVE_REGION_POLITE);
        body.addView(status);

        Button transition = new Button(this);
        transition.setText(R.string.play_status_change);
        transition.setOnClickListener(view -> {
            listening = !listening;
            StatusTransition.show(status, getText(listening ? R.string.sample_listening : R.string.sample_paused));
        });
        body.addView(transition);

        Switch backdrop = new Switch(this);
        backdrop.setText(R.string.dark_backdrop);
        backdrop.setChecked(dark);
        backdrop.setOnCheckedChangeListener((button, checked) -> {
            dark = checked;
            recreate();
        });
        body.addView(backdrop);
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putBoolean("dark", dark);
        state.putBoolean("listening", listening);
    }
}
