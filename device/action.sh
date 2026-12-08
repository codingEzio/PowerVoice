#!/system/bin/sh
# SPDX-License-Identifier: GPL-3.0-only
set -eu
umask 077

valid_action() {
    [ "$#" -ge 1 ] || return 1
    case "$1" in
        chatgpt|system-assistant|wifi-settings) [ "$#" -eq 1 ] ;;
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
        system-assistant) activity -a android.intent.action.ASSIST -p com.heytap.speechassist ;;
        app) launch_app ;;
        activity) activity -n "$component" ;;
        wifi-settings) activity -a android.settings.WIFI_SETTINGS ;;
    esac
}

operation=$1
shift
case "$operation" in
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
        if [ -f enabled ] && load_action && dispatch "$@"; then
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
