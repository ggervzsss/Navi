# Navi 1.9.3

Navi is an offline Android app for one-handed navigation. Tap the floating button to go back, double-tap for Recent apps or hold for controls. Change each gesture in setup. Drag the button to either edge or tuck it away until you need it.

[Using Navi](documents/Guide.md) · [Release history](documents/Navi-Changelog.docx) · [Verification](verification/ACCEPTANCE.md) · [Product](PRODUCT.md) · [Design](DESIGN.md)

## Version history

**1.9.3 (22)** adds [Swipe automatically](documents/Guide.md#swipe-automatically) on the Android 16 HOT 70. Navi can try one swipe after about two seconds if the same app stays in front. The option starts off. Upgrading preserves your existing recovery choice.

The animated splash marks **1.0.0**, when Navi entered regular personal use. The table dates are from December 2026. Version links open the checks for that milestone. All recorded times use Manila time (UTC+08:00).

The original APKs from the first handoff through the initial recent apps review identified themselves as 0.2.0 (code 2). The version sequence was assigned retrospectively to the source. The [signed 1.7.0 update](verification/1.7.0.md#signed-170-update) carries code 17 and preserved both phone installations.

| Version | Code | Date | What changed |
| --- | ---: | --- | --- |
| [1.9.3](verification/1.9.3.md) | 22 | 19 Dec | Add an optional automatic swipe after a missed Recents request on the HOT 70. |
| [1.9.2](verification/1.9.2.md) | 21 | 19 Dec | Offer a bottom-edge swipe on a deliberate second Recents request on the HOT 70. |
| [1.9.1](verification/1.9.1.md) | 20 | 19 Dec | Guard against missed Recents openings on the HOT 70 and keep rapid checks separate. |
| [1.9.0](verification/1.9.0.md) | 19 | 19 Dec | Handle Recents during focus changes and add an optional local diagnostic log. |
| [1.8.0](verification/1.8.0.md) | 18 | 19 Dec | Turn accessibility and the floating button off and back on from the tile. |
| [1.7.0](verification/1.7.0.md) | 17 | 19 Dec | Switch to a recent app from the opposite edge without using a menu spot. |
| [1.6.0](verification/1.6.0.md) | 16 | 17 Dec | Add an optional device-wide microphone toggle with a mute indicator. |
| [1.5.0](verification/1.5.0.md) | 15 | 16 Dec | Launch apps directly from the fan without changing the Apps panel. |
| [1.4.0](verification/1.4.0.md) | 14 | 16 Dec | Choose a persistent light or dark theme for the Liquid Glass interface. |
| [1.3.1](verification/1.3.1.md) | 13 | 16 Dec | Restore an enabled service from the tile with an optional grant. |
| [1.3.0](verification/1.3.0.md) | 12 | 16 Dec | Pause the button from Quick Settings and check service status. |
| [1.2.0](verification/1.2.0.md) | 11 | 9 Dec | Open Home, notifications and Quick Settings. Search and reorder chosen apps. |
| [1.1.1](verification/1.1.1.md) | 10 | 7 Dec | Save action selection and placement together. Hold to adjust a slider. |
| [1.1.0](verification/1.1.0.md) | 9 | 7 Dec | Assign gestures and arrange visible controls independently. |
| [1.0.0](verification/1.0.0.md) | 8 | 7 Dec | The animated splash marked the start of regular use. |
| [0.4.2](verification/0.4.2.md) | 7 | 7 Dec | Faster gestures and a single idle redraw loop reduce work after dragging. |
| [0.4.1](verification/0.4.1.md) | 6 | 7 Dec | Double taps tolerate finger drift and setup reports window visibility. |
| [0.4.0](verification/0.4.0.md) | 5 | 6 Dec | Slide to select a control or take a screenshot without the overlay. |
| [0.3.0](verification/0.3.0.md) | 4 | 6 Dec | Dock the glass button at either edge or tuck it into a tab. |
| [0.2.1](verification/0.2.1.md) | 3 | 6 Dec | Pausing a drag keeps the button under the finger. |
| [0.2.0](verification/0.2.0.md) | 2 | 6 Dec | Volume, brightness and ordered favorites joined the navigation controls. |
| [0.1.0](verification/0.1.0.md) | Unknown | 6 Dec | The prototype introduced Back, Recent apps, hold and edge snapping before the first commit. |

## Build and install

Use JDK 17 and the Android SDK with platform 37 and build tools 36.0.0. Set `ANDROID_HOME` to that SDK or add `sdk.dir=/your/android/sdk` to local.properties. The project pins Gradle 9.6.0, Android Gradle Plugin 9.4.1 with built-in Kotlin, Compose compiler plugin 2.2.10 and Compose BOM 2026.09.00. It targets SDK 36 and supports installation from SDK 29.

```sh
./scripts/install-debug     # Navi Debug (app.navi.android.debug)
./scripts/install-release   # Navi (app.navi.android)
```

Each script builds its variant and updates it on the connected device, preserving its data. Each variant has its own preferences and accessibility service switch. If several devices are connected, select one with `ANDROID_SERIAL` from `adb devices -l`, for example `ANDROID_SERIAL=DEVICE_SERIAL ./scripts/install-release`.

Release signing uses a private PKCS12 keystore at `~/.config/navi/release.p12` (alias `navi`) and its password in `~/.config/navi/release.password`. Keep a secure backup of both files. To build updates on another machine, restore the same files there with owner-only access. A different key cannot update an existing release installation.

## Setup and controls

Open Navi and try the practice button. Choose **Enable in Android Settings**, review the disclosure and enable the matching service. Return to Navi and check for **On**.

- [First use and Quick Settings](documents/Guide.md#first-use) covers hiding, pausing and restoring the button.
- [Recovery](documents/Guide.md#quick-settings-and-recovery) explains the optional ADB grant, manual recovery and Infinix behavior.
- [Menu and shortcuts](documents/Guide.md#customize-the-menu) explains the 12 menu spots and the separate Apps panel.
- [Device controls](documents/Guide.md#device-controls) covers microphone mute, volume, brightness, screenshots and system actions.

## Verification

Run the [build and smoke checks](verification/ACCEPTANCE.md) from the project root. See [phone review](verification/ACCEPTANCE.md#phone-review) and [automated checks](verification/ACCEPTANCE.md#automated-checks) for the full procedures.

## Code map

- [Setup](app/src/main/java/dev/navi/setup) contains the Compose screens, menu editor and practice controls.
- [SettingsRepository](app/src/main/java/dev/navi/preferences/SettingsRepository.kt) saves preferences on the device.
- [Overlay](app/src/main/java/dev/navi/overlay) owns the accessibility service, floating views, gestures and placement.
- [Actions](app/src/main/java/dev/navi/actions) handles navigation, app launches, recent apps and device controls.
- [Quick Settings](app/src/main/java/dev/navi/NaviTileService.kt) tracks the accessibility switch and offers [service recovery](app/src/main/java/dev/navi/ServiceRecovery.kt).

## Implementation and distribution

One Kotlin app contains the Compose Material 3 setup screen, its StateFlow ViewModel, a Preferences DataStore, and a system-bound accessibility service. The service owns a small native View overlay and subscribes to no accessibility events. Single-tap confirmation, hold and drag share one gesture interpreter. Settings remain on the device. The app requests no Internet, screen capture, window-content access, or general overlay permission.

The scripts install APKs directly on your device. A Play submission requires a separate accessibility declaration and review. Navi is configured as a general navigation utility. [Google Play accessibility service requirements](https://support.google.com/googleplay/android-developer/answer/10964491)
