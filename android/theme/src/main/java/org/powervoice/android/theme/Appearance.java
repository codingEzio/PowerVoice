// SPDX-License-Identifier: GPL-3.0-only
package org.powervoice.android.theme;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ReplacementSpan;
import android.util.TypedValue;
import android.widget.Button;

import java.util.function.IntConsumer;

public final class Appearance {
    private static final String MODE = "mode";
    private static final String PALETTE = "palette";
    private static final String[] MODES = {"system", "light", "dark"};
    private static final int[] MODE_LABELS = {R.string.mode_system, R.string.mode_light, R.string.mode_dark};
    private static final int[] MODE_BUTTONS = {R.id.mode_system, R.id.mode_light, R.id.mode_dark};

    private record Palette(String key, int label, int buttonId, int light, int dark, int glowSwatch, int rimSwatch) {}
    private static final Palette[] PALETTES = {
            new Palette("lime", R.string.palette_lime, R.id.palette_lime,
                    R.style.Theme_PowerVoice_Light, R.style.Theme_PowerVoice_Dark,
                    0xff68b814, 0xffe4ff8a),
            new Palette("blue", R.string.palette_blue, R.id.palette_blue,
                    R.style.Theme_PowerVoice_Light_Blue, R.style.Theme_PowerVoice_Dark_Blue,
                    0xff2578f0, 0xffc2e6ff),
            new Palette("amber", R.string.palette_amber, R.id.palette_amber,
                    R.style.Theme_PowerVoice_Light_Amber, R.style.Theme_PowerVoice_Dark_Amber,
                    0xffe87414, 0xffffe29a)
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

    public static boolean isDarkTheme(Context context) {
        SharedPreferences preferences = preferences(context);
        int systemNight = context.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        int mode = selectedMode(preferences);
        return mode == 2 || (mode == 0 && systemNight == Configuration.UI_MODE_NIGHT_YES);
    }

    public static int themeFor(Context context) {
        SharedPreferences preferences = preferences(context);
        Palette palette = PALETTES[selectedPalette(preferences)];
        return isDarkTheme(context) ? palette.dark() : palette.light();
    }

    public static int color(Context context, int attribute) {
        TypedValue value = new TypedValue();
        context.getTheme().resolveAttribute(attribute, value, true);
        return value.data;
    }

    /** Wires the inline mode and palette segment controls mounted by PowerVoicePanel. */
    public void bindInline() {
        int currentMode = selectedMode(preferences);
        int currentPalette = selectedPalette(preferences);
        int activeText = color(activity, R.attr.pvText);
        int mutedText = color(activity, R.attr.pvMuted);
        float density = activity.getResources().getDisplayMetrics().density;

        for (int i = 0; i < MODES.length; i++) {
            Button button = activity.findViewById(MODE_BUTTONS[i]);
            if (button == null) {
                continue;
            }
            final int choice = i;
            boolean active = i == currentMode;
            styleSegment(button, active, activeText, mutedText);
            button.setOnClickListener(view -> {
                if (choice != selectedMode(preferences)) {
                    save(MODE, MODES[choice]);
                }
            });
        }

        for (int i = 0; i < PALETTES.length; i++) {
            Palette entry = PALETTES[i];
            Button button = activity.findViewById(entry.buttonId());
            if (button == null) {
                continue;
            }
            final int choice = i;
            boolean active = i == currentPalette;
            String label = activity.getString(entry.label());
            SpannableString titled = new SpannableString("* " + label);
            titled.setSpan(new SwatchDotSpan(entry.glowSwatch(), entry.rimSwatch(), density),
                    0, 2, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            button.setText(titled);
            button.setContentDescription(activity.getString(R.string.appearance_option,
                    activity.getString(R.string.palette), label));
            styleSegment(button, active, activeText, mutedText);
            button.setOnClickListener(view -> {
                if (choice != selectedPalette(preferences)) {
                    save(PALETTE, PALETTES[choice].key());
                }
            });
        }
    }

    private static void styleSegment(Button button, boolean active, int activeText, int mutedText) {
        button.setSelected(active);
        button.setTextColor(active ? activeText : mutedText);
        button.setTypeface(Typeface.create("sans-serif-medium", active ? Typeface.BOLD : Typeface.NORMAL));
    }

    public void show() {
        show(0, null);
    }

    /** Fallback dialog entrypoint retained for API compatibility. */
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

    @SuppressWarnings("deprecation")
    private void save(String key, String value) {
        preferences.edit().putString(key, value).apply();
        activity.recreate();
        if (ValueAnimator.areAnimatorsEnabled()) {
            activity.overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
        }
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

    private static final class SwatchDotSpan extends ReplacementSpan {
        private final int outerColor;
        private final int innerColor;
        private final float outerRadius;
        private final float innerRadius;
        private final int spanWidth;

        SwatchDotSpan(int outerColor, int innerColor, float density) {
            this.outerColor = outerColor;
            this.innerColor = innerColor;
            this.outerRadius = 4.6f * density;
            this.innerRadius = 2.4f * density;
            this.spanWidth = Math.round(14.5f * density);
        }

        @Override
        public int getSize(Paint paint, CharSequence text, int start, int end, Paint.FontMetricsInt fm) {
            return spanWidth;
        }

        @Override
        public void draw(Canvas canvas, CharSequence text, int start, int end,
                float x, int top, int y, int bottom, Paint paint) {
            int savedColor = paint.getColor();
            Paint.Style savedStyle = paint.getStyle();
            Paint.FontMetrics fm = paint.getFontMetrics();
            float cy = y + (fm.ascent + fm.descent) * 0.5f;
            float cx = x + outerRadius + 1f;

            paint.setStyle(Paint.Style.FILL);
            paint.setColor(outerColor);
            canvas.drawCircle(cx, cy, outerRadius, paint);
            paint.setColor(innerColor);
            canvas.drawCircle(cx, cy, innerRadius, paint);

            paint.setColor(savedColor);
            paint.setStyle(savedStyle);
        }
    }
}
