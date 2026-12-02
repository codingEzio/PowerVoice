#!/system/bin/sh
# SPDX-License-Identifier: GPL-3.0-only
set -eu
operation=$1
directory=$2
cd "$directory"
umask 077
exec 9>control.lock
flock -n 8 8>&9 || { printf 'Another operation is active.\n' >&2; exit 1; }

suppression_key=speech_assist_power_wakeup
tile='com.openai.chatgpt/com.openai.feature.voice.impl.quicktile.QuickTileService'

read_pid() {
    [ -s "$1" ] && read -r pid < "$1" || return 1
    case "$pid" in ''|*[!0-9]*) return 1 ;; esac
}

guard_is_running() {
    read_pid guard_pid || return 1
    [ -r "/proc/$pid/cmdline" ] || return 1
    command_line=$(tr '\000' '\n' < "/proc/$pid/cmdline" 2>/dev/null) || return 1
    expected=$(printf '%s\n' /system/bin/sh "$directory/guard.sh" "$directory")
    [ "$command_line" = "$expected" ]
}

listener_is_running() {
    read_pid listener_pid || return 1
    [ "$(readlink "/proc/$pid/exe" 2>/dev/null || true)" = "$directory/listener" ]
}

status() {
    result=stopped
    action=none
    listener=0
    guard=0
    if [ -s state ]; then read -r result < state; fi
    if guard_is_running; then
        guard=$pid
        if listener_is_running && [ -f listener_ready ]; then
            listener=$pid
            result=running
        fi
    elif [ "$result" != failed ]; then
        result=stopped
    fi
    case "$result" in starting|running|retrying|stopped|failed) ;; *) result=failed ;; esac
    if [ -s last_action ]; then read -r action < last_action; fi
    case "$action" in dispatched|skipped_or_failed) ;; *) action=none ;; esac
    desired=disabled
    if [ -f enabled ]; then desired=enabled; fi
    printf '{"state":"%s","desired":"%s","guardPid":%s,"listenerPid":%s,"lastAction":"%s"}\n' \
        "$result" "$desired" "$guard" "$listener" "$action"
}

stop_guard() {
    if guard_is_running; then
        kill "$pid"
        for attempt in 1 2 3 4 5 6 7 8 9 10; do
            if ! guard_is_running; then break; fi
            sleep 0.2
        done
        if guard_is_running; then printf 'Guard did not stop.\n' >&2; return 1; fi
    fi
    if listener_is_running; then kill "$pid"; fi
    rm -f guard_pid listener_pid listener_ready state last_action
}

restore_key() {
    if [ ! -s original_key ]; then return 0; fi
    read -r original < original_key
    case "$original" in
        null) settings delete secure "$suppression_key" >/dev/null ;;
        0|1) settings put secure "$suppression_key" "$original" ;;
        *) printf 'Invalid saved OEM setting.\n' >&2; return 1 ;;
    esac
    [ "$(settings get secure "$suppression_key")" = "$original" ] || return 1
    rm -f original_key
}

start_guard() {
    [ -x listener ] && [ -f guard.sh ] || { printf 'Run install first.\n' >&2; return 1; }
    if guard_is_running; then return 0; fi
    stop_guard
    if [ ! -s original_key ]; then
        original=$(settings get secure "$suppression_key")
        case "$original" in null|0|1) ;; *) printf 'Unsupported OEM setting.\n' >&2; return 1 ;; esac
        printf '%s\n' "$original" > original_key
    fi
    /system/bin/nohup /system/bin/setsid /system/bin/sh "$directory/guard.sh" "$directory" \
        > guard.log 2>&1 </dev/null 9>&- &
    printf '%s\n' "$!" > guard_pid
    for attempt in 1 2 3 4 5 6 7 8 9 10; do
        if guard_is_running && listener_is_running && [ -f listener_ready ]; then
            if cmd statusbar add-tile "$tile" &&
               settings put secure "$suppression_key" 0 &&
               [ "$(settings get secure "$suppression_key")" = 0 ]; then
                return 0
            fi
            break
        fi
        sleep 0.2
    done
    if [ -f listener.log ]; then cat listener.log >&2; fi
    stop_guard
    restore_key
    printf 'Could not arm PowerVoice.\n' >&2
    return 1
}

case "$operation" in
    install)
        stop_guard
        chmod 700 "$3/listener"
        mv -f "$3/listener" "$3/guard.sh" "$3/control.sh" .
        rmdir "$3"
        start_guard
        touch enabled
        ;;
    start)
        start_guard
        touch enabled
        ;;
    rearm)
        previous=stopped
        if [ -s state ]; then read -r previous < state; fi
        if [ -f enabled ] && [ "$previous" != failed ]; then start_guard; fi
        ;;
    stop)
        rm -f enabled
        stop_guard
        restore_key
        ;;
    status) ;;
    hold)
        shift 2
        ./listener --hold "$@"
        exit
        ;;
    receiver)
        stop_guard
        printf '%s\n' "${3-}" > status_receiver
        if [ -f enabled ]; then start_guard; fi
        ;;
    *) exit 2 ;;
esac
status
