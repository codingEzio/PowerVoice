#!/bin/sh
# SPDX-License-Identifier: GPL-3.0-only
set -eu

root=$1
scratch=$2
mkdir -p "$scratch/sdk/platform-tools"
cleanup() {
    unlink "$scratch/sdk/platform-tools/adb"
    rmdir "$scratch/sdk/platform-tools" "$scratch/sdk"
}
trap cleanup EXIT

cat > "$scratch/sdk/platform-tools/adb" <<'ADB'
#!/bin/sh
set -eu
[ "$1" = -s ] && [ "$2" = fixture ] && [ "$3" = shell ]
shift 3
if [ "$1" = getprop ]; then
    [ "$2" = ro.product.model ]
    printf 'PKG110\n'
    exit
fi
prefix='sh /data/local/tmp/power-voice/control.sh '
destination=/data/local/tmp/power-voice
case "$1" in
    "$prefix"long" $destination"*) operation=long ;;
    "$prefix"hold" $destination"*) operation=hold ;;
    "$prefix"action" $destination"*) operation=action ;;
    "$prefix"preview" $destination") operation=preview ;;
    "$prefix"stop" $destination") operation=stop ;;
    "$prefix"feedback" $destination"*) operation=feedback ;;
    "if [ -f $destination/control.sh ]; then ${prefix}snapshot $destination;"*)
        exec sh "$CONTROL_SH" snapshot "$DEVICE_DIR"
        ;;
    *) exit 1 ;;
esac
arguments=${1#"$prefix$operation $destination"}
exec sh -c 'exec sh "$1" "$2" "$3"'"$arguments" fake-adb "$CONTROL_SH" "$operation" "$DEVICE_DIR"
ADB

cat > "$scratch/action-tool" <<'ANDROID'
#!/bin/sh
set -eu
case "${0##*/}" in
    flock) exit 0 ;;
    timeout) shift; exec "$@" ;;
    pidof)
        [ "$1" = pv-control ]
        printf '2147483646\n'
        ;;
    dumpsys)
        if [ "${LARGE_DUMP-}" = yes ]; then
            awk 'BEGIN { for (i = 0; i < 20000; i++) print "unrelated Android diagnostic output" }'
        fi
        case "$*" in
            '-t 2 power')
                if [ "${DUMP_FAILURE-}" = power ]; then exit 1; fi
                printf '  mWakefulness=%s\n' "${WAKEFULNESS:-Awake}"
                ;;
            '-t 2 window policy')
                printf '    showing=%s\n' "${KEYGUARD:-false}"
                if [ -n "${INTERACTIVE_STATE-}" ]; then
                    printf '    interactiveState=%s\n' "$INTERACTIVE_STATE"
                fi
                ;;
            *) exit 1 ;;
        esac
        case "${DUMP_FAILURE-}" in
            timeout) printf '*** SERVICE DUMP TIMEOUT (2000ms) EXPIRED ***\n' ;;
            partial) exit 1 ;;
        esac
        ;;
    settings)
        case "$*" in
            'put secure speech_assist_power_wakeup 1') printf '1\n' > oem_setting ;;
            'get secure speech_assist_power_wakeup') cat oem_setting ;;
            *) exit 1 ;;
        esac
        ;;
    content)
        case "${EDGE_PROVIDER-}" in
            legacy) printf 'IllegalArgumentException: Unknown pairing operation.\n' >&2; exit 1 ;;
            unavailable) exit 1 ;;
        esac
        printf '%s\n' "$*" >> edge_events
        printf 'Result: Bundle[{edgeAccepted=true}]\n'
        ;;
    input)
        printf '%s %s\n' "${0##*/}" "$*" >> commands
        ;;
    cmd|am)
        if [ "${0##*/}:$1" = am:broadcast ]; then
            printf '%s\n' "$*" >> edge_events
            exit 0
        fi
        if [ "${0##*/}" = cmd ] && [ "$1" = package ]; then
            [ "$*" = 'package query-activities --user current --components -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -p com.android.settings' ]
            if [ "${APP_MISSING-}" = yes ]; then
                printf 'No activities found\n'
            else
                printf '%s\n' 'com.android.settings/.Settings' 'com.android.settings/.Other'
            fi
            exit
        fi
        printf '%s %s\n' "${0##*/}" "$*" >> commands
        if [ "${ACTIVITY_REFUSED-}" = yes ]; then printf 'Error: Activity not started\n'; fi
        ;;
esac
ANDROID
chmod 700 "$scratch/sdk/platform-tools/adb" "$scratch/action-tool"
for tool in flock timeout pidof dumpsys settings content cmd am input; do cp "$scratch/action-tool" "$scratch/$tool"; done
cp "$root/device/action.sh" "$scratch/action.sh"
cat > "$scratch/listener" <<'LISTENER'
#!/bin/sh
[ "$1" = "--hold" ] || exit 2
printf '{"minHoldMs":280,"maxHoldMs":2500}\n'
LISTENER
chmod 700 "$scratch/listener"

cd "$scratch"
export ANDROID_SDK_ROOT="$scratch/sdk"
export CONTROL_SH="$root/device/control.sh"
export DEVICE_DIR="$scratch"
export PATH="$scratch:$PATH"
power_voice() { "$root/bin/power-voice" --serial fixture "$@"; }
dispatch() { env "$@" sh ./action.sh dispatch; }
assert_command() { [ "$(tail -n 1 commands)" = "$1" ]; }

default='{"action":"chatgpt","target":null}'
assistant='{"action":"system-assistant","target":null}'
app='{"action":"app","target":"com.android.settings"}'
activity='com.example.app/.Public$Activity'
activity_json='{"action":"activity","target":"com.example.app/.Public$Activity"}'
wifi='{"action":"wifi-settings","target":null}'

test "$(power_voice action)" = "$default"
test "$(power_voice snapshot)" = '{"installed":true,"serviceVersion":12,"status":{"state":"stopped","desired":"disabled","guardPid":0,"listenerPid":0,"lastAction":"none"},"selection":{"action":"chatgpt","target":null},"hold":{"minHoldMs":280,"maxHoldMs":2500},"longHold":null,"edgeFeedback":false}'
touch enabled
dispatch
assert_command 'cmd statusbar click-tile com.openai.chatgpt/com.openai.feature.voice.impl.quicktile.QuickTileService'
test "$(cat last_action)" = dispatched

test "$(power_voice long 850 wifi-settings)" = '{"thresholdMs":850,"selection":{"action":"wifi-settings","target":null}}'
sh ./action.sh dispatch cue-requested:849
assert_command 'cmd statusbar click-tile com.openai.chatgpt/com.openai.feature.voice.impl.quicktile.QuickTileService'
sh ./action.sh dispatch release:850
assert_command 'am start --user current -a android.settings.WIFI_SETTINGS'
if power_voice long 280 chatgpt 2>/dev/null || power_voice long 2501 chatgpt 2>/dev/null; then exit 1; fi
if power_voice hold 900 1800 2>/dev/null || power_voice hold 150 849 2>/dev/null; then exit 1; fi
if power_voice long 900 app "bad;test" 2>/dev/null; then exit 1; fi
test "$(power_voice long)" = '{"thresholdMs":850,"selection":{"action":"wifi-settings","target":null}}'
test "$(power_voice long 900 app com.android.settings)" = '{"thresholdMs":900,"selection":{"action":"app","target":"com.android.settings"}}'
sh ./action.sh dispatch cue-requested:2300
assert_command 'am start --user current -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -f 0x10200000 -n com.android.settings/.Settings'
previous=$(cat commands)
if KEYGUARD=true sh ./action.sh dispatch release:900 2>/dev/null; then exit 1; fi
test "$(cat commands)" = "$previous"
test "$(sh ./action.sh long 4294967295 wifi-settings)" = '{"thresholdMs":4294967295,"selection":{"action":"wifi-settings","target":null}}'
if sh ./action.sh long 4294967296 chatgpt 2>/dev/null; then exit 1; fi
sh ./action.sh dispatch release:850
assert_command 'cmd statusbar click-tile com.openai.chatgpt/com.openai.feature.voice.impl.quicktile.QuickTileService'
sh ./action.sh dispatch release:4294967295
assert_command 'am start --user current -a android.settings.WIFI_SETTINGS'
test "$(power_voice long off)" = null
test "$(power_voice action)" = "$default"
printf 'Longer hold routing, boundaries, lock screen and removal passed.\n'

test "$(power_voice action system-assistant)" = "$assistant"
test "$(power_voice preview)" = "$assistant"
assert_command 'am start --user current -a android.intent.action.ASSIST -p com.heytap.speechassist'
test "$(cat last_action)" = dispatched

test "$(power_voice action gemini)" = '{"action":"gemini","target":null}'
dispatch
assert_command 'am start --user current -n com.google.android.apps.bard/.shellapp.BardEntryPointActivity'
test "$(power_voice action google-voice)" = '{"action":"google-voice","target":null}'
dispatch
assert_command 'am start --user current -n com.google.android.googlequicksearchbox/com.google.android.voicesearch.handsfree.HandsFreeActivity'
test "$(power_voice action camera)" = '{"action":"camera","target":null}'
dispatch
assert_command 'am start --user current -a android.media.action.STILL_IMAGE_CAMERA'
test "$(power_voice action media-toggle)" = '{"action":"media-toggle","target":null}'
dispatch
assert_command 'input keyevent 85'
test "$(power_voice long 850 media-toggle)" = '{"thresholdMs":850,"selection":{"action":"media-toggle","target":null}}'
sh ./action.sh dispatch release:850
assert_command 'input keyevent 85'
test "$(power_voice long off)" = null

test "$(power_voice action app com.android.settings)" = "$app"
test "$(power_voice action)" = "$app"
dispatch
assert_command 'am start --user current -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -f 0x10200000 -n com.android.settings/.Settings'
test "$(cat last_action)" = dispatched
if dispatch ACTIVITY_REFUSED=yes 2>/dev/null; then exit 1; fi
test "$(cat last_action)" = skipped_or_failed
previous=$(cat commands)
if dispatch APP_MISSING=yes 2>/dev/null; then exit 1; fi
test "$(cat last_action)" = skipped_or_failed
test "$(cat commands)" = "$previous"

test "$(power_voice action activity "$activity")" = "$activity_json"
dispatch
assert_command "am start --user current -n $activity"

test "$(power_voice action wifi-settings)" = "$wifi"
case "$(power_voice snapshot)" in *'"selection":{"action":"wifi-settings","target":null}'*) ;; *) exit 1 ;; esac
if power_voice action activity 'com.example.app/.Invalid; id' 2>/dev/null; then exit 1; fi
test "$(power_voice action)" = "$wifi"
dispatch LARGE_DUMP=yes
assert_command 'am start --user current -a android.settings.WIFI_SETTINGS'
dispatch INTERACTIVE_STATE=INTERACTIVE_STATE_AWAKE DUMP_FAILURE=power
test "$(cat last_action)" = dispatched
previous=$(cat commands)
if dispatch KEYGUARD=true 2>/dev/null || dispatch WAKEFULNESS=Asleep 2>/dev/null; then exit 1; fi
if dispatch INTERACTIVE_STATE=INTERACTIVE_STATE_SLEEP 2>/dev/null; then exit 1; fi
if dispatch DUMP_FAILURE=partial 2>/dev/null || dispatch DUMP_FAILURE=timeout 2>/dev/null; then exit 1; fi
test "$(cat last_action)" = skipped_or_failed
test "$(cat commands)" = "$previous"
test "$(power_voice preview)" = "$wifi"
assert_command 'am start --user current -a android.settings.WIFI_SETTINGS'
test "$(cat last_action)" = skipped_or_failed
test ! -e edge_events
test "$(power_voice feedback on)" = '{"edgeFeedback":true}'
test "$(power_voice preview)" = "$wifi"
for attempt in 1 2 3 4 5 6 7 8 9 10; do
    if [ -s edge_events ]; then break; fi
    sleep 0.05
done
grep -Fqx 'call --uri content://org.powervoice.android.bridge --method edge --arg org.powervoice.EDGE_FEEDBACK_V1 --extra pressId:l:0' edge_events
previous=$(cat commands)
sh ./action.sh cue 1234
grep -Fqx 'call --uri content://org.powervoice.android.bridge --method edge --arg org.powervoice.EDGE_FEEDBACK_V1 --extra pressId:l:1234' edge_events
test "$(cat commands)" = "$previous"
edge_count=$(wc -l < edge_events)
sh ./action.sh dispatch cue-requested
test "$(wc -l < edge_events)" = "$edge_count"
assert_command 'am start --user current -a android.settings.WIFI_SETTINGS'
sh ./action.sh cancel-cue 1234
grep -Fqx 'call --uri content://org.powervoice.android.bridge --method edge --arg org.powervoice.EDGE_CANCEL_V1 --extra pressId:l:1234' edge_events
EDGE_PROVIDER=legacy sh ./action.sh cue 1235
grep -Fqx 'broadcast --receiver-foreground --user current -a org.powervoice.EDGE_FEEDBACK_V1 -n org.powervoice.android/.ui.feedback.EdgeFeedbackReceiver --el pressId 1235' edge_events
edge_count=$(wc -l < edge_events)
if EDGE_PROVIDER=unavailable sh ./action.sh cue 1236; then exit 1; fi
test "$(wc -l < edge_events)" = "$edge_count"
test "$(power_voice feedback off)" = '{"edgeFeedback":false}'
if sh ./action.sh cue 1234; then exit 1; fi

printf '%s\n' 'chatgpt' 'extra' > action
if power_voice action 2>/dev/null || dispatch 2>/dev/null; then exit 1; fi
test "$(cat last_action)" = skipped_or_failed
test "$(power_voice action chatgpt)" = "$default"
if sh "$root/device/control.sh" install "$scratch" missing-update 2>/dev/null; then exit 1; fi
test -f enabled
printf '1\n' > original_key
printf '0\n' > oem_setting
test "$(power_voice stop)" = '{"state":"stopped","desired":"disabled","guardPid":0,"listenerPid":0,"lastAction":"none"}'
test "$(cat oem_setting)" = 1
test ! -e original_key
test "$(sh "$CONTROL_SH" rearm "$scratch")" = '{"state":"stopped","desired":"disabled","guardPid":0,"listenerPid":0,"lastAction":"none"}'
touch enabled
printf 'failed\n' > state
test "$(sh "$CONTROL_SH" rearm "$scratch")" = '{"state":"failed","desired":"enabled","guardPid":0,"listenerPid":0,"lastAction":"none"}'
rm -f state enabled
mkdir disabled-update
cp listener "$root/device/guard.sh" "$root/device/control.sh" "$root/device/action.sh" disabled-update/
test "$(sh ./disabled-update/control.sh install "$scratch" disabled-update keep-state)" = '{"state":"stopped","desired":"disabled","guardPid":0,"listenerPid":0,"lastAction":"none"}'
test "$(cat oem_setting)" = 1
test ! -e enabled
previous=$(cat commands)
if dispatch; then exit 1; fi
test "$(cat last_action)" = skipped_or_failed
test "$(cat commands)" = "$previous"
printf 'Action CLI, persistence, preview, dispatch gates and OEM setting restore passed.\n'

printf '2147483647\n' > pid
touch ready key
test "$(sh "$root/device/bridge.sh" disconnect "$scratch")" = '{"appBridge":"stopped"}'
test ! -e pid && test ! -e ready && test ! -e key
printf 'A stale app-bridge PID cleared without stopping a different process.\n'
test "$(sh "$root/device/bridge.sh" recover "$scratch")" = '{"appBridge":"skipped"}'
test ! -e pid && test ! -e ready && test ! -e key

mkdir power-voice power-voice-app
printf 'fixture\n' > power-voice-app/key
printf '%s\n' "$CONTROL_SH" > power-voice-app/apk
printf '2147483646\n' > power-voice-app/pid
touch power-voice-app/ready
test "$(sh "$root/device/bridge.sh" recover "$scratch/power-voice-app")" = '{"appBridge":"skipped"}'
touch power-voice/enabled
test "$(sh "$root/device/bridge.sh" recover "$scratch/power-voice-app")" = '{"appBridge":"running"}'
test "$(cat power-voice-app/key)" = fixture
rm -f power-voice/enabled power-voice-app/key power-voice-app/apk power-voice-app/pid power-voice-app/ready power-voice-app/bridge.lock
rmdir power-voice power-voice-app
printf 'Bridge recovery honored a disabled listener and reused a healthy bridge.\n'
