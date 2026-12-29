#!/system/bin/sh
# SPDX-License-Identifier: GPL-3.0-only
set -eu
operation=$1
directory=$2
cd "$directory"
umask 077
exec 9>bridge.lock
flock -n 8 8>&9 || { printf 'Another app bridge operation is active.\n' >&2; exit 1; }

running() {
    [ -s pid ] && read -r pid < pid || return 1
    case "$pid" in ''|*[!0-9]*) return 1 ;; esac
    live_pids=$(timeout 2 pidof pv-control) || return 1
    case " $live_pids " in *" $pid "*) return 0 ;; *) return 1 ;; esac
}

stop() {
    if running; then
        kill "$pid"
        for attempt in 1 2 3 4 5 6 7 8 9 10; do
            if ! running; then break; fi
            sleep 0.1
        done
        if running; then printf 'App bridge did not stop.\n' >&2; return 1; fi
    fi
    rm -f pid ready
    # A failed automatic restart must keep the original opt-in for a later check.
    if [ "$operation" != recover ]; then rm -f apk key; fi
}

case "$operation" in
    connect|recover)
        if [ "$operation" = recover ]; then
            # An explicit disconnect removes the pairing files. Never pair a new
            # app, resume a disabled shortcut or wake a healthy app for a check.
            if [ ! -s key ] || [ ! -s apk ] || [ ! -f ../power-voice/enabled ]; then
                printf '%s\n' '{"appBridge":"skipped"}'
                exit 0
            fi
            if running && [ -f ready ] && [ -r "$(cat apk)" ]; then
                printf '%s\n' '{"appBridge":"running"}'
                exit 0
            fi
        fi
        package=$(timeout 4 pm path --user current org.powervoice.android)
        install_path=${package#package:}
        case "$install_path" in
            /data/app/*/base.apk) [ -r "$install_path" ] ;;
            *) printf 'Install the PowerVoice Android app first.\n' >&2; exit 1 ;;
        esac
        if ! pair=$(timeout 5 content call --uri content://org.powervoice.android.bridge --method pair); then
            printf 'Open PowerVoice on the phone and retry the app connection.\n' >&2
            exit 1
        fi
        secret=$(printf '%s\n' "$pair" | sed -n 's/^Result: Bundle\[{key=\([0-9a-f]\{64\}\)}\]$/\1/p')
        if [ "${#secret}" -ne 64 ]; then
            printf 'Could not authorize the PowerVoice app connection.\n' >&2
            exit 1
        fi
        if [ "$operation" = recover ] && [ "$(cat key)" != "$secret" ]; then
            printf 'App pairing changed. Reconnect explicitly.\n' >&2
            exit 1
        fi
        if running && [ -f ready ] && [ "$(cat apk)" = "$install_path" ] &&
            [ "$(cat key)" = "$secret" ]; then
            printf '{"appBridge":"running"}\n'
            exit
        fi
        stop
        if [ "$operation" != recover ]; then printf '%s\n' "$secret" > key; fi
        printf '%s\n' "$install_path" > apk
        CLASSPATH="$install_path" /system/bin/nohup /system/bin/setsid /system/bin/app_process /system/bin \
            --nice-name=pv-control org.powervoice.android.control.BridgeServer "$directory" "$install_path" \
            > bridge.log 2>&1 </dev/null 9>&- &
        printf '%s\n' "$!" > pid
        for attempt in 1 2 3 4 5 6 7 8 9 10 11 12 13 14 15 16 17 18 19 20; do
            if running && [ -f ready ]; then
                printf '{"appBridge":"running"}\n'
                exit
            fi
            sleep 0.1
        done
        if [ -s bridge.log ]; then cat bridge.log >&2; fi
        stop
        printf 'Could not start the PowerVoice app connection.\n' >&2
        exit 1
        ;;
    disconnect)
        stop
        printf '{"appBridge":"stopped"}\n'
        ;;
    *) exit 2 ;;
esac
