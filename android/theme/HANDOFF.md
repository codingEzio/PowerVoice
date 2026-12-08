# PowerVoice theme handoff

Own the look of the Android panel. Work in this directory for palette, type,
spacing, shapes, and layout. Use [`preview/`](preview/) for sample states.

| Change | Entry point |
| --- | --- |
| Color roles and button styles | [`appearance.xml`](src/main/res/values/appearance.xml) |
| Type sizes, spacing, and panel composition | [`activity_powervoice.xml`](src/main/res/layout/activity_powervoice.xml) |
| Shapes, ripples, and the app mark | [`drawable/`](src/main/res/drawable/) |
| Theme choices and saved appearance | [`Appearance.java`](src/main/java/org/powervoice/android/theme/Appearance.java) |

The real app and the theme preview mount `PowerVoicePanel` and the same XML.
Keep the existing view IDs and their widget types so both can bind their labels
and state. The app supplies all shortcut behavior. `Appearance.themeFor()`
maps the system or selected mode to the chosen palette. Keep the saved
`appearance` preference keys and existing value IDs when adding a palette.
`pvPulseRim`, `pvPulseGlow`, and `pvPulseOutline` supply colors to the app's
edge light. The motion library receives resolved colors from the host.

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
under Light and Dark for both palettes. Use the switch and error buttons to
check state contrast and a large font or narrow screen to check the layout.

For a model handoff, give it this directory and the project's Gradle wrapper,
or use installed Gradle 8.14.3 from the copied directory. Ask for the build
result and the visual states checked.
