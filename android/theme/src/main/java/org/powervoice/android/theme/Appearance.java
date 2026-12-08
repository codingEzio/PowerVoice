// SPDX-License-Identifier: GPL-3.0-only
package org.powervoice.android.theme;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.util.TypedValue;

import java.util.function.IntConsumer;

public final class Appearance {
    private static final String MODE = "mode";
    private static final String PALETTE = "palette";
    private static final String[] MODES = {"system", "light", "dark"};
    private static final int[] MODE_LABELS = {R.string.mode_system, R.string.mode_light, R.string.mode_dark};
    private record Palette(String key, int label, int light, int dark) {}
    private static final Palette[] PALETTES = {
            new Palette("lime", R.string.palette_lime, R.style.Theme_PowerVoice_Light, R.style.Theme_PowerVoice_Dark),
            new Palette("blue", R.string.palette_blue, R.style.Theme_PowerVoice_Light_Blue, R.style.Theme_PowerVoice_Dark_Blue)
    };

    private final Activity activity;
    private final SharedPreferences preferences;

    public Appearance(Activity activity) {
        this.activity = activity;
        preferences = preferences(activity);
    }

    private static SharedPreferences preferences(Context context) {
        return context.getSharedPreferences("appearance", Context.MODE_PRIVATE);
    }

    public static int themeFor(Context context) {
        SharedPreferences preferences = preferences(context);
        int systemNight = context.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        int mode = selectedMode(preferences);
        boolean dark = mode == 2 || (mode == 0 && systemNight == Configuration.UI_MODE_NIGHT_YES);
        Palette palette = PALETTES[selectedPalette(preferences)];
        return dark ? palette.dark() : palette.light();
    }

    public static int color(Context context, int attribute) {
        TypedValue value = new TypedValue();
        context.getTheme().resolveAttribute(attribute, value, true);
        return value.data;
    }

    public void show() {
        show(0, null);
    }

    /** Adds an optional action supplied by the host. */
    public void show(int extraLabel, Runnable extraAction) {
        String mode = activity.getString(R.string.appearance_option, activity.getString(R.string.color_mode),
                activity.getString(MODE_LABELS[selectedMode(preferences)]));
        String palette = activity.getString(R.string.appearance_option, activity.getString(R.string.palette),
                activity.getString(PALETTES[selectedPalette(preferences)].label()));
        String[] options = extraAction == null ? new String[]{mode, palette}
                : new String[]{mode, palette, activity.getString(extraLabel)};
        new AlertDialog.Builder(activity)
                .setTitle(R.string.appearance)
                .setItems(options, (dialog, choice) -> {
                    switch (choice) {
                        case 0 -> showModes();
                        case 1 -> showPalettes();
                        case 2 -> {
                            dialog.dismiss();
                            extraAction.run();
                        }
                    }
                })
                .setNegativeButton(R.string.appearance_close, null)
                .show();
    }

    private void showModes() {
        String[] choices = new String[MODE_LABELS.length];
        for (int i = 0; i < choices.length; i++) {
            choices[i] = activity.getString(MODE_LABELS[i]);
        }
        showOptions(R.string.color_mode, choices, selectedMode(preferences), index -> save(MODE, MODES[index]));
    }

    private void showPalettes() {
        String[] choices = new String[PALETTES.length];
        for (int i = 0; i < choices.length; i++) {
            choices[i] = activity.getString(PALETTES[i].label());
        }
        showOptions(R.string.palette, choices, selectedPalette(preferences), index -> save(PALETTE, PALETTES[index].key()));
    }

    private void showOptions(int title, String[] choices, int selected, IntConsumer choose) {
        new AlertDialog.Builder(activity)
                .setTitle(title)
                .setSingleChoiceItems(choices, selected, (dialog, choice) -> {
                    dialog.dismiss();
                    if (choice != selected) {
                        choose.accept(choice);
                    }
                })
                .setNegativeButton(R.string.appearance_cancel, null)
                .show();
    }

    private void save(String key, String value) {
        preferences.edit().putString(key, value).apply();
        activity.recreate();
    }

    private static int selectedMode(SharedPreferences preferences) {
        String value = preferences.getString(MODE, MODES[0]);
        for (int i = 0; i < MODES.length; i++) {
            if (MODES[i].equals(value)) return i;
        }
        return 0;
    }

    private static int selectedPalette(SharedPreferences preferences) {
        String key = preferences.getString(PALETTE, PALETTES[0].key());
        for (int i = 0; i < PALETTES.length; i++) {
            if (PALETTES[i].key().equals(key)) return i;
        }
        return 0;
    }
}
