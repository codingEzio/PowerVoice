// SPDX-License-Identifier: GPL-3.0-only
#include <assert.h>
#include <stdio.h>

#include "hold_settings.h"

int main(void)
{
    struct hold_window window;
    assert(read_hold_window(&window));
    assert(window.min_ms == 280 && window.max_ms == 2500);

    assert(parse_hold_window("700", "1200", &window));
    assert(save_hold_window(window));
    assert(!parse_hold_window("1201", "1200", &window));
    assert(!parse_hold_window("0", "1200", &window));
    assert(!parse_hold_window("+700", "1200", &window));
    assert(!parse_hold_window("700", "4294967296", &window));
    assert(read_hold_window(&window));
    assert(window.min_ms == 700 && window.max_ms == 1200);

    FILE *malformed = fopen("hold-window", "w");
    assert(malformed != NULL);
    assert(fputs("700 1200\nextra\n", malformed) >= 0);
    assert(fclose(malformed) == 0);
    assert(!read_hold_window(&window));
    assert(save_hold_window(default_hold_window));
    assert(read_hold_window(&window));
    assert(window.min_ms == 280 && window.max_ms == 2500);
    return 0;
}
