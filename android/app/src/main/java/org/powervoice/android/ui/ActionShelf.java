// SPDX-License-Identifier: GPL-3.0-only
package org.powervoice.android.ui;

import android.app.AlertDialog;
import android.content.Context;
import android.text.InputType;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Spinner;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import org.powervoice.android.R;
import org.powervoice.android.control.DeviceSnapshot;
import org.powervoice.android.control.DeviceSnapshot.Action;
import org.powervoice.android.control.PowerVoiceControl;
import org.powervoice.android.theme.R.id;

/** Saving a selection never executes it. Only real releases and explicit previews dispatch. */
final class ActionShelf {
    private record Target(Action type, String value, String label) {
        @Override public String toString() { return label; }
    }
    private final PowerVoiceActivity activity;
    private final PowerVoiceControl control;
    private final ShortcutDialogs dialogs;
    private final LinearLayout strip;
    private final Button second;
    private DeviceSnapshot shown;
    private final List<Target> targets = new ArrayList<>();

    ActionShelf(PowerVoiceActivity activity, PowerVoiceControl control, ShortcutDialogs dialogs) {
        this.activity = activity;
        this.control = control;
        this.dialogs = dialogs;
        strip = activity.requireViewById(id.action_strip);
        second = activity.requireViewById(id.second_action);
        second.setOnClickListener(v -> editSecond());
    }

    void update(DeviceSnapshot data, boolean busy) {
        int visibility = data == null ? View.GONE : View.VISIBLE;
        activity.requireViewById(id.saved_actions).setVisibility(visibility);
        second.setVisibility(visibility);
        if (data == null) {
            shown = null;
            return;
        }
        if (shown != data) {
            shown = data;
            rebuild();
        }
        second.setEnabled(!busy);
        for (int i = 0; i < strip.getChildCount(); i++) strip.getChildAt(i).setEnabled(!busy);
    }

    private Target target(Action action, String value) {
        String label = switch (action) {
            case APP -> activity.appLabel(value).toString();
            case ACTIVITY -> value;
            default -> activity.getString(ShortcutDialogs.actionLabel(action));
        };
        return new Target(action, value, label);
    }

    private void rebuild() {
        var prefs = activity.getSharedPreferences("shortcuts", Context.MODE_PRIVATE);
        LinkedHashSet<String> apps = new LinkedHashSet<>();
        if (shown.action() == Action.APP) apps.add(shown.target());
        if (shown.longer() == Action.APP) apps.add(shown.longerTarget());
        for (String name : prefs.getString("recent", "").split("\n")) {
            if (!name.isEmpty() && apps.size() < 4) apps.add(name);
        }
        prefs.edit().putString("recent", String.join("\n", apps)).apply();
        apps.add("dev.alex.slotbell");
        apps.add("io.github.codingezio.xearshot");
        targets.clear();
        targets.add(target(Action.CHATGPT, ""));
        targets.add(target(Action.GEMINI, ""));
        targets.add(target(Action.GOOGLE_VOICE, ""));
        targets.add(target(Action.CAMERA, ""));
        targets.add(target(Action.MEDIA_TOGGLE, ""));
        targets.add(target(Action.WIFI_SETTINGS, ""));
        targets.add(target(Action.SYSTEM_ASSISTANT, ""));
        for (String name : apps) {
            if (activity.getPackageManager().getLaunchIntentForPackage(name) != null) {
                targets.add(target(Action.APP, name));
            }
        }
        if (shown.action() == Action.ACTIVITY) targets.add(target(Action.ACTIVITY, shown.target()));
        strip.removeAllViews();
        for (Target t : targets) {
            Button chip = LightStudio.chip(activity, t.label());
            chip.setSingleLine();
            LightStudio.mark(chip, t.type() == shown.action() && t.value().equals(shown.target()));
            chip.setOnClickListener(v -> {
                if (!v.isSelected()) control.setAction(t.type(), t.value());
            });
            LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(-2, -2);
            size.setMarginEnd(LightStudio.dp(activity, 6));
            strip.addView(chip, size);
        }
        second.setText(shown.longer() == null ? activity.getString(R.string.add_second)
                : activity.getString(R.string.second_summary, shown.splitMs(),
                    target(shown.longer(), shown.longerTarget()).label()));
    }

    private void editSecond() {
        DeviceSnapshot data = shown;
        var items = new ArrayList<>(targets);
        int selection = 0;
        if (data.longer() != null) {
            Target existing = target(data.longer(), data.longerTarget());
            if (!items.contains(existing)) items.add(existing);
            selection = items.indexOf(existing);
        } else if (items.get(0).type() == data.action()) selection = 1;
        LinearLayout form = new LinearLayout(activity);
        form.setOrientation(LinearLayout.VERTICAL);
        int margin = LightStudio.dp(activity, 22);
        form.setPadding(margin, 0, margin, 0);
        Spinner picker = new Spinner(activity);
        var adapter = new ArrayAdapter<>(activity, android.R.layout.simple_spinner_dropdown_item, items);
        picker.setAdapter(adapter);
        picker.setSelection(selection);
        form.addView(picker);
        Button browse = LightStudio.chip(activity, activity.getText(R.string.choose_app));
        LightStudio.mark(browse, false);
        browse.setOnClickListener(v -> dialogs.chooseApp(name -> {
            Target app = target(Action.APP, name);
            if (!items.contains(app)) adapter.add(app);
            picker.setSelection(items.indexOf(app));
        }));
        form.addView(browse);
        EditText ms = new EditText(activity);
        ms.setInputType(InputType.TYPE_CLASS_NUMBER);
        ms.setHint(R.string.second_threshold);
        ms.setContentDescription(ms.getHint());
        long suggested = Math.min(data.maximumMs(), Math.max(data.minimumMs() + 1, 850));
        ms.setText(String.format(java.util.Locale.getDefault(), "%d", data.longer() == null ? suggested : data.splitMs()));
        form.addView(ms);
        String range = activity.getString(R.string.second_help, data.minimumMs(), data.maximumMs());
        var builder = new AlertDialog.Builder(activity).setTitle(R.string.second_title)
                .setMessage(range).setView(form).setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.save, null);
        if (data.longer() != null) builder.setNeutralButton(R.string.remove_second,
                (d, which) -> control.setLongAction(0, null, ""));
        AlertDialog dialog = builder.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            long threshold;
            try { threshold = Long.parseLong(ms.getText().toString()); }
            catch (NumberFormatException invalid) { threshold = 0; }
            if (threshold <= data.minimumMs() || threshold > data.maximumMs()) {
                ms.setError(range);
                return;
            }
            Target choice = (Target) picker.getSelectedItem();
            dialog.dismiss();
            control.setLongAction(threshold, choice.type(), choice.value());
        });
    }
}
