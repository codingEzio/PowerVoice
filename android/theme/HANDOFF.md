# PowerVoice theme handoff

Own the look of the Android panel. Work in this directory for palette, type,
spacing, shapes, and layout. Use [`preview/`](preview/) for sample states.

| Change | Entry point |
| --- | --- |
| Color roles, switches, and button styles | [`appearance.xml`](src/main/res/values/appearance.xml) |
| Single-screen Bento panel composition | [`activity_powervoice.xml`](src/main/res/layout/activity_powervoice.xml) |
| Shapes, pill switches, ripples, and the app mark | [`drawable/`](src/main/res/drawable/) |
| Inline mode/palette controls and saved appearance | [`Appearance.java`](src/main/java/org/powervoice/android/theme/Appearance.java) |

The real app and the theme preview mount `PowerVoicePanel` and the same XML.
`PowerVoicePanel.mount()` configures edge-to-edge system bars and wires the
inline `System / Light / Dark` and `Lime / Blue / Amber` selectors directly on
the single screen without a separate Appearance dialog. Keep the existing view
IDs and their widget types so both hosts can bind their labels and state.
`Appearance.themeFor()` maps the system or selected mode to the chosen palette
using the saved `appearance` preferences (`mode` and `palette`). `pvPulseRim`,
`pvPulseGlow`, and `pvPulseOutline` supply colors to the app's edge light.

## Check a change

Use JDK 17, Gradle 8.14.3, and Android SDK Platform 36. This directory contains
its own Gradle settings, library, and preview. Run `just theme-preview` from
the repository root. The equivalent Gradle command is available directly.

```sh
./android/gradlew -p android/theme :theme-preview:assembleDebug :theme-preview:lintDebug
```

Install `preview/build/outputs/apk/debug/theme-preview-debug.apk` from this directory
as **PowerVoice Theme** on an Android 9 or later test device. The package is
`org.powervoice.android.designpreview.theme`. The preview has its own appearance
storage and needs no bridge, overlay grant, or listener. Compare the same sample
under Light and Dark across Lime, Blue, and Amber. Use the switches, permission
toggle, and error buttons to check state contrast, and check a large font or
narrow screen to verify the Bento layout.
