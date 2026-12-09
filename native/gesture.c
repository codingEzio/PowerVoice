// SPDX-License-Identifier: GPL-3.0-only
#include "gesture.h"

const struct hold_window default_hold_window = { .min_ms = 280, .max_ms = 2500 };

static int transition_order(enum key key, bool down)
{
    // When timestamps tie, let a potential volume chord win.
    if (key == POWER) return 1;
    return down ? 0 : 2;
}

enum key next_transition(const struct key_transition transitions[KEY_COUNT])
{
    enum key next = KEY_COUNT;
    for (enum key key = VOLUME_DOWN; key < KEY_COUNT; ++key) {
        if (!transitions[key].pending) continue;
        if (next == KEY_COUNT || transitions[key].time_us < transitions[next].time_us ||
            (transitions[key].time_us == transitions[next].time_us &&
             transition_order(key, transitions[key].down) < transition_order(next, transitions[next].down))) {
            next = key;
        }
    }
    return next;
}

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

uint64_t feedback_deadline_us(const struct gesture *gesture)
{
    if (!gesture->down[POWER] || gesture->chord) return 0;
    return gesture->power_down_us + UINT64_C(1000) * gesture->hold.min_ms;
}
