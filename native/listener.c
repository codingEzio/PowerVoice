// SPDX-License-Identifier: GPL-3.0-only
#define _GNU_SOURCE
#include <errno.h>
#include <fcntl.h>
#include <glob.h>
#include <inttypes.h>
#include <limits.h>
#include <linux/input.h>
#include <poll.h>
#include <signal.h>
#include <stdbool.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/ioctl.h>
#include <sys/prctl.h>
#include <sys/wait.h>
#include <time.h>
#include <unistd.h>

#include "edge_relay.h"
#include "gesture.h"
#include "hold_settings.h"

enum { EDGE_WATCH = KEY_COUNT, EDGE_STREAM, WATCH_COUNT };

static const int key_codes[KEY_COUNT] = { KEY_VOLUMEDOWN, KEY_VOLUMEUP, KEY_POWER };
static const char *const device_names[KEY_COUNT] = { "gpio-keys", "pmic_resin", "pmic_pwrkey" };
static volatile sig_atomic_t action_pid;
static volatile sig_atomic_t feedback_pid;
static volatile sig_atomic_t second_feedback_pid;
static volatile sig_atomic_t cancel_pid;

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

static bool read_pressed_keys(const struct pollfd *inputs, struct gesture *gesture)
{
    for (enum key key = VOLUME_DOWN; key < KEY_COUNT; ++key) {
        unsigned char pressed[KEY_MAX / 8 + 1] = {0};
        if (ioctl(inputs[key].fd, EVIOCGKEY(sizeof pressed), pressed) < 0) {
            fprintf(stderr, "Cannot read key state from %s\n", device_names[key]);
            return false;
        }
        const int code = key_codes[key];
        gesture->down[key] = (pressed[code / 8] & (1u << (code % 8))) != 0;
    }
    // A Power press already in progress did not start under this listener.
    gesture->chord = gesture->down[POWER];
    return true;
}

static bool read_transition(int fd, enum key key, struct key_transition *transition)
{
    while (!transition->pending) {
        struct input_event event;
        const ssize_t bytes = read(fd, &event, sizeof event);
        if (bytes < 0 && errno == EINTR) continue;
        if (bytes < 0 && errno == EAGAIN) return true;
        if (bytes != (ssize_t)sizeof event || (event.type == EV_SYN && event.code == SYN_DROPPED)) {
            fprintf(stderr, "Lost synchronized input from %s\n", device_names[key]);
            return false;
        }
        if (event.type == EV_KEY && event.code == key_codes[key] && (event.value == 0 || event.value == 1)) {
            *transition = (struct key_transition){
                .pending = true,
                .down = event.value == 1,
                .time_us = UINT64_C(1000000) * (uint64_t)event.input_event_sec +
                           (uint64_t)event.input_event_usec,
            };
        }
    }
    return true;
}

static void reap_children(int signal_number)
{
    (void)signal_number;
    const int saved_errno = errno;
    pid_t child;
    while ((child = waitpid(-1, NULL, WNOHANG)) > 0) {
        if (child == action_pid) action_pid = 0;
        if (child == feedback_pid) feedback_pid = 0;
        if (child == second_feedback_pid) second_feedback_pid = 0;
        if (child == cancel_pid) cancel_pid = 0;
    }
    errno = saved_errno;
}

static bool launch_job(volatile sig_atomic_t *job, const char *operation, const char *argument)
{
    if (*job != 0) return false;
    sigset_t set, previous;
    sigemptyset(&set);
    sigaddset(&set, SIGCHLD);
    if (sigprocmask(SIG_BLOCK, &set, &previous) < 0) {
        perror("block child signals");
        return false;
    }
    const pid_t listener_pid = getpid();
    const pid_t child = fork();
    if (child == 0) {
        if (prctl(PR_SET_PDEATHSIG, SIGTERM, 0, 0, 0) < 0 || getppid() != listener_pid) _exit(1);
        if (sigprocmask(SIG_SETMASK, &previous, NULL) < 0) _exit(1);
        execl("/system/bin/sh", "sh", "action.sh", operation, argument, (char *)NULL);
        perror("launch PowerVoice job");
        _exit(1);
    }
    if (child < 0) {
        perror("fork PowerVoice job");
    } else {
        *job = child;
    }
    sigprocmask(SIG_SETMASK, &previous, NULL);
    return child > 0;
}

static bool signal_feedback(const struct gesture *gesture, int relay, bool cancel, bool second)
{
    if (!cancel && access("edge_feedback", F_OK) != 0) return false;
    // Provider delivery runs off the input loop. A second threshold gets a
    // distinct token. A cancellation retires both tokens for this gesture.
    const uint64_t token = gesture->power_down_us + (second || cancel ? 1 : 0);
    if (send_edge_signal(relay, token, cancel)) return true;
    char press_id[32];
    snprintf(press_id, sizeof press_id, "%" PRIu64, token);
    volatile sig_atomic_t *job = second ? &second_feedback_pid : &feedback_pid;
    return launch_job(cancel ? &cancel_pid : job, cancel ? "cancel-cue" : "cue", press_id);
}

static int feedback_poll_timeout(const struct gesture *gesture, uint32_t second_ms)
{
    uint64_t deadline = feedback_deadline_us(gesture);
    if (deadline == 0) return -1;
    if (second_ms) deadline = gesture->power_down_us + UINT64_C(1000) * second_ms;
    struct timespec now;
    if (clock_gettime(CLOCK_MONOTONIC, &now) < 0) return -1;
    const uint64_t now_us = UINT64_C(1000000) * (uint64_t)now.tv_sec + (uint64_t)now.tv_nsec / 1000;
    const uint64_t expires = gesture->power_down_us + UINT64_C(1000) * gesture->hold.max_ms;
    if (now_us > expires) return -1;
    if (now_us >= deadline) return 0;
    const uint64_t milliseconds = (deadline - now_us + 999) / 1000;
    return milliseconds > INT_MAX ? INT_MAX : (int)milliseconds;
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
    struct pollfd inputs[WATCH_COUNT];
    for (int key = 0; key < KEY_COUNT; ++key) inputs[key] = (struct pollfd){ .fd = -1, .events = POLLIN };
    if (open_inputs(inputs) != 0) return EXIT_FAILURE;

    struct gesture gesture = {0};
    if (!read_pressed_keys(inputs, &gesture)) return EXIT_FAILURE;
    struct sigaction child_signal = { .sa_handler = reap_children, .sa_flags = SA_NOCLDSTOP };
    sigemptyset(&child_signal.sa_mask);
    if (sigaction(SIGCHLD, &child_signal, NULL) < 0) {
        perror("observe action exit");
        return EXIT_FAILURE;
    }
    struct sigaction broken_pipe = { .sa_handler = SIG_IGN };
    sigemptyset(&broken_pipe.sa_mask);
    if (sigaction(SIGPIPE, &broken_pipe, NULL) < 0) return EXIT_FAILURE;
    inputs[EDGE_WATCH] = (struct pollfd){ .fd = watch_edge_feedback(), .events = POLLIN };
    inputs[EDGE_STREAM] = (struct pollfd){ .fd = -1 };
    int *relay = &inputs[EDGE_STREAM].fd;
    if (access("edge_feedback", F_OK) == 0) *relay = open_edge_relay();
    struct key_transition transitions[KEY_COUNT] = {0};
    bool valid_window = true;
    bool waiting_for_cue = false;
    uint32_t second_ms = 0;
    bool requested_cue = false;
    bool second_sent = false;
    FILE *ready = fopen("listener_ready", "w");
    if (ready == NULL || fclose(ready) != 0) return EXIT_FAILURE;
    for (;;) {
        const int timeout = waiting_for_cue ? feedback_poll_timeout(&gesture, second_ms) : -1;
        if (poll(inputs, WATCH_COUNT, timeout) < 0) {
            if (errno == EINTR) continue;
            perror("poll input");
            return EXIT_FAILURE;
        }
        if (inputs[EDGE_STREAM].revents != 0) {
            close(*relay);
            *relay = -1;
        }
        if ((inputs[EDGE_WATCH].revents & POLLIN) != 0 && edge_feedback_changed(inputs[EDGE_WATCH].fd)) {
            // A bridge reconnect touches this file after pairing a replacement APK.
            if (*relay >= 0) close(*relay);
            *relay = access("edge_feedback", F_OK) == 0 ? open_edge_relay() : -1;
        }
        for (int key = 0; key < KEY_COUNT; ++key) {
            if (inputs[key].revents & (POLLERR | POLLHUP | POLLNVAL)) {
                fprintf(stderr, "Lost %s\n", device_names[key]);
                return EXIT_FAILURE;
            }
        }
        bool activate = false;
        bool cue_on_release = false;
        uint64_t held_ms = 0;
        for (;;) {
            // Separate evdev queues can both contain a complete press and release.
            for (enum key key = VOLUME_DOWN; key < KEY_COUNT; ++key) {
                if (!read_transition(inputs[key].fd, key, &transitions[key])) return EXIT_FAILURE;
            }
            const enum key key = next_transition(transitions);
            if (key == KEY_COUNT) break;
            const struct key_transition event = transitions[key];
            transitions[key].pending = false;
            if (key == POWER && event.down && !gesture.down[POWER]) {
                valid_window = read_hold_window(&window);
                if (!valid_window) fprintf(stderr, "Cannot read the saved hold window.\n");
                second_ms = 0;
                second_sent = false;
                waiting_for_cue = valid_window && window.min_ms < window.max_ms && access("edge_feedback", F_OK) == 0;
                requested_cue = false;
            }
            const bool held = update_gesture(&gesture, key, event.down, event.time_us, window);
            if (held && valid_window) {
                if (!activate) {
                    cue_on_release = !requested_cue;
                    // If the keyguard was still up at the threshold, retry the same
                    // token on release. A visible pulse continues without restarting.
                    if (requested_cue && access("edge_feedback", F_OK) == 0) {
                        send_edge_signal(*relay, gesture.power_down_us + second_sent, false);
                    }
                    held_ms = (event.time_us - gesture.power_down_us) / 1000;
                }
                activate = true;
                requested_cue = false;
            } else if (requested_cue && (gesture.chord || !gesture.down[POWER])) {
                signal_feedback(&gesture, *relay, true, false);
                requested_cue = false;
            }
        }
        // Process any queued release or volume event before the hold deadline.
        if (activate) {
            char release[40];
            snprintf(release, sizeof release, "%s:%" PRIu64,
                     cue_on_release ? "release" : "cue-requested", held_ms);
            launch_job(&action_pid, "dispatch", release);
            // Rebuild a lost command relay only on demand, never in an idle loop.
            if (*relay < 0 && access("edge_feedback", F_OK) == 0) *relay = open_edge_relay();
        }
        if (waiting_for_cue && feedback_poll_timeout(&gesture, second_ms) == 0) {
            // One further deadline only while a configured longer press is held.
            second_sent = second_ms != 0;
            requested_cue = signal_feedback(&gesture, *relay, false, second_sent) || requested_cue;
            second_ms = second_ms ? 0 : second_cue_ms(gesture.hold);
            waiting_for_cue = second_ms != 0;
        }
    }
}
