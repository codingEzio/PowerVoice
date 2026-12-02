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

PowerVoice uses authorized ADB shell access and reads the three specified input
keys. Its optional monitor shares a service state through an explicit local
broadcast. [Monitor contract](docs/monitoring.md)

Run `sh tests/check.sh` to check the gesture logic and watchdog restart through a
host fixture. Verify physical input and a spoken reply on the phone before
relying on a new installation. [GPL-3.0-only](LICENSE)
