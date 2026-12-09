// SPDX-License-Identifier: GPL-3.0-only
package org.powervoice.android.designpreview;

import android.app.Activity;
import android.content.res.ColorStateList;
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
    private View statusDot;
    private TextView error;
    private View permissionCard;
    private Switch listening;
    private Switch edge;
    private boolean showError;
    private boolean missingPermission;

    @Override protected void onCreate(Bundle state) {
        setTheme(Appearance.themeFor(this));
        super.onCreate(state);
        PowerVoicePanel.mount(this);

        TextView title = requireViewById(id.panel_title);
        title.setText(R.string.preview_app_name);

        status = requireViewById(id.status);
        statusDot = requireViewById(id.status_dot);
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
        Button secondary = requireViewById(id.preview);
        secondary.setText(R.string.clear_sample_error);
        secondary.setOnClickListener(view -> {
            showError = false;
            render();
        });

        requireViewById(id.refresh).setVisibility(View.GONE);
        listening = requireViewById(id.enabled);
        listening.setText(R.string.sample_shortcut);
        listening.setChecked(state == null || state.getBoolean("listening"));
        listening.setOnCheckedChangeListener((button, checked) -> render());

        Button duration = requireViewById(id.duration);
        duration.setText(R.string.sample_hold);
        duration.setEnabled(false);
        TextView durationCaption = requireViewById(id.duration_caption);
        durationCaption.setText(R.string.sample_hold_caption);

        TextView lastAction = requireViewById(id.last_action);
        lastAction.setText(R.string.sample_last_action);

        edge = requireViewById(id.edge_feedback);
        edge.setText(R.string.sample_edge);
        edge.setChecked(state == null || state.getBoolean("edge"));
        edge.setOnCheckedChangeListener((button, checked) -> render());

        Button edgePreview = requireViewById(id.edge_preview);
        edgePreview.setText(R.string.sample_edge_preview);
        edgePreview.setOnClickListener(view -> {
            missingPermission = !missingPermission;
            render();
        });

        permissionCard = requireViewById(id.permission_card);
        TextView permissionText = requireViewById(id.permission_text);
        permissionText.setText(R.string.sample_permission_help);
        Button grant = requireViewById(id.grant_permission);
        grant.setText(R.string.sample_grant);
        grant.setOnClickListener(view -> {
            missingPermission = false;
            render();
        });

        showError = state != null && state.getBoolean("error");
        missingPermission = state != null && state.getBoolean("missingPermission");
        render();
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putBoolean("listening", listening.isChecked());
        state.putBoolean("edge", edge.isChecked());
        state.putBoolean("error", showError);
        state.putBoolean("missingPermission", missingPermission);
    }

    private void render() {
        int color;
        if (showError) {
            status.setText(R.string.sample_failed);
            color = Appearance.color(this, attr.pvError);
        } else if (listening.isChecked()) {
            status.setText(R.string.sample_ready);
            color = Appearance.color(this, attr.pvAccent);
        } else {
            status.setText(R.string.sample_paused);
            color = Appearance.color(this, attr.pvMuted);
        }
        status.setTextColor(color);
        statusDot.setBackgroundTintList(ColorStateList.valueOf(color));
        error.setVisibility(showError ? View.VISIBLE : View.GONE);
        permissionCard.setVisibility(edge.isChecked() && missingPermission ? View.VISIBLE : View.GONE);
    }
}
