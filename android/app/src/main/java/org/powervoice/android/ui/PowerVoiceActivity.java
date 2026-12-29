// SPDX-License-Identifier: GPL-3.0-only
package org.powervoice.android.ui;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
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
    private ActionShelf actions;
    private PowerVoiceControl.Access access = PowerVoiceControl.Access.CONNECTING;
    private DeviceSnapshot snapshot;
    private boolean busy;
    private boolean awaitingOverlayPermission;
    private boolean enableFeedbackAfterRefresh;

    private TextView status;
    private View statusDot;
    private TextView shortcut;
    private TextView detail;
    private TextView lastAction;
    private TextView durationCaption;
    private TextView error;
    private View permissionCard;
    private Button primary;
    private Button preview;
    private Button duration;
    private Button edgePreview;
    private Button refresh;
    private Switch enabled;
    private Switch edgeFeedback;

    @Override protected void onCreate(Bundle savedInstanceState) {
        setTheme(Appearance.themeFor(this));
        super.onCreate(savedInstanceState);
        if (savedInstanceState != null) {
            awaitingOverlayPermission = savedInstanceState.getBoolean(AWAITING_OVERLAY_PERMISSION);
        }
        PowerVoicePanel.mount(this);

        status = requireViewById(id.status);
        statusDot = requireViewById(id.status_dot);
        shortcut = requireViewById(id.shortcut);
        detail = requireViewById(id.detail);
        lastAction = requireViewById(id.last_action);
        durationCaption = requireViewById(id.duration_caption);
        error = requireViewById(id.error);
        permissionCard = requireViewById(id.permission_card);
        primary = requireViewById(id.primary);
        preview = requireViewById(id.preview);
        duration = requireViewById(id.duration);
        edgePreview = requireViewById(id.edge_preview);
        refresh = requireViewById(id.refresh);
        enabled = requireViewById(id.enabled);
        edgeFeedback = requireViewById(id.edge_feedback);

        TextView permissionText = requireViewById(id.permission_text);
        Button grantPermission = requireViewById(id.grant_permission);
        permissionText.setText(R.string.edge_feedback_permission_banner);
        grantPermission.setText(R.string.open_settings);
        grantPermission.setOnClickListener(view -> requestOverlayPermission());

        status.setText(R.string.loading);
        shortcut.setText(R.string.power_hold);
        primary.setText(R.string.refresh);
        preview.setText(R.string.preview);
        refresh.setText(R.string.refresh);
        enabled.setText(R.string.enable_powervoice);
        edgeFeedback.setText(R.string.edge_feedback);
        edgePreview.setText(R.string.preview_edge_light);

        control = new ShellControl(getApplicationContext());
        dialogs = new ShortcutDialogs(this, control);
        actions = new ActionShelf(this, control, dialogs);
        new LightStudio(this, () -> edgePreview.performClick());

        refresh.setOnClickListener(view -> control.refresh());
        preview.setOnClickListener(view -> {
            if (snapshot != null && snapshot.hasControls()) {
                control.preview();
            }
        });
        duration.setOnClickListener(view -> {
            if (snapshot != null && snapshot.hasControls()) {
                dialogs.editDuration(snapshot);
            }
        });
        edgePreview.setOnClickListener(view -> {
            EdgeLightPreview.cancel(this);
            EdgeLightPreview.show(this, EdgeLightAppearance.colors(this));
        });
        enabled.setOnClickListener(view -> {
            if (snapshot == null || !snapshot.hasControls()) {
                enabled.setChecked(false);
                return;
            }
            boolean requested = enabled.isChecked();
            enabled.setChecked(snapshot.enabled());
            if (requested) {
                confirmEnable(R.string.enable, () -> control.setEnabled(true));
            } else {
                control.setEnabled(false);
            }
        });
        edgeFeedback.setOnClickListener(view -> {
            if (snapshot == null || !snapshot.hasControls()) {
                edgeFeedback.setChecked(false);
                return;
            }
            boolean requested = edgeFeedback.isChecked();
            edgeFeedback.setChecked(snapshot.edgeFeedback());
            if (requested && !Settings.canDrawOverlays(this)) {
                requestOverlayPermission();
            } else {
                control.setEdgeFeedback(requested);
            }
        });
        render();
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
        render();
    }

    @Override protected void onSaveInstanceState(Bundle destination) {
        super.onSaveInstanceState(destination);
        destination.putBoolean(AWAITING_OVERLAY_PERMISSION, awaitingOverlayPermission);
    }

    @Override protected void onPause() {
        EdgeLightPreview.cancel(this);
        super.onPause();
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
        boolean hasControls = snapshot != null && snapshot.hasControls();
        actions.update(hasControls ? snapshot : null, busy);
        setVisible(enabled, hasControls);
        setVisible(edgeFeedback, hasControls);
        setVisible(preview, hasControls);
        setVisible(refresh, hasControls);
        setInteractive(refresh, !busy);
        setInteractive(edgePreview, true);
        setInteractive(preview, hasControls && !busy);
        setInteractive(duration, hasControls && !busy);
        setInteractive(enabled, hasControls && !busy);
        setInteractive(edgeFeedback, hasControls && !busy);

        if (hasControls) {
            renderShortcut();
        } else {
            enabled.setChecked(false);
            edgeFeedback.setChecked(false);
            lastAction.setText("");
            duration.setText(R.string.duration_unknown);
            durationCaption.setText("");
            setVisible(permissionCard, false);
            StatusTransition.show(shortcut, getText(R.string.power_hold));
            renderSetup();
        }
    }

    private void renderSetup() {
        int muted = Appearance.color(this, attr.pvMuted);
        int alert = Appearance.color(this, attr.pvError);
        switch (access) {
            case UNAVAILABLE -> {
                applyStatusTone(alert);
                showStatus(R.string.access_unavailable, R.string.access_unavailable_help);
                showPrimary(R.string.refresh, !busy, () -> control.refresh());
            }
            case CONNECTING -> {
                applyStatusTone(muted);
                showStatus(R.string.connecting, 0);
                showPrimary(R.string.refresh, false, () -> control.refresh());
            }
            case CONNECTED -> {
                if (snapshot == null) {
                    applyStatusTone(muted);
                    showStatus(R.string.loading, 0);
                    showPrimary(R.string.refresh, false, () -> control.refresh());
                } else if (!snapshot.supported()) {
                    applyStatusTone(alert);
                    showStatus(R.string.unsupported_device, R.string.unsupported_help);
                    showPrimary(R.string.refresh, !busy, () -> control.refresh());
                } else {
                    boolean update = snapshot.needsUpdate();
                    int title = update ? R.string.needs_update : R.string.not_installed;
                    int action = update ? R.string.update_listener : R.string.install_listener;
                    applyStatusTone(muted);
                    showStatus(title, R.string.install_detail);
                    showPrimary(action, !busy, () -> confirmEnable(action, control::install));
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
        boolean shouldRestart = snapshot.enabled()
                && ("failed".equals(snapshot.state()) || "stopped".equals(snapshot.state()));
        int statusColor = Appearance.color(this, attr.pvMuted);
        if (label == R.string.running) {
            statusColor = Appearance.color(this, attr.pvAccent);
        } else if (label == R.string.failed) {
            statusColor = Appearance.color(this, attr.pvError);
        }
        applyStatusTone(statusColor);
        StatusTransition.show(status, getText(label));

        CharSequence title = snapshot.action() == DeviceSnapshot.Action.APP
                ? appLabel(snapshot.target()) : getText(ShortcutDialogs.actionLabel(snapshot.action()));
        StatusTransition.show(shortcut, title);

        if (shouldRestart) {
            showDetail(getText(R.string.restart_help), false);
            showPrimary(R.string.restart_listener, !busy, () -> control.setEnabled(true));
        } else {
            if (snapshot.action() == DeviceSnapshot.Action.ACTIVITY) {
                showDetail(snapshot.target(), true);
            } else if (!snapshot.enabled()) {
                showDetail(getText(R.string.off_hint), false);
            } else {
                showDetail(getString(R.string.press_hint, snapshot.minimumMs()), false);
            }
            showPrimary(R.string.change_action, !busy, () -> dialogs.chooseAction(snapshot));
        }

        enabled.setChecked(snapshot.enabled());
        edgeFeedback.setChecked(snapshot.edgeFeedback());
        boolean needsOverlayPermission = snapshot.edgeFeedback() && !Settings.canDrawOverlays(this);
        setVisible(permissionCard, needsOverlayPermission);

        duration.setText(getString(R.string.duration_range, snapshot.minimumMs(), snapshot.maximumMs()));
        durationCaption.setText(getString(R.string.duration_cue_edit, snapshot.maximumMs()));
        lastAction.setText(switch (snapshot.lastAction()) {
            case "dispatched" -> R.string.last_dispatched;
            case "skipped_or_failed" -> R.string.last_skipped;
            default -> R.string.last_none;
        });
    }

    private void applyStatusTone(int color) {
        status.setTextColor(color);
        statusDot.setBackgroundTintList(ColorStateList.valueOf(color));
    }

    private void showStatus(int title, int description) {
        StatusTransition.show(status, getText(title));
        showDetail(description == 0 ? "" : getText(description), false);
    }

    private void showDetail(CharSequence value, boolean monospace) {
        detail.setTypeface(monospace ? Typeface.MONOSPACE : Typeface.DEFAULT);
        detail.setText(value);
        setVisible(detail, value.length() > 0);
    }

    private void showPrimary(int label, boolean interactive, Runnable operation) {
        primary.setText(label);
        primary.setOnClickListener(view -> operation.run());
        setInteractive(primary, interactive);
    }

    private static void setInteractive(View view, boolean interactive) {
        view.setEnabled(interactive);
        view.setAlpha(interactive ? 1f : 0.46f);
    }

    private void confirmEnable(int label, Runnable operation) {
        new AlertDialog.Builder(this).setTitle(R.string.confirm_enable)
                .setMessage(R.string.confirm_enable_detail)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(label, (dialog, choice) -> operation.run())
                .show();
    }

    private void requestOverlayPermission() {
        new AlertDialog.Builder(this).setTitle(org.powervoice.android.theme.R.string.section_edge)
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

    CharSequence appLabel(String packageName) {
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
