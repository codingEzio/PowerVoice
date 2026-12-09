// SPDX-License-Identifier: GPL-3.0-only
package org.powervoice.android.ui;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Typeface;
import android.text.InputFilter;
import android.text.InputType;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.powervoice.android.R;
import org.powervoice.android.control.DeviceSnapshot;
import org.powervoice.android.control.PowerVoiceControl;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

final class ShortcutDialogs implements AutoCloseable {

    private final Activity activity;
    private final PowerVoiceControl control;
    private final ExecutorService appLoader = Executors.newSingleThreadExecutor();
    private AlertDialog loading;

    ShortcutDialogs(Activity activity, PowerVoiceControl control) {
        this.activity = activity;
        this.control = control;
    }

    static int actionLabel(DeviceSnapshot.Action action) {
        return switch (action) {
            case CHATGPT -> R.string.action_chatgpt;
            case SYSTEM_ASSISTANT -> R.string.action_assistant;
            case APP -> R.string.action_app;
            case ACTIVITY -> R.string.action_activity;
            case WIFI_SETTINGS -> R.string.action_wifi;
        };
    }

    void chooseAction(DeviceSnapshot snapshot) {
        DeviceSnapshot.Action[] actions = DeviceSnapshot.Action.values();
        CharSequence[] labels = new CharSequence[actions.length];
        for (int i = 0; i < actions.length; i++) {
            labels[i] = activity.getText(actionLabel(actions[i]));
        }
        new AlertDialog.Builder(activity)
                .setTitle(R.string.choose_action)
                .setSingleChoiceItems(labels, snapshot.action().ordinal(), (dialog, choice) -> {
                    dialog.dismiss();
                    switch (actions[choice]) {
                        case APP -> chooseApp();
                        case ACTIVITY -> specifyActivity(snapshot);
                        default -> control.setAction(actions[choice], "");
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void chooseApp() {
        AlertDialog pending = new AlertDialog.Builder(activity).setTitle(R.string.choose_app)
                .setMessage(R.string.loading_apps).setNegativeButton(R.string.cancel, null).show();
        loading = pending;
        appLoader.execute(() -> {
            List<LauncherApp> apps = launcherApps();
            activity.runOnUiThread(() -> {
                if (activity.isDestroyed() || !pending.isShowing()) {
                    return;
                }
                pending.dismiss();
                loading = null;
                showApps(apps);
            });
        });
    }

    private List<LauncherApp> launcherApps() {
        PackageManager packages = activity.getPackageManager();
        Intent launcher = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        Set<String> seen = new HashSet<>();
        seen.add(activity.getPackageName());
        List<LauncherApp> result = new ArrayList<>();
        for (ResolveInfo entry : packages.queryIntentActivities(launcher, 0)) {
            String packageName = entry.activityInfo.packageName;
            if (entry.activityInfo.exported && seen.add(packageName)) {
                result.add(new LauncherApp(entry.activityInfo.applicationInfo.loadLabel(packages).toString(),
                        packageName));
            }
        }
        Collator collator = Collator.getInstance();
        result.sort(Comparator.comparing(LauncherApp::label, collator).thenComparing(LauncherApp::packageName));
        return result;
    }

    private void showApps(List<LauncherApp> apps) {
        AlertDialog.Builder dialog = new AlertDialog.Builder(activity).setTitle(R.string.choose_app)
                .setNegativeButton(R.string.cancel, null);
        if (apps.isEmpty()) {
            dialog.setMessage(R.string.no_apps);
        } else {
            CharSequence[] labels = new CharSequence[apps.size()];
            for (int i = 0; i < apps.size(); i++) {
                LauncherApp app = apps.get(i);
                labels[i] = app.label + "\n" + app.packageName;
            }
            dialog.setItems(labels, (window, choice) ->
                    control.setAction(DeviceSnapshot.Action.APP, apps.get(choice).packageName));
        }
        dialog.show();
    }

    private void specifyActivity(DeviceSnapshot snapshot) {
        LinearLayout form = form();
        EditText target = input(form, R.string.activity_hint, InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS, 300);
        target.setTypeface(Typeface.MONOSPACE);
        if (snapshot.action() == DeviceSnapshot.Action.ACTIVITY) {
            target.setText(snapshot.target());
        }
        AlertDialog dialog = new AlertDialog.Builder(activity).setTitle(R.string.action_activity)
                .setMessage(R.string.activity_detail).setView(form)
                .setNegativeButton(R.string.cancel, null).setPositiveButton(R.string.save, null).show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(button -> {
            String component = target.getText().toString().trim();
            int slash = component.indexOf('/');
            if (slash <= 0 || slash == component.length() - 1) {
                target.setError(activity.getText(R.string.activity_error));
                return;
            }
            dialog.dismiss();
            control.setAction(DeviceSnapshot.Action.ACTIVITY, component);
        });
    }

    void editDuration(DeviceSnapshot snapshot) {
        LinearLayout form = form();
        EditText minimum = input(form, R.string.minimum_ms, InputType.TYPE_CLASS_NUMBER, 10);
        EditText maximum = input(form, R.string.maximum_ms, InputType.TYPE_CLASS_NUMBER, 10);
        minimum.setText(Long.toString(snapshot.minimumMs()));
        maximum.setText(Long.toString(snapshot.maximumMs()));
        AlertDialog dialog = new AlertDialog.Builder(activity).setTitle(R.string.duration)
                .setMessage(R.string.duration_help).setView(form)
                .setNeutralButton(R.string.reset_default,
                        (window, choice) -> control.resetHold())
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.save, null)
                .show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(button -> {
            long min = readMillis(minimum);
            long max = readMillis(maximum);
            if (min <= 0 || min > max || max > 4_294_967_295L) {
                maximum.setError(activity.getText(R.string.duration_error));
                return;
            }
            dialog.dismiss();
            control.setHold(min, max);
        });
    }

    private long readMillis(EditText field) {
        try {
            return Long.parseLong(field.getText().toString());
        } catch (NumberFormatException error) {
            return 0;
        }
    }

    private LinearLayout form() {
        LinearLayout layout = new LinearLayout(activity);
        layout.setOrientation(LinearLayout.VERTICAL);
        float density = activity.getResources().getDisplayMetrics().density;
        int horizontal = Math.round(density * 24);
        int top = Math.round(density * 8);
        layout.setPadding(horizontal, top, horizontal, 0);
        return layout;
    }

    private EditText input(LinearLayout form, int label, int type, int length) {
        float density = activity.getResources().getDisplayMetrics().density;
        EditText input = new EditText(activity);
        input.setId(android.view.View.generateViewId());
        input.setInputType(type);
        input.setSingleLine(true);
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(length)});
        TextView caption = new TextView(activity);
        caption.setText(label);
        caption.setPadding(0, Math.round(density * 8), 0, 0);
        caption.setLabelFor(input.getId());
        form.addView(caption);
        form.addView(input);
        return input;
    }

    @Override public void close() {
        if (loading != null) {
            loading.dismiss();
        }
        appLoader.shutdown();
    }

    private record LauncherApp(String label, String packageName) {}
}
