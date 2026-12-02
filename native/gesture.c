// SPDX-License-Identifier: GPL-3.0-only
#include "gesture.h"

static const double min_hold_seconds = 0.5;
static const double max_hold_seconds = 2.5;

bool update_gesture(struct gesture *gesture, int key, bool down, double time)
{
    if (gesture->down[key] == down) return false;
    gesture->down[key] = down;
    if (key != POWER) {
        if (down && gesture->down[POWER]) gesture->chord = true;
        return false;
    }
    if (down) {
        gesture->power_down_at = time;
        gesture->chord = gesture->down[VOLUME_UP] || gesture->down[VOLUME_DOWN];
        return false;
    }
    const double hold = time - gesture->power_down_at;
    return !gesture->chord && hold >= min_hold_seconds && hold <= max_hold_seconds;
}
