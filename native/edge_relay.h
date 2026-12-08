// SPDX-License-Identifier: GPL-3.0-only
#ifndef POWER_VOICE_EDGE_RELAY_H
#define POWER_VOICE_EDGE_RELAY_H

#include <stdbool.h>
#include <stdint.h>

int watch_edge_feedback(void);
bool edge_feedback_changed(int watch_fd);
int open_edge_relay(void);
bool send_edge_signal(int relay, uint64_t press_id, bool cancel);

#endif
