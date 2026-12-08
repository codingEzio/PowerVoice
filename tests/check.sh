#!/bin/sh
# SPDX-License-Identifier: GPL-3.0-only
set -eu

root=$(CDPATH='' cd -- "$(dirname -- "$0")/.." && pwd)
scratch=$(mktemp -d "${TMPDIR:-/tmp}/powervoice-test.XXXXXX")
guard=
cleanup() {
    if [ -n "$guard" ]; then kill "$guard" 2>/dev/null || :; wait "$guard" || :; fi
    for file in "$scratch"/*; do
        if [ -f "$file" ]; then unlink "$file"; fi
    done
    rmdir "$scratch"
}
trap cleanup EXIT

for script in "$root/bin/power-voice" "$root/device/"*.sh; do
    sh -n "$script"
done
${CC:-cc} -std=c17 -Wall -Wextra -Werror -I"$root/native" \
    "$root/native/gesture.c" "$root/tests/gesture_test.c" -o "$scratch/gesture_test"
"$scratch/gesture_test"
printf 'Gesture checks passed.\n'

${CC:-cc} -std=c17 -Wall -Wextra -Werror -I"$root/native" \
    "$root/native/gesture.c" "$root/native/hold_settings.c" \
    "$root/tests/hold_settings_test.c" -o "$scratch/hold_settings_test"
(cd "$scratch" && ./hold_settings_test)
printf 'Hold settings validation, persistence and reset passed.\n'

sh "$root/tests/action_test.sh" "$root" "$scratch"

cat > "$scratch/listener" <<'WORKER'
#!/bin/sh
if [ ! -f attempts ]; then touch attempts; exit 42; fi
touch listener_ready
while :; do sleep 0.2; done
WORKER
cat > "$scratch/am" <<'SINK'
#!/bin/sh
for last do :; done
printf '%s\n' "$last" >> broadcasts
SINK
chmod 700 "$scratch/listener" "$scratch/am"
printf '%s\n' test.monitor/.Receiver > "$scratch/status_receiver"
PATH="$scratch:$PATH" sh "$root/device/guard.sh" "$scratch" &
guard=$!
for pass in 1 2 3 4 5 6 7 8 9 10 11 12 13 14 15 16 17 18 19 20; do
    if [ -f "$scratch/broadcasts" ] && grep -qx running "$scratch/broadcasts"; then break; fi
    sleep 0.2
done
grep -qx retrying "$scratch/broadcasts"
grep -qx running "$scratch/broadcasts"
kill "$guard"
wait "$guard"
guard=
grep -qx stopped "$scratch/broadcasts"
test ! -e "$scratch/listener_pid"
printf 'Watchdog restart, status reports and stop passed.\n'
