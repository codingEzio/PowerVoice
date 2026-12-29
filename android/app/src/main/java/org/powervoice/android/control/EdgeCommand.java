// SPDX-License-Identifier: GPL-3.0-only
package org.powervoice.android.control;

import android.system.Os;

import java.io.DataInputStream;
import java.lang.reflect.Method;

/** Runs as the paired shell relay. Only accepts a fixed cue/cancel and a monotonic press token. */
public final class EdgeCommand {
    private EdgeCommand() {}

    public static void main(String[] args) throws Exception {
        if (Os.getuid() != 2000 || args.length != 0) throw new SecurityException();
        // Use the phone's installed content command in one process. Unlike a persistent
        // provider file, a new provider request wakes a ColorOS-frozen renderer.
        Method call = Class.forName("com.android.commands.content.Content")
                .getMethod("main", String[].class);
        try (DataInputStream input = new DataInputStream(System.in)) {
            for (int command; (command = input.read()) != -1;) {
                String action = switch (command) {
                    case 1 -> "org.powervoice.EDGE_FEEDBACK_V1";
                    case 2 -> "org.powervoice.EDGE_CANCEL_V1";
                    default -> throw new IllegalArgumentException("Unknown cue");
                };
                long token = input.readLong();
                if (token <= 0) return;
                call.invoke(null, (Object) new String[]{"call", "--uri",
                        "content://org.powervoice.android.bridge", "--method", "edge",
                        "--arg", action, "--extra", "pressId:l:" + token});
            }
        }
    }
}
