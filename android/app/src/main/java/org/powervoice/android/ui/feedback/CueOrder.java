// SPDX-License-Identifier: GPL-3.0-only
package org.powervoice.android.ui.feedback;

/** Main-thread arbitration for the relay, provider and unlocked release. Zero is a preview. */
final class CueOrder {
    private long settledThrough;

    boolean pending(long id) {
        return id == 0 || id > settledThrough;
    }

    void settle(long id) {
        settledThrough = Math.max(settledThrough, id);
    }
}
