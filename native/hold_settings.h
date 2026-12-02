// SPDX-License-Identifier: GPL-3.0-only
#ifndef POWER_VOICE_HOLD_SETTINGS_H
#define POWER_VOICE_HOLD_SETTINGS_H

#include "gesture.h"

bool read_hold_window(struct hold_window *window);
bool parse_hold_window(const char *minimum, const char *maximum, struct hold_window *window);
bool save_hold_window(struct hold_window window);

#endif
