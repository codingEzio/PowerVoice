// SPDX-License-Identifier: GPL-3.0-only
package org.powervoice.android.motion;

import android.animation.ValueAnimator;
import android.text.TextUtils;
import android.view.animation.DecelerateInterpolator;
import android.widget.TextView;

public final class StatusTransition {
    private static final DecelerateInterpolator SETTLE = new DecelerateInterpolator(1.8f);

    private StatusTransition() {}

    public static void show(TextView view, CharSequence message) {
        if (TextUtils.equals(view.getText(), message)) {
            return;
        }
        view.animate().cancel();
        view.setText(message);
        if (!view.isLaidOut() || !ValueAnimator.areAnimatorsEnabled()) {
            view.setAlpha(1f);
            view.setTranslationY(0f);
            return;
        }
        float offset = 2.5f * view.getResources().getDisplayMetrics().density;
        view.setAlpha(Math.min(view.getAlpha(), 0.64f));
        view.setTranslationY(offset);
        view.animate()
                .alpha(1f)
                .translationY(0f)
                .setInterpolator(SETTLE)
                .setDuration(view.getResources().getInteger(android.R.integer.config_shortAnimTime))
                .start();
    }
}
