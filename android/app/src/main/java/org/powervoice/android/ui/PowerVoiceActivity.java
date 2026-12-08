// SPDX-License-Identifier: GPL-3.0-only
package org.powervoice.android.ui;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.widget.Button;
import android.widget.Switch;
import android.widget.TextView;

import org.powervoice.android.R;
import org.powervoice.android.control.DeviceSnapshot;
import org.powervoice.android.control.PowerVoiceControl;
import org.powervoice.android.control.ShellControl;
import org.powervoice.android.motion.EdgeLightPreview;
import org.powervoice.android.motion.StatusTransition;
import org.powervoice.android.theme.Appearance;
import org.powervoice.android.theme.PowerVoicePanel;
import org.powervoice.android.theme.R.attr;
import org.powervoice.android.theme.R.id;
import org.powervoice.android.ui.feedback.EdgeLightAppearance;

public final class PowerVoiceActivity extends Activity implements PowerVoiceControl.Observer {
    private static final String AWAITING_OVERLAY_PERMISSION = "awaitingOverlayPermission";
    private PowerVoiceControl control;
    private ShortcutDialogs dialogs;
    private PowerVoiceControl.Access access;
    private DeviceSnapshot snapshot;
    private boolean busy;
    private boolean awaitingOverlayPermission;
    private boolean enableFeedbackAfterRefresh;
    private TextView status;
    private TextView shortcut;
    private TextView detail;
    private TextView lastAction;
    private TextView error;
    private Button primary;
    private Button preview;
    private Button duration;
    private Button refresh;
    private Button appearance;
    private View settings;
    private Switch enabled;
    private Switch edgeFeedback;

    @Override protected void onCreate(Bundle savedInstanceState) {
        Appearance presentation = new Appearance(this);
        setTheme(Appearance.themeFor(this));
        super.onCreate(savedInstanceState);
        if (savedInstanceState != null) {
            awaitingOverlayPermission = savedInstanceState.getBoolean(AWAITING_OVERLAY_PERMISSION);
        }
        PowerVoicePanel.mount(this);

        status = requireViewById(id.status);
        shortcut = requireViewById(id.shortcut);
        detail = requireViewById(id.detail);
        lastAction = requireViewById(id.last_action);
        error = requireViewById(id.error);
        primary = requireViewById(id.primary);
        preview = requireViewById(id.preview);
        duration = requireViewById(id.duration);
        refresh = requireViewById(id.refresh);
        appearance = requireViewById(id.appearance);
        settings = requireViewById(id.settings);
        enabled = requireViewById(id.enabled);
        edgeFeedback = requireViewById(id.edge_feedback);

        status.setText(R.string.loading);
        shortcut.setText(R.string.power_hold);
        primary.setText(R.string.refresh);
        preview.setText(R.string.preview);
        refresh.setText(R.string.refresh);
        enabled.setText(R.string.enable_powervoice);
        edgeFeedback.setText(R.string.edge_feedback);

        control = new ShellControl(getApplicationContext());
        dialogs = new ShortcutDialogs(this, control);
        appearance.setOnClickListener(view -> presentation.show(R.string.preview_edge_light,
                () -> EdgeLightPreview.show(this, EdgeLightAppearance.colors(this))));
        refresh.setOnClickListener(view -> control.refresh());
        preview.setOnClickListener(view -> control.preview());
        duration.setOnClickListener(view -> dialogs.editDuration(snapshot));
        enabled.setOnClickListener(view -> {
            boolean requested = enabled.isChecked();
            enabled.setChecked(snapshot.enabled());
            if (requested) {
                confirmEnable(R.string.enable, () -> control.setEnabled(true));
            } else {
                control.setEnabled(false);
            }
        });
        edgeFeedback.setOnClickListener(view -> {
            boolean requested = edgeFeedback.isChecked();
            edgeFeedback.setChecked(snapshot.edgeFeedback());
            if (requested && !Settings.canDrawOverlays(this)) {
                requestOverlayPermission();
            } else {
                control.setEdgeFeedback(requested);
            }
        });
        control.open(this);
    }

    @Override protected void onResume() {
        super.onResume();
        if (awaitingOverlayPermission) {
            awaitingOverlayPermission = false;
            enableFeedbackAfterRefresh = Settings.canDrawOverlays(this);
        }
        if (control != null) {
            control.refresh();
        }
    }

    @Override protected void onSaveInstanceState(Bundle destination) {
        super.onSaveInstanceState(destination);
        destination.putBoolean(AWAITING_OVERLAY_PERMISSION, awaitingOverlayPermission);
    }

    @Override protected void onDestroy() {
        dialogs.close();
        control.close();
        super.onDestroy();
    }

    @Override public void onAccess(PowerVoiceControl.Access next) {
        access = next;
        if (access != PowerVoiceControl.Access.CONNECTED) {
            snapshot = null;
        }
        render();
    }

    @Override public void onBusy(boolean value) {
        busy = value;
        if (value) {
            error.setVisibility(View.GONE);
        }
        render();
    }

    @Override public void onSnapshot(DeviceSnapshot value) {
        snapshot = value;
        error.setVisibility(View.GONE);
        render();
        if (enableFeedbackAfterRefresh && snapshot.hasControls()) {
            enableFeedbackAfterRefresh = false;
            control.setEdgeFeedback(true);
        }
    }

    @Override public void onFailure(String message) {
        showError(message == null ? getString(R.string.generic_error) : message);
    }

    private void render() {
        refresh.setEnabled(!busy);
        appearance.setEnabled(!busy);
        primary.setEnabled(!busy);
        preview.setEnabled(!busy);
        duration.setEnabled(!busy);
        enabled.setEnabled(!busy);
        edgeFeedback.setEnabled(!busy);
        boolean hasControls = snapshot != null && snapshot.hasControls();
        setVisible(settings, hasControls);
        setVisible(preview, hasControls);
        status.setTextColor(Appearance.color(this, attr.pvMuted));

        if (hasControls) {
            renderShortcut();
        } else {
            StatusTransition.show(shortcut, getText(R.string.power_hold));
            renderSetup();
        }
    }

    private void renderSetup() {
        switch (access) {
            case UNAVAILABLE -> {
                showStatus(R.string.access_unavailable, R.string.access_unavailable_help);
                setVisible(primary, false);
            }
            case CONNECTING -> {
                showStatus(R.string.connecting, 0);
                setVisible(primary, false);
            }
            case CONNECTED -> {
                if (snapshot == null) {
                    showStatus(R.string.loading, 0);
                    setVisible(primary, false);
                } else if (!snapshot.supported()) {
                    showStatus(R.string.unsupported_device, R.string.unsupported_help);
                    setVisible(primary, false);
                } else {
                    boolean update = snapshot.needsUpdate();
                    int title = update ? R.string.needs_update : R.string.not_installed;
                    int action = update ? R.string.update_listener : R.string.install_listener;
                    showStatus(title, R.string.install_detail);
                    showPrimary(action, () -> confirmEnable(action, control::install));
                }
            }
        }
    }

    private void renderShortcut() {
        int label = switch (snapshot.state()) {
            case "running" -> R.string.running;
            case "starting" -> R.string.starting;
            case "retrying" -> R.string.retrying;
            case "failed" -> R.string.failed;
            default -> R.string.stopped;
        };
        boolean shouldRestart = snapshot.enabled() && ("failed".equals(snapshot.state()) || "stopped".equals(snapshot.state()));
        if (label == R.string.running) {
            status.setTextColor(Appearance.color(this, attr.pvAccent));
        } else if (label == R.string.failed) {
            status.setTextColor(Appearance.color(this, attr.pvError));
        }
        StatusTransition.show(status, getText(label));
        CharSequence title = snapshot.action() == DeviceSnapshot.Action.APP
                ? appLabel(snapshot.target()) : getText(ShortcutDialogs.actionLabel(snapshot.action()));
        StatusTransition.show(shortcut, title);
        String target = snapshot.target();
        if (shouldRestart) {
            showDetail(getText(R.string.restart_help));
            showPrimary(R.string.restart_listener, () -> control.setEnabled(true));
        } else {
            showDetail(target);
            showPrimary(R.string.change_action, () -> dialogs.chooseAction(snapshot));
        }
        enabled.setChecked(snapshot.enabled());
        edgeFeedback.setChecked(snapshot.edgeFeedback());
        boolean needsOverlayPermission = snapshot.edgeFeedback() && !Settings.canDrawOverlays(this);
        edgeFeedback.setText(needsOverlayPermission ? R.string.edge_feedback_needs_permission : R.string.edge_feedback);
        duration.setText(getString(R.string.duration_value, snapshot.minimumMs(), snapshot.maximumMs()));
        lastAction.setText(switch (snapshot.lastAction()) {
            case "dispatched" -> R.string.last_dispatched;
            case "skipped_or_failed" -> R.string.last_skipped;
            default -> R.string.last_none;
        });
    }

    private void showStatus(int title, int description) {
        StatusTransition.show(status, getText(title));
        showDetail(description == 0 ? "" : getText(description));
    }

    private void showDetail(CharSequence value) {
        detail.setText(value);
        setVisible(detail, value.length() > 0);
    }

    private void showPrimary(int label, Runnable operation) {
        primary.setText(label);
        primary.setOnClickListener(view -> operation.run());
        setVisible(primary, true);
    }

    private void confirmEnable(int label, Runnable operation) {
        new AlertDialog.Builder(this).setTitle(R.string.confirm_enable)
                .setMessage(R.string.confirm_enable_detail)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(label, (dialog, choice) -> operation.run())
                .show();
    }

    private void requestOverlayPermission() {
        new AlertDialog.Builder(this).setTitle(R.string.edge_feedback)
                .setMessage(R.string.edge_feedback_permission_help)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.open_settings, (dialog, choice) -> {
                    try {
                        awaitingOverlayPermission = true;
                        startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                Uri.fromParts("package", getPackageName(), null)));
                    } catch (ActivityNotFoundException exception) {
                        awaitingOverlayPermission = false;
                        showError(getString(R.string.edge_feedback_permission_unavailable));
                    }
                })
                .show();
    }

    private CharSequence appLabel(String packageName) {
        PackageManager packages = getPackageManager();
        try {
            return packages.getApplicationLabel(packages.getApplicationInfo(packageName, 0));
        } catch (PackageManager.NameNotFoundException ignored) {
            return getText(R.string.action_app);
        }
    }

    private void showError(String message) {
        error.setText(getString(R.string.device_error, message));
        error.setVisibility(View.VISIBLE);
    }

    private static void setVisible(View view, boolean visible) {
        view.setVisibility(visible ? View.VISIBLE : View.GONE);
    }
}
