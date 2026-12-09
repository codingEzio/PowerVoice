// SPDX-License-Identifier: GPL-3.0-only
package org.powervoice.android.designpreview;

import android.app.Activity;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Insets;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.FrameMetrics;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

import org.powervoice.android.motion.EdgeLightPreview;
import org.powervoice.android.motion.EdgeLightView;
import org.powervoice.android.motion.StatusTransition;

import java.util.Arrays;

public final class PreviewActivity extends Activity {
    private static final EdgeLightView.Colors SAMPLE_COLORS = new EdgeLightView.Colors(
            0xffe4ff8a, 0xff68b814, 0xff1a3308);
    private static final int MAX_SAMPLES = 512;

    private final double[] intervalsMs = new double[MAX_SAMPLES];
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private TextView cadence;
    private boolean dark;
    private boolean listening;
    private boolean sampling;
    private int sampleCount;
    private long lastVsyncNs;

    private final Window.OnFrameMetricsAvailableListener metricsListener =
            (window, frameMetrics, dropCountSinceLastInvocation) -> {
                if (!sampling) {
                    return;
                }
                long vsync = frameMetrics.getMetric(FrameMetrics.VSYNC_TIMESTAMP);
                if (vsync > 0 && lastVsyncNs > 0 && vsync > lastVsyncNs && sampleCount < MAX_SAMPLES) {
                    double deltaMs = (vsync - lastVsyncNs) / 1_000_000.0;
                    if (deltaMs >= 3.0 && deltaMs <= 100.0) {
                        intervalsMs[sampleCount++] = deltaMs;
                    }
                }
                if (vsync > 0) {
                    lastVsyncNs = vsync;
                }
            };

    @Override protected void onCreate(Bundle state) {
        int systemNight = getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        dark = state == null ? systemNight == Configuration.UI_MODE_NIGHT_YES : state.getBoolean("dark");
        listening = state == null || state.getBoolean("listening");
        setTheme(dark ? android.R.style.Theme_Material_NoActionBar : android.R.style.Theme_Material_Light_NoActionBar);
        super.onCreate(state);

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(dark ? 0xff0e120e : 0xfff3f5ee);
        scroll.setFillViewport(true);
        scroll.setClipToPadding(false);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        int inset = Math.round(24 * getResources().getDisplayMetrics().density);
        body.setPadding(inset, inset, inset, inset);
        scroll.addView(body);
        setContentView(scroll);
        configureEdgeToEdge();

        scroll.setOnApplyWindowInsetsListener((view, windowInsets) -> {
            if (Build.VERSION.SDK_INT >= 30) {
                Insets bars = windowInsets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                body.setPadding(inset + bars.left, inset + bars.top, inset + bars.right, inset + bars.bottom);
            }
            return windowInsets;
        });

        TextView heading = new TextView(this);
        heading.setText(R.string.preview_app_name);
        heading.setTextSize(24);
        heading.setAccessibilityHeading(true);
        body.addView(heading);

        cadence = new TextView(this);
        cadence.setText(R.string.cadence_idle);
        cadence.setTextSize(13);
        int verticalGap = Math.round(10 * getResources().getDisplayMetrics().density);
        cadence.setPadding(0, verticalGap / 2, 0, verticalGap);
        body.addView(cadence);

        Button play = new Button(this);
        play.setText(R.string.play_edge);
        play.setOnClickListener(view -> {
            sampling = false;
            EdgeLightPreview.cancel(this);
            sampleCount = 0;
            lastVsyncNs = 0;
            sampling = true;
            EdgeLightPreview.show(this, SAMPLE_COLORS, this::finishSampling);
        });
        body.addView(play);

        Button stop = new Button(this);
        stop.setText(R.string.stop_edge);
        stop.setOnClickListener(view -> EdgeLightPreview.cancel(this));
        body.addView(stop);

        TextView status = new TextView(this);
        status.setText(listening ? R.string.sample_listening : R.string.sample_paused);
        status.setTextSize(18);
        status.setPadding(0, verticalGap, 0, verticalGap / 2);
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
        backdrop.setPadding(0, verticalGap, 0, verticalGap);
        backdrop.setOnCheckedChangeListener((button, checked) -> {
            dark = checked;
            recreate();
        });
        body.addView(backdrop);

        getWindow().addOnFrameMetricsAvailableListener(metricsListener, mainHandler);
    }

    @SuppressWarnings("deprecation")
    private void configureEdgeToEdge() {
        if (Build.VERSION.SDK_INT < 35) {
            getWindow().setStatusBarColor(Color.TRANSPARENT);
            getWindow().setNavigationBarColor(Color.TRANSPARENT);
        }
        if (Build.VERSION.SDK_INT >= 29) {
            getWindow().setNavigationBarContrastEnforced(false);
        }
        if (Build.VERSION.SDK_INT >= 30) {
            getWindow().setDecorFitsSystemWindows(false);
            WindowInsetsController controller = getWindow().getInsetsController();
            if (controller != null) {
                int mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                        | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                controller.setSystemBarsAppearance(dark ? 0 : mask, mask);
            }
        }
    }

    private void finishSampling() {
        if (!sampling) {
            return;
        }
        sampling = false;
        if (sampleCount <= 0 || isDestroyed()) {
            return;
        }
        double[] copy = Arrays.copyOf(intervalsMs, sampleCount);
        Arrays.sort(copy);
        double median = copy[copy.length / 2];
        int hz = (int) Math.round(1000.0 / median);
        cadence.setText(getString(R.string.cadence_summary, median, hz, sampleCount + 1));
    }

    @Override protected void onDestroy() {
        sampling = false;
        getWindow().removeOnFrameMetricsAvailableListener(metricsListener);
        super.onDestroy();
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putBoolean("dark", dark);
        state.putBoolean("listening", listening);
    }
}
