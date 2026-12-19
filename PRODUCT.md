# Navi

Navi puts common Android actions within thumb reach. A person using a large phone with one hand can go back, switch apps or change the volume without reaching for a system bar. The button works over ordinary unlocked apps. It can move to either edge, tuck into a tab or disappear until the user wants it again.

## Interaction

- **Learn locally.** The practice button in setup demonstrates the assigned gestures without navigating away. Android grants accessibility access after the user reviews the disclosure and enables the service.
- **Choose the shortest path.** Tap for Back, double-tap for Android’s overview or hold for the menu. Each gesture can run a different built-in action. A user can tap a menu item or slide to it and lift.
- **Keep app lists independent.** Direct shortcuts share 12 spots with actions. The Apps panel holds a separately ordered list. The optional recent apps list uses the opposite edge and leaves the saved layout alone.
- **Keep control of the device.** Pausing hides the overlay while preserving the service setting. The tile turns the service off. With the optional grant, a second tap can restore access after a tile shutdown. First use and manual revocation still require Android Settings.

## Data and permissions

Navi stores preferences locally and has no internet permission. The [accessibility service](app/src/main/res/xml/service.xml) cannot read window content. Android handles screenshots. Microphone mute is device-wide and may outlast a call. Navi does not record audio.

Direct brightness control needs Modify system settings. The optional recent apps list checks the last 24 hours locally with Usage Access and saves no usage history. The optional [Recents log](documents/Guide.md#recents-log) keeps 100 local events and, with Usage access, checks for a launcher transition after a request. It stores no app names or screen content. On the Android 16 HOT 70, users can opt into automatic retry, a [swipe on a second request](documents/Guide.md#swipe-on-second-request) or an [automatic swipe](documents/Guide.md#swipe-automatically). All three check up to two minutes of local activity and work with recording off. Android 16 service metadata declares gesture capability even when disabled. Only the X6895 runs these swipes. During the automatic wait, a temporary outside-touch signal cancels recovery. Navi does not inspect the touch coordinates or record the outside touch. The Android 13 NOTE 12 does not request gesture capability. One-tap restoration uses a separate, optional ADB grant. The [guide](documents/Guide.md) explains how to use these features and their fallbacks.

## Project references

The [original requirements, version 3](documents/Navi-PRD-v3.docx) describe the initial scope. See the [design guide](DESIGN.md) for today's interface and the [changelog](documents/Navi-Changelog.docx) for how it evolved.
