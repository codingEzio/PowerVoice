// SPDX-License-Identifier: GPL-3.0-only
#define _GNU_SOURCE
#include "edge_relay.h"

#include <errno.h>
#include <fcntl.h>
#include <signal.h>
#include <string.h>
#include <sys/inotify.h>
#include <sys/prctl.h>
#include <unistd.h>

int watch_edge_feedback(void)
{
    const int watch = inotify_init1(IN_NONBLOCK | IN_CLOEXEC);
    if (watch < 0) return -1;
    if (inotify_add_watch(watch, ".", IN_CREATE | IN_DELETE | IN_MOVED_FROM | IN_MOVED_TO | IN_ATTRIB) < 0) {
        close(watch);
        return -1;
    }
    return watch;
}

bool edge_feedback_changed(int watch)
{
    _Alignas(struct inotify_event) char buffer[4096];
    const ssize_t count = read(watch, buffer, sizeof buffer);
    for (ssize_t offset = 0; offset < count;) {
        const struct inotify_event *event = (const void *)(buffer + offset);
        if ((event->mask & IN_Q_OVERFLOW) != 0 ||
            (event->len > 0 && strcmp(event->name, "edge_feedback") == 0)) return true;
        offset += sizeof *event + event->len;
    }
    return false;
}

int open_edge_relay(void)
{
    int ends[2];
    if (pipe2(ends, O_CLOEXEC) < 0) return -1;
    if (fcntl(ends[1], F_SETFL, O_NONBLOCK) < 0) {
        close(ends[0]);
        close(ends[1]);
        return -1;
    }
    const pid_t owner = getpid();
    const pid_t relay = fork();
    if (relay == 0) {
        if (prctl(PR_SET_PDEATHSIG, SIGTERM, 0, 0, 0) < 0 || getppid() != owner ||
            dup2(ends[0], STDIN_FILENO) < 0) _exit(1);
        close(ends[0]);
        close(ends[1]);
        execl("/system/bin/content", "content", "write", "--uri",
              "content://org.powervoice.android.bridge/edge-relay", (char *)NULL);
        _exit(1);
    }
    close(ends[0]);
    if (relay < 0) {
        close(ends[1]);
        return -1;
    }
    return ends[1];
}

bool send_edge_signal(int relay, uint64_t press_id, bool cancel)
{
    if (relay < 0) return false;
    // Match the one-byte command and big-endian timestamp read by EdgeCueStream.
    unsigned char frame[9] = { cancel ? 2 : 1 };
    for (int byte = 8; byte > 0; --byte) {
        frame[byte] = (unsigned char)press_id;
        press_id >>= 8;
    }
    ssize_t count;
    do {
        count = write(relay, frame, sizeof frame);
    } while (count < 0 && errno == EINTR);
    return count == (ssize_t)sizeof frame;
}
