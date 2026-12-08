// SPDX-License-Identifier: GPL-3.0-only
package org.powervoice.android.designpreview;

import android.app.Activity;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.Switch;
import android.widget.TextView;

import org.powervoice.android.theme.Appearance;
import org.powervoice.android.theme.PowerVoicePanel;
import org.powervoice.android.theme.R.attr;
import org.powervoice.android.theme.R.id;

public final class PreviewActivity extends Activity {
    private TextView status;
    private TextView error;
    private Switch listening;
    private boolean showError;

    @Override protected void onCreate(Bundle state) {
        setTheme(Appearance.themeFor(this));
        super.onCreate(state);
        PowerVoicePanel.mount(this);

        TextView title = requireViewById(id.panel_title);
        title.setText(R.string.preview_app_name);
        Button appearance = requireViewById(id.appearance);
        appearance.setOnClickListener(view -> new Appearance(this).show());

        status = requireViewById(id.status);
        TextView shortcut = requireViewById(id.shortcut);
        shortcut.setText(R.string.sample_action);
        error = requireViewById(id.error);
        error.setText(R.string.sample_error_detail);

        Button primary = requireViewById(id.primary);
        primary.setText(R.string.show_sample_error);
        primary.setOnClickListener(view -> {
            showError = true;
            render();
        });
        primary.setVisibility(View.VISIBLE);
        Button secondary = requireViewById(id.preview);
        secondary.setText(R.string.clear_sample_error);
        secondary.setOnClickListener(view -> {
            showError = false;
            render();
        });
        secondary.setVisibility(View.VISIBLE);

        requireViewById(id.settings).setVisibility(View.VISIBLE);
        requireViewById(id.refresh).setVisibility(View.GONE);
        listening = requireViewById(id.enabled);
        listening.setText(R.string.sample_shortcut);
        listening.setChecked(state == null || state.getBoolean("listening"));
        listening.setOnCheckedChangeListener((button, checked) -> render());
        Button duration = requireViewById(id.duration);
        duration.setText(R.string.sample_hold);
        duration.setEnabled(false);
        TextView lastAction = requireViewById(id.last_action);
        lastAction.setText(R.string.sample_last_action);
        Switch edge = requireViewById(id.edge_feedback);
        edge.setText(R.string.sample_edge);
        edge.setChecked(state == null || state.getBoolean("edge"));
        showError = state != null && state.getBoolean("error");
        render();
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        Switch edge = requireViewById(id.edge_feedback);
        state.putBoolean("listening", listening.isChecked());
        state.putBoolean("edge", edge.isChecked());
        state.putBoolean("error", showError);
    }

    private void render() {
        if (showError) {
            status.setText(R.string.sample_failed);
            status.setTextColor(Appearance.color(this, attr.pvError));
        } else if (listening.isChecked()) {
            status.setText(R.string.sample_ready);
            status.setTextColor(Appearance.color(this, attr.pvAccent));
        } else {
            status.setText(R.string.sample_paused);
            status.setTextColor(Appearance.color(this, attr.pvMuted));
        }
        error.setVisibility(showError ? View.VISIBLE : View.GONE);
    }
}
