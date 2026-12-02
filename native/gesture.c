// SPDX-License-Identifier: GPL-3.0-only
#include "gesture.h"

const struct hold_window default_hold_window = { .min_ms = 500, .max_ms = 2500 };

bool update_gesture(struct gesture *gesture, enum key key, bool down,
                    uint64_t time_us, struct hold_window window)
{
    if (gesture->down[key] == down) return false;
    gesture->down[key] = down;
    if (key != POWER) {
        if (down && gesture->down[POWER]) gesture->chord = true;
        return false;
    }
    if (down) {
        gesture->power_down_us = time_us;
        gesture->hold = window;
        gesture->chord = gesture->down[VOLUME_UP] || gesture->down[VOLUME_DOWN];
        return false;
    }
    if (gesture->chord || time_us < gesture->power_down_us) return false;
    const uint64_t elapsed_us = time_us - gesture->power_down_us;
    return elapsed_us >= UINT64_C(1000) * gesture->hold.min_ms &&
           elapsed_us <= UINT64_C(1000) * gesture->hold.max_ms;
}
