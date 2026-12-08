// SPDX-License-Identifier: GPL-3.0-only
package org.powervoice.android.ui.feedback;

import android.app.KeyguardManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.PowerManager;
import android.provider.Settings;

public final class EdgeFeedbackReceiver extends BroadcastReceiver {
    private static final String SHOW = "org.powervoice.EDGE_FEEDBACK_V1";
    private static final String CANCEL = "org.powervoice.EDGE_CANCEL_V1";
    private static long cancelledThrough;

    @Override public void onReceive(Context context, Intent intent) {
        deliver(context, intent.getAction(), intent.getLongExtra("pressId", 0));
    }

    public static boolean isValidSignal(String action, long pressId) {
        return SHOW.equals(action) && pressId >= 0 || CANCEL.equals(action) && pressId > 0;
    }

    public static void warmUp(Context context) {
        EdgeFeedbackOverlay.warmUp(context);
    }

    /** Delivers the signal from the receiver or the shell provider on the main thread. */
    public static void deliver(Context context, String action, long pressId) {
        if (!isValidSignal(action, pressId)) {
            return;
        }
        if (CANCEL.equals(action)) {
            cancelledThrough = Math.max(cancelledThrough, pressId);
            EdgeFeedbackOverlay.cancel(pressId);
            return;
        }
        if (!Settings.canDrawOverlays(context)
                || (pressId > 0 && pressId <= cancelledThrough)) {
            return;
        }
        PowerManager power = context.getSystemService(PowerManager.class);
        KeyguardManager keyguard = context.getSystemService(KeyguardManager.class);
        if (power == null || keyguard == null || !power.isInteractive() || keyguard.isKeyguardLocked()) {
            return;
        }
        EdgeFeedbackOverlay.show(context.getApplicationContext(), pressId);
    }
}
