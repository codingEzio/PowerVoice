// SPDX-License-Identifier: GPL-3.0-only
#ifndef POWER_VOICE_GESTURE_H
#define POWER_VOICE_GESTURE_H

#include <stdbool.h>

enum key { VOLUME_DOWN, VOLUME_UP, POWER, KEY_COUNT };

struct gesture {
    bool down[KEY_COUNT];
    bool chord;
    double power_down_at;
};

// Returns true when a completed Power press should open Voice.
bool update_gesture(struct gesture *gesture, int key, bool down, double seconds);

#endif
