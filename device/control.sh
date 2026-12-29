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

edge_feedback_state() {
    if [ -f edge_feedback ]; then printf 'true'; else printf 'false'; fi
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
    [ -x listener ] && [ -f guard.sh ] && [ -f action.sh ] || { printf 'Run install first.\n' >&2; return 1; }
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

check_split() {
    case "$1" in ''|0*|*[!0-9]*) return 2 ;; esac
    # The Android shell's builtin test compares signed 32-bit values.
    compare=test
    if [ -x /system/bin/test ]; then compare=/system/bin/test; fi
    [ "${#1}" -le 10 ] && "$compare" "$1" -gt "$2" && "$compare" "$1" -le "$3" || {
        printf 'Keep the longer hold above the minimum and within the maximum, or turn it off.\n' >&2
        return 2
    }
}

case "$operation" in
    install)
        case "$#:${4-}" in
            3:|4:keep-state) ;;
            *) printf 'Invalid install mode.\n' >&2; exit 2 ;;
        esac
        arm=true
        if [ "${4-}" = keep-state ] && [ ! -f enabled ]; then arm=false; fi
        for artifact in listener guard.sh control.sh action.sh; do
            if [ ! -f "$3/$artifact" ]; then printf 'Incomplete PowerVoice update.\n' >&2; exit 1; fi
        done
        chmod 700 "$3/listener"
        stop_guard
        if ! mv -f "$3/listener" "$3/guard.sh" "$3/control.sh" "$3/action.sh" . || ! rmdir "$3"; then
            restore_key
            exit 1
        fi
        if [ "$arm" = true ]; then
            start_guard
            touch enabled
        fi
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
    snapshot)
        service_status=$(status)
        saved_action=$(sh ./action.sh configure)
        saved_hold=$(./listener --hold)
        longer=$(sh ./action.sh long)
        printf '{"installed":true,"serviceVersion":12,"status":%s,"selection":%s,"hold":%s,"longHold":%s,"edgeFeedback":%s}\n' \
            "$service_status" "$saved_action" "$saved_hold" "$longer" "$(edge_feedback_state)"
        exit
        ;;
    long)
        shift 2
        if [ "$#" -gt 0 ] && [ "$1" != off ]; then
            window=$(./listener --hold)
            minimum=${window#*:}
            minimum=${minimum%%,*}
            maximum=${window##*:}
            maximum=${maximum%?}
            check_split "$1" "$minimum" "$maximum"
        fi
        sh ./action.sh long "$@"
        exit
        ;;
    hold)
        shift 2
        if [ -e long-action ] && [ "$#" -gt 0 ]; then
            read -r split rest < long-action
            if [ "$1" = reset ]; then check_split "$split" 280 2500
            else check_split "$split" "$1" "${2-}"; fi
        fi
        ./listener --hold "$@"
        exit
        ;;
    action)
        shift 2
        sh ./action.sh configure "$@"
        exit
        ;;
    feedback)
        case "$#:${3-}" in
            2:) ;;
            3:on) touch edge_feedback ;;
            3:off) rm -f edge_feedback ;;
            *) printf 'Use feedback, feedback on, or feedback off.\n' >&2; exit 2 ;;
        esac
        printf '{"edgeFeedback":%s}\n' "$(edge_feedback_state)"
        exit
        ;;
    preview)
        sh ./action.sh preview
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
