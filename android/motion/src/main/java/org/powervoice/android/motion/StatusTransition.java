// SPDX-License-Identifier: GPL-3.0-only
package org.powervoice.android.motion;

import android.animation.ValueAnimator;
import android.text.TextUtils;
import android.widget.TextView;

public final class StatusTransition {
    private StatusTransition() {}

    public static void show(TextView view, CharSequence message) {
        if (TextUtils.equals(view.getText(), message)) {
            return;
        }
        view.animate().cancel();
        view.setText(message);
        if (!view.isLaidOut() || !ValueAnimator.areAnimatorsEnabled()) {
            view.setAlpha(1f);
            return;
        }
        view.setAlpha(Math.min(view.getAlpha(), 0.76f));
        view.animate().alpha(1f)
                .setDuration(view.getResources().getInteger(android.R.integer.config_shortAnimTime))
                .start();
    }
}
