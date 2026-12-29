# PowerVoice

PowerVoice lets you choose what a physical Power hold does on a OnePlus Ace 5.
It opens ChatGPT Voice by default. Unlock the phone, hold Power for about half
a second, and release. Select **Live** under **ChatGPT → Settings → Voice → Model**
to use Live.

[简体中文](README.zh-CN.md) · [繁體中文](README.zh-TW.md)

## Android app

Connect the OnePlus Ace 5 over authorized USB ADB and run `just redeploy` to
build and install PowerVoice. `just reinstall` uses the APK you already built.
Open PowerVoice to enable the power-button shortcut, choose or preview an
action, and adjust the hold duration. Appearance offers
system, light and dark modes with Lime, Blue and Amber palettes.
Turn on **Edge light** to see the screen edges light up once the held
key reaches the minimum duration.
Android asks permission to show it over your current app.

Swipe the shortcut row to select a saved action. Selecting never
launches it. The row includes installed study apps and up to four recent
apps. **Add a longer hold** optionally assigns a second action. Release
before the second pulse for the main action or from the second pulse
through the maximum for the second action. Only one action runs.
The CLI supports `long`, `long 850 gemini` and
`long off` after the serial option. A new installation has one action.

Tap Aurora, Orbit or Prism to preview the edge. The three speeds run
for 0.92, 1.42 or 1.98 seconds. Set intensity separately. The 120 Hz
preference requests a supported mode during motion only. The system
can select a lower rate. These preferences also apply over other apps.

Choose 100, 130, 170 or 220 ms in the hold editor, or enter an exact
value. Short intervals can also recognize a normal tap. Preview light
plays a sweep (1.42 seconds by default) without launching an action. Turning system
animations off gives a brief static signal instead.

The app and CLI use the same on-device settings and listener. The listener
keeps running when you close the app. [Build and architecture](docs/android.md)
The theme and motion each have an independent Android preview. [Design handoffs](docs/android.md#develop-the-theme-and-motion-independently)

## Command-line tools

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
power-key wakeup setting. PowerVoice turns off the ColorOS power-key assistant
while armed. `stop` restores the saved setting. Android still receives the
physical key events, including taps and Power + Volume combinations.

## Choose an action

```sh
./bin/power-voice --serial DEVICE_SERIAL action
./bin/power-voice --serial DEVICE_SERIAL action chatgpt
./bin/power-voice --serial DEVICE_SERIAL action gemini
./bin/power-voice --serial DEVICE_SERIAL action google-voice
./bin/power-voice --serial DEVICE_SERIAL action camera
./bin/power-voice --serial DEVICE_SERIAL action media-toggle
./bin/power-voice --serial DEVICE_SERIAL action system-assistant
./bin/power-voice --serial DEVICE_SERIAL action app com.android.settings
./bin/power-voice --serial DEVICE_SERIAL action activity PACKAGE/.EXPORTED_ACTIVITY
./bin/power-voice --serial DEVICE_SERIAL action wifi-settings
./bin/power-voice --serial DEVICE_SERIAL preview
```

`system-assistant` opens the ColorOS assistant without changing Android's default
assistant. Choose one main action. It stays saved on the phone and takes
effect without restarting the listener. For an app feature, use an activity
the app exposes for external launch. Private screens and launcher shortcuts
are not supported. The Wi-Fi preset opens settings and does not change Wi-Fi.
`preview` calls the same dispatcher without pressing Power. It does not test
the key or prove that an assistant can answer.

## Adjust the hold duration

The default window is **280–2500 ms**, inclusive. Releasing Power runs the
selected action while the phone is awake and unlocked. A volume-key
combination cancels the shortcut.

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
installed phone.

At login and every two minutes while the Mac is awake, the agent reads
the local ADB device list. A new authorized connection is checked on the
first probe. Healthy connections are checked again on the first probe
after 15 minutes. No phone command runs while disconnected. The agent
restores an enabled listener and a previously paired control service. It
respects explicit stop and app-disconnect.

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
