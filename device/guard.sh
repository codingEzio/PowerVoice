#!/system/bin/sh
# SPDX-License-Identifier: GPL-3.0-only
set -u
cd "$1" || exit 1

worker=
publisher=
retry_timer=
receiver=
if [ -s status_receiver ]; then read -r receiver < status_receiver; fi

publish() {
    [ -n "$receiver" ] || return 0
    am broadcast --receiver-foreground -n "$receiver" \
        -a org.powervoice.STATUS_V1 --es state "$1" >/dev/null 2>&1 || :
}

state() {
    printf '%s\n' "$1" > state.new
    mv -f state.new state
    publish "$1"
}

stop_child() {
    if [ -n "$publisher" ]; then kill "$publisher" 2>/dev/null || :; fi
    if [ -n "$worker" ]; then kill "$worker" 2>/dev/null || :; fi
    if [ -n "$retry_timer" ]; then kill "$retry_timer" 2>/dev/null || :; fi
}

shutdown() {
    stop_child
    if [ -n "$worker" ]; then wait "$worker" 2>/dev/null || :; fi
    rm -f listener_ready listener_pid
    state stopped
    exit 0
}
trap shutdown INT TERM

uptime_seconds() {
    if [ -r /proc/uptime ]; then
        read -r uptime rest < /proc/uptime
        printf '%s\n' "${uptime%%.*}"
    else
        date +%s
    fi
}

heartbeat() {
    for attempt in 1 2 3 4 5 6 7 8 9 10; do
        if [ -f listener_ready ]; then break; fi
        sleep 0.2
    done
    while kill -0 "$worker" 2>/dev/null; do
        if [ -f listener_ready ]; then publish running; fi
        sleep 30
    done
}

failures=0
delay=1
state starting
while :; do
    rm -f listener_ready
    started=$(uptime_seconds)
    ./listener > listener.log 2>&1 &
    worker=$!
    printf '%s\n' "$worker" > listener_pid
    if [ -n "$receiver" ]; then
        heartbeat &
        publisher=$!
    fi

    wait "$worker"
    worker=
    stop_child
    publisher=
    rm -f listener_ready listener_pid
    if [ "$(( $(uptime_seconds) - started ))" -ge 60 ]; then
        failures=0
        delay=1
    fi
    failures=$((failures + 1))
    if [ "$failures" -ge 5 ]; then
        state failed
        exit 1
    fi
    state retrying
    sleep "$delay" &
    retry_timer=$!
    wait "$retry_timer"
    retry_timer=
    delay=$((delay * 2))
done
