// SPDX-License-Identifier: GPL-3.0-only
package org.powervoice.android.ui.feedback;

public final class CueOrderTest {
    public static void main(String[] args) {
        CueOrder cues = new CueOrder();
        assert cues.pending(100);
        // A locked screen or failed mount must leave room for the unlocked release.
        assert cues.pending(100);
        cues.settle(100);
        assert !cues.pending(100);
        assert cues.pending(101);
        cues.settle(101);
        assert !cues.pending(100);
        assert !cues.pending(101);
        cues.settle(201); // Chord cancels both thresholds before either arrives.
        assert !cues.pending(200);
        assert !cues.pending(201);
        cues.settle(101);
        assert !cues.pending(200);
        assert cues.pending(300);
        assert cues.pending(0);
        cues.settle(0);
        assert cues.pending(0);
        System.out.println("Edge cue ordering, cancellation, unlock retry and previews passed.");
    }
}
