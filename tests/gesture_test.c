// SPDX-License-Identifier: GPL-3.0-only
#include <assert.h>
#include "gesture.h"

int main(void)
{
    struct gesture gesture = {0};
    assert(!update_gesture(&gesture, POWER, true, 10));
    assert(!update_gesture(&gesture, POWER, false, 10.25));
    assert(!update_gesture(&gesture, POWER, true, 20));
    assert(!update_gesture(&gesture, POWER, true, 20.25));
    assert(update_gesture(&gesture, POWER, false, 21.4));
    assert(!update_gesture(&gesture, VOLUME_UP, true, 30));
    assert(!update_gesture(&gesture, POWER, true, 30.2));
    assert(!update_gesture(&gesture, VOLUME_UP, false, 31));
    assert(!update_gesture(&gesture, POWER, false, 31.3));
    assert(!update_gesture(&gesture, POWER, true, 40));
    assert(!update_gesture(&gesture, VOLUME_DOWN, true, 40.2));
    assert(!update_gesture(&gesture, POWER, false, 41));
    assert(!update_gesture(&gesture, VOLUME_DOWN, false, 41.1));
    assert(!update_gesture(&gesture, POWER, true, 50));
    assert(!update_gesture(&gesture, POWER, false, 53));
    return 0;
}
