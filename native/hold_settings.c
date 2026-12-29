// SPDX-License-Identifier: GPL-3.0-only
#define _POSIX_C_SOURCE 200809L
#include <errno.h>
#include <inttypes.h>
#include <stdio.h>
#include <stdlib.h>
#include <unistd.h>

#include "hold_settings.h"

static const char hold_path[] = "hold-window";

static bool parse_ms(const char *text, uint32_t *milliseconds)
{
    if (*text == '\0') return false;
    for (const char *digit = text; *digit != '\0'; ++digit) {
        if (*digit < '0' || *digit > '9') return false;
    }
    errno = 0;
    unsigned long value = strtoul(text, NULL, 10);
    if (errno != 0 || value == 0 || value > UINT32_MAX) return false;
    *milliseconds = (uint32_t)value;
    return true;
}

bool parse_hold_window(const char *minimum, const char *maximum, struct hold_window *window)
{
    struct hold_window parsed;
    if (!parse_ms(minimum, &parsed.min_ms) || !parse_ms(maximum, &parsed.max_ms) ||
        parsed.min_ms > parsed.max_ms) return false;
    *window = parsed;
    return true;
}

// Read only after the first cue. Dispatch validates the full record on release.
uint32_t second_cue_ms(struct hold_window window)
{
    FILE *file = fopen("long-action", "r");
    if (file == NULL) return 0;
    char number[11], separator;
    uint32_t split;
    int fields = fscanf(file, "%10[0-9]%c", number, &separator);
    fclose(file);
    return fields == 2 && separator == ' ' && number[0] != '0' && parse_ms(number, &split)
           && split > window.min_ms && split <= window.max_ms ? split : 0;
}

bool read_hold_window(struct hold_window *window)
{
    FILE *file = fopen(hold_path, "r");
    if (file == NULL) {
        if (errno != ENOENT) return false;
        *window = default_hold_window;
        return true;
    }
    char minimum[11], maximum[11], separator, ending;
    const int fields = fscanf(file, "%10[0-9]%c%10[0-9]%c",
                              minimum, &separator, maximum, &ending);
    const bool read_ok = fgetc(file) == EOF && !ferror(file);
    const bool closed = fclose(file) == 0;
    return fields == 4 && separator == ' ' && ending == '\n' && read_ok && closed &&
           parse_hold_window(minimum, maximum, window);
}

bool save_hold_window(struct hold_window window)
{
    if (window.min_ms == 0 || window.min_ms > window.max_ms) return false;
    char temporary[] = "hold-window.XXXXXX";
    int fd = mkstemp(temporary);
    if (fd < 0) return false;

    FILE *file = fdopen(fd, "w");
    if (file == NULL) {
        close(fd);
        unlink(temporary);
        return false;
    }
    const bool written = fprintf(file, "%" PRIu32 " %" PRIu32 "\n",
                                 window.min_ms, window.max_ms) > 0 &&
                         fflush(file) == 0 && fsync(fd) == 0;
    const bool closed = fclose(file) == 0;
    if (written && closed && rename(temporary, hold_path) == 0) return true;
    unlink(temporary);
    return false;
}
