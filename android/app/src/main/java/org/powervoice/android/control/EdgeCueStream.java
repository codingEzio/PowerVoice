// SPDX-License-Identifier: GPL-3.0-only
package org.powervoice.android.control;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.util.Log;

import org.powervoice.android.ui.feedback.EdgeFeedbackReceiver;

import java.io.DataInputStream;
import java.io.IOException;

final class EdgeCueStream {
    private final Handler main = new Handler(Looper.getMainLooper());
    private DataInputStream current;

    synchronized ParcelFileDescriptor open(Context context) throws IOException {
        if (current != null) {
            current.close();
        }
        ParcelFileDescriptor[] pipe = ParcelFileDescriptor.createPipe();
        DataInputStream input = new DataInputStream(new ParcelFileDescriptor.AutoCloseInputStream(pipe[0]));
        current = input;
        new Thread(() -> read(context, input), "PowerVoice edge relay").start();
        return pipe[1];
    }

    private void read(Context context, DataInputStream input) {
        try (input) {
            EdgeFeedbackReceiver.warmUp(context);
            Log.i("PowerVoice", "Edge relay ready.");
            for (int command; (command = input.read()) != -1;) {
                String action = switch (command) {
                    case 1 -> "org.powervoice.EDGE_FEEDBACK_V1";
                    case 2 -> "org.powervoice.EDGE_CANCEL_V1";
                    default -> null;
                };
                if (action == null) break;
                long pressId = input.readLong();
                if (pressId <= 0) break;
                main.post(() -> EdgeFeedbackReceiver.deliver(context, action, pressId));
            }
        } catch (IOException ignored) {
            // The listener closes the stream when feedback is disabled or it stops.
        } finally {
            synchronized (this) {
                if (current == input) current = null;
            }
        }
    }
}
