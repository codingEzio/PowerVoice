// SPDX-License-Identifier: GPL-3.0-only
#define _GNU_SOURCE
#include <errno.h>
#include <fcntl.h>
#include <glob.h>
#include <inttypes.h>
#include <linux/input.h>
#include <poll.h>
#include <stdbool.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/ioctl.h>
#include <sys/wait.h>
#include <time.h>
#include <unistd.h>

#include "gesture.h"
#include "hold_settings.h"

static const int key_codes[KEY_COUNT] = { KEY_VOLUMEDOWN, KEY_VOLUMEUP, KEY_POWER };
static const char *const device_names[KEY_COUNT] = { "gpio-keys", "pmic_resin", "pmic_pwrkey" };

static int open_inputs(struct pollfd *inputs)
{
    glob_t paths = {0};
    if (glob("/dev/input/event*", 0, NULL, &paths) != 0) return -1;
    for (size_t i = 0; i < paths.gl_pathc; ++i) {
        int fd = open(paths.gl_pathv[i], O_RDONLY | O_NONBLOCK | O_CLOEXEC);
        if (fd < 0) continue;
        char name[128] = {0};
        if (ioctl(fd, EVIOCGNAME(sizeof name), name) >= 0) {
            for (int key = 0; key < KEY_COUNT; ++key) {
                if (inputs[key].fd >= 0 || strcmp(name, device_names[key]) != 0) continue;
                int clock = CLOCK_MONOTONIC;
                if (ioctl(fd, EVIOCSCLOCKID, &clock) == 0) {
                    inputs[key].fd = fd;
                    fd = -1;
                }
                break;
            }
        }
        if (fd >= 0) close(fd);
    }
    globfree(&paths);
    for (int key = 0; key < KEY_COUNT; ++key) {
        if (inputs[key].fd < 0) {
            fprintf(stderr, "Could not open %s\n", device_names[key]);
            return -1;
        }
    }
    return 0;
}

static void launch_chatgpt_voice(void)
{
    // Filter complete output so dumpsys can exit without a broken pipe.
    const int outcome = system(
        "/system/bin/dumpsys -t 2 power | /system/bin/grep 'mWakefulness=Awake' >/dev/null && "
        "/system/bin/dumpsys -t 2 window policy | /system/bin/grep -E '^[[:space:]]+showing=false[[:space:]]*$' >/dev/null && "
        "/system/bin/cmd statusbar click-tile com.openai.chatgpt/"
        "com.openai.feature.voice.impl.quicktile.QuickTileService");
    FILE *receipt = fopen("last_action.tmp", "w");
    if (receipt != NULL) {
        const bool dispatched = outcome != -1 && WIFEXITED(outcome) && WEXITSTATUS(outcome) == 0;
        fprintf(receipt, "%s\n", dispatched ? "dispatched" : "skipped_or_failed");
        if (fclose(receipt) == 0) rename("last_action.tmp", "last_action");
    }
}

static int hold_command(int count, char **arguments)
{
    struct hold_window window;
    if (count == 0) {
        if (!read_hold_window(&window)) {
            fprintf(stderr, "Cannot read the saved hold window. Run hold reset.\n");
            return EXIT_FAILURE;
        }
    } else {
        if (count == 1 && strcmp(arguments[0], "reset") == 0) {
            window = default_hold_window;
        } else if (count != 2 || !parse_hold_window(arguments[0], arguments[1], &window)) {
            fprintf(stderr, "Use positive whole milliseconds with MIN_MS <= MAX_MS.\n");
            return 2;
        }
        if (!save_hold_window(window)) {
            fprintf(stderr, "Could not save the hold window.\n");
            return EXIT_FAILURE;
        }
    }
    printf("{\"minHoldMs\":%" PRIu32 ",\"maxHoldMs\":%" PRIu32 "}\n",
           window.min_ms, window.max_ms);
    return EXIT_SUCCESS;
}

int main(int argc, char **argv)
{
    if (argc > 1 && strcmp(argv[1], "--hold") == 0) return hold_command(argc - 2, argv + 2);
    if (argc != 1) return 2;

    struct hold_window window;
    if (!read_hold_window(&window)) {
        fprintf(stderr, "Cannot read the saved hold window. Run hold reset.\n");
        return EXIT_FAILURE;
    }
    struct pollfd inputs[KEY_COUNT];
    for (int key = 0; key < KEY_COUNT; ++key) inputs[key] = (struct pollfd){ .fd = -1, .events = POLLIN };
    if (open_inputs(inputs) != 0) return EXIT_FAILURE;

    struct gesture gesture = {0};
    bool valid_window = true;
    FILE *ready = fopen("listener_ready", "w");
    if (ready == NULL || fclose(ready) != 0) return EXIT_FAILURE;
    for (;;) {
        if (poll(inputs, KEY_COUNT, -1) < 0) {
            if (errno == EINTR) continue;
            perror("poll input");
            return EXIT_FAILURE;
        }
        bool activate = false;
        for (int key = 0; key < KEY_COUNT; ++key) {
            if (inputs[key].revents & (POLLERR | POLLHUP | POLLNVAL)) {
                fprintf(stderr, "Lost %s\n", device_names[key]);
                return EXIT_FAILURE;
            }
            if (!(inputs[key].revents & POLLIN)) continue;
            struct input_event event;
            while (read(inputs[key].fd, &event, sizeof event) == sizeof event) {
                if (event.type == EV_KEY && event.code == key_codes[key] && (event.value == 0 || event.value == 1)) {
                    const bool down = event.value == 1;
                    if (key == POWER && down && !gesture.down[POWER]) {
                        valid_window = read_hold_window(&window);
                        if (!valid_window) fprintf(stderr, "Cannot read the saved hold window.\n");
                    }
                    const uint64_t time_us = UINT64_C(1000000) * (uint64_t)event.input_event_sec +
                                             (uint64_t)event.input_event_usec;
                    if (update_gesture(&gesture, key, down, time_us, window) && valid_window) {
                        activate = true;
                    }
                } else if (event.type == EV_SYN && event.code == SYN_DROPPED) {
                    fprintf(stderr, "Lost synchronized input from %s\n", device_names[key]);
                    return EXIT_FAILURE;
                }
            }
        }
        if (activate) launch_chatgpt_voice();
    }
}
