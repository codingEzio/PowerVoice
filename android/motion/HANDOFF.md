# PowerVoice motion handoff

Own the timing and drawing for the edge light and the status transition. Work
in this directory for curves, shape, contrast geometry, and motion fallback.
Use [`preview/`](preview/) for samples.

| Change | Entry point |
| --- | --- |
| Edge shape, spread, fade, and frame-rate hint | [`EdgeLightView.java`](src/main/java/org/powervoice/android/motion/EdgeLightView.java) |
| Base edge duration | [`edge_light.xml`](src/main/res/values/edge_light.xml) |
| One-time offscreen shader warmup | [`EdgeLightWarmup.java`](src/main/java/org/powervoice/android/motion/EdgeLightWarmup.java) |
| Status text transition | [`StatusTransition.java`](src/main/java/org/powervoice/android/motion/StatusTransition.java) |

The host supplies three resolved `Colors`. It mounts a fresh `EdgeLightView`,
calls `play(completion)` on the main thread, and may call `cancel()`. Run the
completion once on finish, cancel, or detach so the host can remove the view.
`StatusTransition.show()` commits the new text immediately and animates its
presentation. The app owns gesture timing, overlay permission, window policy,
and action launch. A renderer can be replaced behind this view contract.

The edge response lights all four sides and rounded corners sharply on the
first visible frame when a hold is recognized, evolves continuously around the
ring with a layered color-and-luminance glide, and retracts cleanly into the
bezel as it finishes. The base duration is 2.6 seconds and stays independent of
gesture recognition timing.
The renderer follows the system's animation scale.
On API 33+, `EdgeLightView` uses a hardware-accelerated AGSL `RuntimeShader`
that tracks `WindowInsets` rounded corners and clips out the screen interior;
API 28–32 falls back to a multi-stroke `SweepGradient` and `RadialGradient`
renderer with the same pacing. Keep time-based motion with Android's animator
and support the frame rate selected for the display. The static confirmation
remains visible when system animations are disabled.
The host may warm the same shader on a small offscreen surface before a cue.
The warmup creates no overlay window. The preview can play independently.
The Ace 5 measured 120 Hz for the in-app preview and about 60 Hz for its
cross-app overlay in the original acceptance run. Read both surfaces separately
when testing device cadence.

## Check a change

Use JDK 17, Gradle 8.14.3, and Android SDK Platform 36. This directory contains
its own Gradle settings, library, and preview. Run `just motion-preview` from
the repository root. The equivalent Gradle command is available directly.

```sh
./android/gradlew -p android/motion :motion-preview:assembleDebug :motion-preview:lintDebug
```

Install `preview/build/outputs/apk/debug/motion-preview-debug.apk` from this directory
as **PowerVoice Motion** on an Android 9 or later test device. The package is
`org.powervoice.android.designpreview.motion`. It uses fixed sample colors and
its own light and dark backgrounds. Play, stop, replay, and try the status
transition. On a test device, disable system animations to confirm the static
feedback, then restore the prior setting. The preview has no shortcut or overlay
controls.

For a model handoff, give it this directory and the project's Gradle wrapper,
or use installed Gradle 8.14.3 from the copied directory. Ask for the timings
and the playback, cancellation, and accessibility states checked.

For cross-app verification on the Ace 5, `just redeploy` builds the production
app and installs it in place. `just reinstall` uses the current built APK.
