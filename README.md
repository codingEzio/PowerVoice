# PowerVoice

PowerVoice launches ChatGPT Voice from the physical power button. With the
default settings, unlock the phone, hold Power for about a second, and release.
Select **Live** under **ChatGPT → Settings → Voice → Model** to use Live.

[简体中文](README.zh-CN.md) · [繁體中文](README.zh-TW.md)

## Install

ADB must already be authorized on the phone. On macOS or Linux, install
Android platform-tools and Android NDK 29.0.14206865.
Set `ANDROID_SDK_ROOT` for a custom SDK path and `ANDROID_NDK_HOME` for a
different NDK location. Building requires no network once these tools are installed.

```sh
adb devices
./bin/power-voice --serial DEVICE_SERIAL install
./bin/power-voice --serial DEVICE_SERIAL status
```

Installation adds the ChatGPT Quick Settings tile and saves the current ColorOS
power-key wakeup setting. `stop` restores that setting.

## Adjust the hold duration

The default window is **500–2500 ms**. Both ends are inclusive. Voice starts
when Power is released, provided the phone is awake and unlocked and neither
volume key was used in the gesture.

```sh
./bin/power-voice --serial DEVICE_SERIAL hold
./bin/power-voice --serial DEVICE_SERIAL hold 700 2200
./bin/power-voice --serial DEVICE_SERIAL hold reset
```

Use positive whole milliseconds with the minimum at or below the maximum.
Changes are saved on the phone and take effect on the next Power press.

## Compatibility

Tested on **OnePlus Ace 5** (ARM64) running **Android 17 · ColorOS 17.0.0.105**
with the official ChatGPT Android app. The installer checks for the tested
model before making changes.

## Recovery

The phone supervisor restarts its listener after an unexpected exit. Repeated
early failures stop the retries and surface `failed`. Use `start` after resolving
the error. If Android stops the supervisor itself or the phone restarts,
reconnect ADB and run `start`. Use `watch` in a host terminal to do this automatically
when that authorized phone is reachable. `stop` records an intentional disable
so the host watcher leaves it stopped. The device scripts and process state
live under `/data/local/tmp/power-voice`.

### Scheduled recovery on macOS

With Python 3.9 or later, install a per-user LaunchAgent for the previously
installed phone. It checks at login and at **00:00 and 12:00** Mac local time.
launchd combines any checks missed during sleep into one check on wake.
Recovery requires an authorized ADB connection at check time.

```sh
./bin/power-voice agent install --serial DEVICE_SERIAL
./bin/power-voice agent status
./bin/power-voice agent status --live
./bin/power-voice agent check
./bin/power-voice agent remove
```

`status` returns JSON with the scheduled job's `loaded` and `running` flags.
`lastCheck` reports the last launchd check and `lastManualCheck` reports the
last on-demand check. Each includes the timestamp, outcome, and phone state.
A loaded one-shot job is normally idle. Add `--live` for a fresh `phoneNow`
read. `check` runs the same recovery check on demand and prints its receipt.
The agent honors `stop` on the phone and reports terminal failures for manual
recovery. It runs independently of other apps and keeps local settings and the
check receipts in `~/Library/Application Support/PowerVoice`. Run `agent install`
again to update the installed scripts. `agent remove` removes the schedule.

PowerVoice uses authorized ADB shell access and reads the three specified input
keys. Its optional monitor shares a service state through an explicit local
broadcast. [Monitor contract](docs/monitoring.md)

Run `sh tests/check.sh` to check the gesture logic and watchdog restart through a
host fixture. Run `python3 tests/launch_agent_test.py` to check scheduled recovery
with a simulated ADB connection. Verify physical input and a spoken reply on the phone before
relying on a new installation. [GPL-3.0-only](LICENSE)
