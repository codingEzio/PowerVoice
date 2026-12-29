// SPDX-License-Identifier: GPL-3.0-only
#include <assert.h>

#include "gesture.h"

static const struct hold_window custom = { .min_ms = 700, .max_ms = 1200 };

static bool queued_hold(uint64_t volume_pressed_at, uint64_t volume_released_at)
{
    struct key_transition transitions[KEY_COUNT] = {
        [POWER] = { .pending = true, .down = true, .time_us = 1000000 },
        [VOLUME_UP] = { .pending = true, .down = true, .time_us = volume_pressed_at },
    };
    const uint64_t releases[KEY_COUNT] = { [POWER] = 2000000, [VOLUME_UP] = volume_released_at };
    struct gesture gesture = {0};
    bool activated = false;
    for (enum key key = next_transition(transitions); key != KEY_COUNT; key = next_transition(transitions)) {
        const struct key_transition event = transitions[key];
        if (update_gesture(&gesture, key, event.down, event.time_us, default_hold_window)) activated = true;
        transitions[key] = (struct key_transition){ .pending = event.down, .time_us = releases[key] };
    }
    return activated;
}

static bool press(struct hold_window window, uint64_t elapsed_us)
{
    struct gesture gesture = {0};
    assert(!update_gesture(&gesture, POWER, true, 1000000, window));
    return update_gesture(&gesture, POWER, false, 1000000 + elapsed_us, window);
}

int main(void)
{
    // Both devices may already have queued a complete press and release.
    assert(!queued_hold(1200000, 1300000));
    assert(!queued_hold(2000000, 2100000));
    assert(!queued_hold(900000, 1000000));
    assert(queued_hold(2000001, 2100000));
    assert(!press(default_hold_window, 279999));
    assert(press(default_hold_window, 280000));
    assert(press(default_hold_window, 500000));
    assert(press(default_hold_window, 2500000));
    assert(!press(default_hold_window, 2500001));

    const uint32_t presets[] = {100, 130, 170, 220};
    for (unsigned i = 0; i < sizeof presets / sizeof presets[0]; ++i) {
        struct hold_window preset = { .min_ms = presets[i], .max_ms = 2500 };
        assert(!press(preset, presets[i] * 1000 - 1));
        assert(press(preset, presets[i] * 1000));
        assert(!press(preset, 2500001));
    }

    assert(!press(custom, 699999));
    assert(press(custom, 700000));
    assert(press(custom, 1200000));
    assert(!press(custom, 1200001));

    struct gesture gesture = {0};
    assert(feedback_deadline_us(&gesture) == 0);
    assert(!update_gesture(&gesture, POWER, true, 1000000, default_hold_window));
    assert(feedback_deadline_us(&gesture) == 1280000);
    assert(!update_gesture(&gesture, POWER, true, 1200000, custom));
    assert(update_gesture(&gesture, POWER, false, 1600000, custom));
    assert(!update_gesture(&gesture, POWER, true, 2000000, custom));
    assert(!update_gesture(&gesture, POWER, false, 2600000, default_hold_window));

    assert(!update_gesture(&gesture, VOLUME_UP, true, 3000000, custom));
    assert(!update_gesture(&gesture, POWER, true, 3100000, custom));
    assert(!update_gesture(&gesture, VOLUME_UP, false, 3300000, custom));
    assert(!update_gesture(&gesture, POWER, false, 4000000, custom));

    assert(!update_gesture(&gesture, POWER, true, 5000000, custom));
    assert(feedback_deadline_us(&gesture) == 5700000);
    assert(!update_gesture(&gesture, VOLUME_DOWN, true, 5200000, custom));
    assert(feedback_deadline_us(&gesture) == 0);
    assert(!update_gesture(&gesture, POWER, false, 6000000, custom));
    assert(!update_gesture(&gesture, VOLUME_DOWN, false, 6100000, custom));
    return 0;
}
