#!/system/bin/sh
# SPDX-License-Identifier: GPL-3.0-only
set -eu
umask 077

valid_action() {
    [ "$#" -ge 1 ] || return 1
    case "$1" in
        chatgpt|gemini|google-voice|camera|media-toggle|system-assistant|wifi-settings) [ "$#" -eq 1 ] ;;
        app|activity)
            [ "$#" -eq 2 ] || return 1
            package='[a-zA-Z][a-zA-Z0-9_]*(\.[a-zA-Z][a-zA-Z0-9_]*)+'
            class='\.?[a-zA-Z_$][a-zA-Z0-9_$]*(\.[a-zA-Z_$][a-zA-Z0-9_$]*)*'
            target=$package
            [ "$1" != activity ] || target="$package/$class"
            case "$2" in ''|*[!a-zA-Z0-9_./\$]*) return 1 ;; esac
            printf '%s\n' "$2" | grep -Eq "^$target\$"
            ;;
        *) return 1 ;;
    esac
}

load_action() {
    mode=chatgpt
    component=
    if [ -e action ]; then
        if ! {
            IFS=' ' read -r mode component &&
            ! IFS= read -r extra &&
            [ -z "${extra-}" ]
        } < action; then
            printf 'Cannot read the saved action. Select a new action.\n' >&2
            return 1
        fi
    fi
    if ! valid_action "$mode" ${component:+"$component"}; then
        printf 'Invalid saved action. Select a new action.\n' >&2
        return 1
    fi
}

receipt() {
    if [ -n "$component" ]; then
        printf '{"action":"%s","target":"%s"}\n' "$mode" "$component"
    else
        printf '{"action":"%s","target":null}\n' "$mode"
    fi
}

write_record() {
    temporary=$(mktemp "$1.XXXXXX") || return 1
    if printf '%s\n' "$2" > "$temporary" && mv -f "$temporary" "$1"; then return 0; fi
    unlink "$temporary"
    return 1
}

activity() {
    output=$(timeout 5 am start --user current "$@" 2>&1) || {
        printf '%s\n' "$output" >&2
        return 1
    }
    if printf '%s\n' "$output" | grep -Eq '^(Error|Exception|Security exception)(:| )'; then
        printf '%s\n' "$output" >&2
        return 1
    fi
}

launch_app() {
    # Launcher activities can omit CATEGORY_DEFAULT. Resolve an explicit component.
    launchers=$(timeout 3 cmd package query-activities --user current --components \
        -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -p "$component") || return 1
    launcher=$(printf '%s\n' "$launchers" | head -n 1)
    case "$launcher" in
        "$component/"?*) activity -a android.intent.action.MAIN -c android.intent.category.LAUNCHER \
            -f 0x10200000 -n "$launcher" ;;
        *) printf 'No launcher activity found for %s.\n' "$component" >&2; return 1 ;;
    esac
}

dump_state() {
    pattern=$1
    shift
    # Drain the whole dump. Never pass it as an argument to an Android command.
    { dumpsys -t 2 "$@" && printf '%s\n' PowerVoiceDumpComplete; } |
        grep -E "^${pattern}\$|^PowerVoiceDumpComplete\$|DUMP TIMEOUT"
}

awake_and_unlocked() {
    # The current ColorOS policy dump includes both keyguard and interactivity.
    policy=$(dump_state '[[:space:]]+(showing=(true|false)|interactiveState=[^[:space:]]+)[[:space:]]*' window policy) || return 1
    case "$policy" in
        *'DUMP TIMEOUT'*|*showing=true*) return 1 ;;
        *showing=false*PowerVoiceDumpComplete) ;;
        *) return 1 ;;
    esac
    interactive=$(printf '%s\n' "$policy" |
        sed -n 's/^[[:space:]]*interactiveState=\([^[:space:]]*\)[[:space:]]*$/\1/p')
    case "$interactive" in
        INTERACTIVE_STATE_AWAKE) return 0 ;;
        '') ;; # Older policy dumps require the separate power check.
        *) return 1 ;;
    esac

    power=$(dump_state '[[:space:]]*mWakefulness=Awake[[:space:]]*' power) || return 1
    case "$power" in
        *'DUMP TIMEOUT'*) return 1 ;;
        *mWakefulness=Awake*PowerVoiceDumpComplete) return 0 ;;
        *) return 1 ;;
    esac
}

edge_signal() {
    intent_action=$1
    press_id=${2:-0}
    response=$(timeout 2 content call --uri content://org.powervoice.android.bridge --method edge \
        --arg "$intent_action" --extra "pressId:l:$press_id" </dev/null 2>&1) || true
    case "$response" in
        'Result: Bundle[{edgeAccepted=true}]') return 0 ;;
        *'Unknown pairing operation.'*)
            # Older PowerVoice APKs offer the original receiver only.
            timeout 2 am broadcast --receiver-foreground --user current \
                -a "$intent_action" -n org.powervoice.android/.ui.feedback.EdgeFeedbackReceiver \
                --el pressId "$press_id" </dev/null >/dev/null 2>&1
            ;;
        *) return 1 ;;
    esac
}

dispatch() {
    if ! awake_and_unlocked; then
        printf 'Action skipped. Wake and unlock the phone.\n' >&2
        return 1
    fi
    if [ "$operation" = dispatch ] && [ ! -f enabled ]; then return 1; fi
    if [ "${1-}" != cue-requested ] && [ -f edge_feedback ]; then
        edge_signal org.powervoice.EDGE_FEEDBACK_V1 &
    fi
    case "$mode" in
        chatgpt) timeout 5 cmd statusbar click-tile \
            com.openai.chatgpt/com.openai.feature.voice.impl.quicktile.QuickTileService ;;
        gemini) activity -n com.google.android.apps.bard/.shellapp.BardEntryPointActivity ;;
        google-voice) activity -n com.google.android.googlequicksearchbox/com.google.android.voicesearch.handsfree.HandsFreeActivity ;;
        camera) activity -a android.media.action.STILL_IMAGE_CAMERA ;;
        media-toggle) timeout 5 input keyevent 85 ;;
        system-assistant) activity -a android.intent.action.ASSIST -p com.heytap.speechassist ;;
        app) launch_app ;;
        activity) activity -n "$component" ;;
        wifi-settings) activity -a android.settings.WIFI_SETTINGS ;;
    esac
}

valid_threshold() {
    case "$1" in ''|0*|*[!0-9]*) return 1 ;; esac
    # Android mksh wraps UINT32_MAX to -1. Avoid spawning a process on normal holds.
    [ "${#1}" -lt 10 ] && return 0
    [ "${#1}" -eq 10 ] || return 1
    if [ -x /system/bin/test ]; then /system/bin/test "$1" -le 4294967295
    else test "$1" -le 4294967295; fi
}

load_long() {
    {
        IFS=' ' read -r threshold mode component &&
        ! IFS= read -r extra && [ -z "${extra-}" ]
    } < long-action || return 1
    valid_threshold "$threshold" && valid_action "$mode" ${component:+"$component"}
}

select_release() {
    case "${1-}" in
        cue-requested:*|release:*)
            elapsed=${1#*:}
            valid_threshold "$elapsed" || return 1
            if [ -e long-action ]; then
                load_long || return 1
                if [ "${#elapsed}" -eq 10 ] && [ -x /system/bin/test ]; then
                    if /system/bin/test "$elapsed" -ge "$threshold"; then return 0; fi
                elif [ "${#threshold}" -le "${#elapsed}" ] && [ "$elapsed" -ge "$threshold" ]; then
                    return 0
                fi
            fi
            ;;
    esac
    load_action
}

operation=$1
shift
case "$operation" in
    relay)
        # Only load the APK already paired by the authenticated control bridge.
        # Missing or replaced APKs leave the normal per-press provider fallback available.
        IFS= read -r apk < ../power-voice-app/apk || exit 1
        case "$apk" in /data/app/*/org.powervoice.android-*/base.apk) ;; *) exit 1 ;; esac
        [ -r "$apk" ] && [ -r /system/framework/content.jar ] || exit 1
        export CLASSPATH="$apk:/system/framework/content.jar"
        exec /system/bin/app_process /system/bin --nice-name=pv-edge \
            org.powervoice.android.control.EdgeCommand >/dev/null
        ;;
    long)
        if [ "${1-}" = off ] && [ "$#" -eq 1 ]; then
            rm -f long-action
        elif [ "$#" -gt 0 ]; then
            value=$1
            shift
            valid_threshold "$value" && valid_action "$@" || exit 2
            write_record long-action "$value $1${2:+ $2}"
        fi
        if [ -e long-action ]; then
            load_long || exit 1
            printf '{"thresholdMs":%s,"selection":%s}\n' "$threshold" "$(receipt)"
        else
            printf 'null\n'
        fi
        ;;
    configure)
        if [ "$#" -gt 0 ]; then
            if ! valid_action "$@"; then
                printf 'Invalid action or target. See power-voice --help.\n' >&2
                exit 2
            fi
            mode=$1
            component=${2-}
            if ! write_record action "$mode${component:+ $component}"; then
                printf 'Could not save the power action.\n' >&2
                exit 1
            fi
        fi
        load_action
        receipt
        ;;
    dispatch)
        if [ "$#" = 0 ]; then set -- release; fi
        if [ -f enabled ] && select_release "${1-}" && dispatch "${1%%:*}"; then
            write_record last_action dispatched
        else
            write_record last_action skipped_or_failed
            exit 1
        fi
        ;;
    cue)
        [ -f enabled ] && [ -f edge_feedback ] && edge_signal org.powervoice.EDGE_FEEDBACK_V1 "$1"
        ;;
    cancel-cue)
        edge_signal org.powervoice.EDGE_CANCEL_V1 "$1"
        ;;
    preview) load_action && dispatch && receipt ;;
    *) exit 2 ;;
esac
