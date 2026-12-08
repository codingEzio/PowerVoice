// SPDX-License-Identifier: GPL-3.0-only
#ifndef POWER_VOICE_GESTURE_H
#define POWER_VOICE_GESTURE_H

#include <stdbool.h>
#include <stdint.h>

enum key { VOLUME_DOWN, VOLUME_UP, POWER, KEY_COUNT };

struct key_transition {
    bool pending;
    bool down;
    uint64_t time_us;
};

enum key next_transition(const struct key_transition transitions[KEY_COUNT]);

struct hold_window {
    uint32_t min_ms;
    uint32_t max_ms;
};

extern const struct hold_window default_hold_window;

struct gesture {
    bool down[KEY_COUNT];
    bool chord;
    uint64_t power_down_us;
    struct hold_window hold;
};

// Capture the window on Power down and decide when Power is released.
bool update_gesture(struct gesture *gesture, enum key key, bool down,
                    uint64_t time_us, struct hold_window window);

// The deadline belongs to the current unchorded press, or zero if none is eligible.
uint64_t feedback_deadline_us(const struct gesture *gesture);

#endif
