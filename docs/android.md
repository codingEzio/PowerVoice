# PowerVoice for Android

```mermaid
flowchart LR
    H["Physical Power and Volume keys"] --> L["Native listener and device action scripts"]
    P["PowerVoice Android app"] --> B["Authenticated Android loopback bridge"]
    B --> C["Device control and saved settings"]
    T["Mac or Linux CLI"] --> C
    C --> L
```

- `native/` and `device/` own the gesture, launch validation, settings and
  supervised listener. They run under the Android shell account.
- `android/app/src/main/java/org/powervoice/android/control/` implements the
  app adapter and loopback service. The app and CLI use the same locked device
  control and configuration. `snapshot` reads listener status, action and hold
  window. The shell starts the app service independently of the listener.
- `android/app/src/main/java/org/powervoice/android/ui/` binds the current state,
  handles permissions, and connects the theme and motion libraries to the app.

## Build

Use `just`, JDK 17, Android SDK Platform 36, Build Tools 35.0.0, and NDK 29.0.14206865.
Set `ANDROID_HOME` or configure the SDK in Android Studio. Set
`ANDROID_NDK_HOME` if the NDK is installed separately.

```sh
just --list
just build
just check
```

The APK is written to `android/app/build/outputs/apk/debug/app-debug.apk`.
It bundles the same ARM64 listener and device scripts as the CLI. Gradle
8.14.3 and Android Gradle Plugin 8.12.0 drive the build. The initial dependency
download requires access to the Gradle distribution and the configured Maven
repositories. With the toolchain and dependencies present, the build can run
offline.
On first use, the wrapper fetches the small Gradle wrapper JAR and checks it
against its pinned SHA-256. The configured Gradle distribution has its own
checksum. Cached builds can use `--offline`. [Gradle checksums](https://gradle.org/release-checksums/)

## Use

Connect the OnePlus Ace 5 (PKG110) over authorized USB ADB.

```sh
just redeploy
```

`just redeploy` builds and installs. `just reinstall` uses the existing debug
APK. Both update the app in place, verify the installed APK, sync bundled
listener files when their contents differ, reconnect the bridge, and print a
device snapshot. The saved action, hold window, and listener enable setting carry
through the update. Supply a serial as the optional argument when selecting
a specific device, for example `just redeploy DEVICE_SERIAL`.

The authorized shell starts the bridge on the phone. The app and bridge
authenticate each connection using a pairing key and random challenges.
The bridge listens on Android loopback only. A fresh installation starts with
the shortcut off. Use **Enable power-button shortcut** in the app to turn it on.
The primary action, optional long-action record, hold window
and listener live at `/data/local/tmp/power-voice`. The bridge lives at
`/data/local/tmp/power-voice-app`. Theme preferences stay in the app's
private data.

The listener and app controls continue after unplugging USB. Run `app-connect`
after a phone reboot, an app update, or when the app reports that its bridge
is disconnected. `app-disconnect` stops the app bridge. Stop the physical
shortcut in the app or with
`power-voice --serial SERIAL stop` to restore the saved ColorOS setting.
Use `power-voice --serial SERIAL install --keep-state` when refreshing the
device files with the current enable setting.

For a source delivery, `just commit "message" path...` commits the named paths.
`just push` pushes `main` to `origin`, with the repository's Git hooks active.

**Edge light** is optional. Enable it in the app and follow the Android
overlay permission prompt. When a held key reaches the minimum duration,
PowerVoice requests a sweep from the key. If a second action is set,
a second pulse marks its threshold. Release dispatches one action based
on elapsed time. Threshold checks are independent of display timing.
With edge feedback enabled, the native listener feeds a small command
relay. It blocks on a pipe while idle. Each threshold invokes Android's
content command inside the same process, so the provider request wakes
the renderer even when ColorOS froze it. The relay uses the paired APK
and the phone's /system/framework/content.jar. On phones without this
command class, a closed pipe falls back to the per-cue provider command.
Reconnecting the app refreshes the relay. No global power exception
or always-on screen is required.

The app warms the shader offscreen when paired. Action launch is
independent of the light. A release retries the same cue token when
the screen was locked at the threshold. Screen state, keyguard and
permission checks run on every new cue. Mounting a window settles its
token. A late volume chord cancels both thresholds. PowerVoice logs
the first frame commit separately from action dispatch.
**Preview edge light** plays the selected style, speed and intensity.
Only animated pulses request a same-resolution display mode near 120 Hz.
Use `python3 tests/frame_report.py FILE` on a `dumpsys gfxinfo
org.powervoice.android framestats` capture taken during a pulse.
Read the preview and overlay separately. Missing presentation timestamps
mean the actual display cadence is unknown.
This preview needs only the installed APK. The CLI's `feedback` command
reads or toggles the cross-app setting.

For physical acceptance, compare the app and CLI snapshots, preview a
selected action, then use a real Power hold and confirm the visible result.
Check a short tap for lock and wake, a Power + Volume chord, and the system
power menu. Restore the chosen action and hold window after the test.

## Develop the theme and motion independently

```mermaid
flowchart LR
    T["Theme library"] --> TP["Theme preview APK"]
    T --> A["PowerVoice app"]
    M["Motion library"] --> MP["Motion preview APK"]
    M --> A
```

| Work | Handoff | Build from the repository root |
| --- | --- | --- |
| Theme and layout | [Theme handoff](../android/theme/HANDOFF.md) | `just theme-preview` |
| Edge light and status motion | [Motion handoff](../android/motion/HANDOFF.md) | `just motion-preview` |

Each directory is a Gradle build that can be copied and worked on separately.
The production app includes the same libraries through Gradle composite builds.
The previews have their own application IDs and can be installed together.
Build with JDK 17 and Android SDK Platform 36. The theme preview uses the
production panel with sample states.
The motion preview uses fixed colors and its own backgrounds, with play and
stop controls. For the theme and motion together, use **Appearance → Preview
edge light** in the production app.
