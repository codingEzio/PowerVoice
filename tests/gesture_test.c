// SPDX-License-Identifier: GPL-3.0-only
#include <assert.h>

#include "gesture.h"

static const struct hold_window custom = { .min_ms = 700, .max_ms = 1200 };

static bool press(struct hold_window window, uint64_t elapsed_us)
{
    struct gesture gesture = {0};
    assert(!update_gesture(&gesture, POWER, true, 1000000, window));
    return update_gesture(&gesture, POWER, false, 1000000 + elapsed_us, window);
}

int main(void)
{
    assert(!press(default_hold_window, 499999));
    assert(press(default_hold_window, 500000));
    assert(press(default_hold_window, 2500000));
    assert(!press(default_hold_window, 2500001));

    assert(!press(custom, 699999));
    assert(press(custom, 700000));
    assert(press(custom, 1200000));
    assert(!press(custom, 1200001));

    struct gesture gesture = {0};
    assert(!update_gesture(&gesture, POWER, true, 1000000, default_hold_window));
    assert(!update_gesture(&gesture, POWER, true, 1200000, custom));
    assert(update_gesture(&gesture, POWER, false, 1600000, custom));
    assert(!update_gesture(&gesture, POWER, true, 2000000, custom));
    assert(!update_gesture(&gesture, POWER, false, 2600000, default_hold_window));

    assert(!update_gesture(&gesture, VOLUME_UP, true, 3000000, custom));
    assert(!update_gesture(&gesture, POWER, true, 3100000, custom));
    assert(!update_gesture(&gesture, VOLUME_UP, false, 3300000, custom));
    assert(!update_gesture(&gesture, POWER, false, 4000000, custom));

    assert(!update_gesture(&gesture, POWER, true, 5000000, custom));
    assert(!update_gesture(&gesture, VOLUME_DOWN, true, 5200000, custom));
    assert(!update_gesture(&gesture, POWER, false, 6000000, custom));
    assert(!update_gesture(&gesture, VOLUME_DOWN, false, 6100000, custom));
    return 0;
}
