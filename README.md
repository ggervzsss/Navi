# Navi

Navi is an offline Kotlin Android app for one-handed navigation. By default, tap its floating button for Back, double-tap for Recent apps, or touch and hold to open the controls menu. In setup, tap any row under **Gestures** to change its action. Each gesture can open the menu or run any built-in control. Release after dragging to attach the button flush to the nearest edge. A slim glass backing joins the animated particle button to the edge and fades away as you pull it inward. Drag all the way to a physical edge to tuck the glass button into a narrow tab. Tap the tab once to restore it, double-tap it to restore it and run the assigned double-tap action, or drag it inward to reposition it. Android reconnects the enabled service after unlock and Navi restores the saved visibility, tucked state, side, and relative height.

## Build and install

Use JDK 17 and the Android SDK with platform 37 and build tools 36.0.0. Set `ANDROID_HOME` to that SDK or add `sdk.dir=/your/android/sdk` to local.properties. The project pins Gradle 9.6.0, Android Gradle Plugin 9.4.1 with built-in Kotlin, Compose compiler plugin 2.2.10 and Compose BOM 2026.09.00. It targets SDK 36 and supports installation from SDK 29.

```sh
./scripts/install-debug     # Navi Debug (app.navi.android.debug)
./scripts/install-release   # Navi (app.navi.android)
```

Each script builds its variant and updates it on the connected device, preserving its data. Each variant has its own preferences and accessibility service switch. If several devices are connected, select one with `ANDROID_SERIAL` from `adb devices -l`, for example `ANDROID_SERIAL=DEVICE_SERIAL ./scripts/install-release`.

Release signing uses a private PKCS12 keystore at `~/.config/navi/release.p12` (alias `navi`) and its password in `~/.config/navi/release.password`. This machine is configured. Keep a secure backup of both files. To build updates on another machine, restore the same files there with owner-only access. A different key cannot update an existing release installation.

## First use

1. Open Navi. Try a gesture on the practice button. This gives local feedback and stays in setup.
2. Tap **Enable in Android Settings**. Read the disclosure. **Cancel** leaves setup available. **Agree and continue** opens Android Accessibility settings.
3. Select **Navi** (release) or **Navi Debug** under downloaded or installed services. Enable it and confirm Android’s prompt. Device vendors may use different labels.
4. Return to Navi and check for **On**, which means the floating button is visible. If the service is connected but the button has no visible window, setup shows **Button unavailable**. The floating button starts on the lower right. Drag it to either edge. A flick carries it to the edge you throw it toward. A moment after you let go, the button dims so it recedes over other apps and its particles slow to a gentle drift. The drift redraws about six times a second and stops while the button is tucked or hidden, in Battery Saver, and with Reduce motion. Touching it wakes it. Use **Hide button** in setup to pause and **Show button** to resume. The Android service switch revokes access entirely. Turn on **Reduce motion** in setup for a still particle field, immediate docking and menus that appear without animation. Navi also follows Android’s disabled animator setting.

### Quick Settings and recovery

Tap **Add to Quick Settings** in setup and confirm the Android prompt. If the phone doesn’t offer a prompt, open Quick Settings, tap **Edit** and add **Navi**. The debug app has a separate **Navi Debug** tile.

- **On** means the button or tucked tab is visible. Tap the tile to pause it. **Paused** stays hidden across restarts until you tap again. Both the tile and setup save the same choice. Pausing removes the overlay and keeps accessibility access enabled.
- An **exclamation mark** on the tile means the button needs attention. **Disconnected** means Android still lists Navi as enabled, but the service isn’t connected. Tap the tile to give Android a chance to reconnect. If it stays disconnected, use **Open Accessibility settings** in setup and switch Navi off, wait a few seconds and switch it back on. **Button unavailable** means the service is connected and Navi can retry creating its window.
- **Not enabled** opens setup so you can review the disclosure and enable access. After an explicit Force Stop, open Navi from the launcher and check access.

While disconnected, setup can show the last exit time and reason Android recorded for Navi on Android 11 and later. That record may describe a previous session. Navi keeps this information on the phone. Android controls when the accessibility service binds and may delay a restart even after a tile tap.

### Optional one-tap recovery

On a personal installation, you can give Navi the broad `WRITE_SECURE_SETTINGS` permission through ADB. This grant allows changes to protected Android settings, so grant it only to a build you trust. Navi uses it only after you tap its Quick Settings tile to recover an already enabled service. You still need to accept the disclosure and enable Navi yourself. Without this grant the tile keeps its normal pause, resume and manual recovery behavior.

With the phone connected, set `SERIAL` to its current serial from `adb devices -l`. Use `app.navi.android.debug` in place of `app.navi.android` for Navi Debug. Each app needs its own grant.

```sh
adb -s "$SERIAL" shell pm grant app.navi.android android.permission.WRITE_SECURE_SETTINGS
```

Reopen setup and look for **One-tap recovery** under **Accessibility**. If the tile shows an exclamation mark, unlock the phone and tap it once. Navi first tries to restore the button. If needed, it briefly removes its own entry from the enabled accessibility services, reads the list again and puts its entry back. It checks that the button stays visible and Android reports Back as available. It tries up to three cycles. If recovery fails, setup opens with instructions. If the process stops or the grant is revoked during the brief interval when the service is off, you may need to enable Navi again manually.

To return to manual recovery, revoke the grant while no recovery is running.

```sh
adb -s "$SERIAL" shell pm revoke app.navi.android android.permission.WRITE_SECURE_SETTINGS
```

### Infinix X6895 on Android 16

This phone’s Recents cleaner can kill Navi when you swipe away its card and delay the accessibility service restart. When the floating button is visible, use **Close setup** in Navi to remove setup from Recents and continue using the button in other apps.

If the service stays enabled but the button is missing after a swipe, turn off **Use Navi** in Accessibility settings. In Navi’s **App info**, choose **Force stop**, reopen Navi, then enable **Use Navi** again. This sequence restored the button on the X6895 with its original battery settings.

## Controls and chosen apps

With the default touch-and-hold assignment, hold the floating button on either edge, slide to highlight an icon, then lift to select it. Lift over empty space after sliding to cancel. You can also lift without moving and tap an icon. Volume, Brightness and Apps open a panel near the bottom center. **All controls** reopens the fan. Rest your finger on Media volume or Brightness for about half a second and the slide becomes a slider: move up or down to set the level, then lift. Slide well to the side to go back to choosing a control. Gesture assignments can still run a hidden action directly.

In setup, **Customize menu** opens one page for the whole menu. Tick the actions you want under **Actions** and the board above follows at once. On the board, drag an action to a nearby spot, or tap the action and then its destination. Occupied spots swap. **Save** applies the choices and the arrangement together, **Cancel** or Android Back discards both, and **Reset positions** followed by **Save** restores the automatic arc. Keep at least one action or app shortcut in the menu. In the menu and on the board, a fine trace joins the button to every control. The trace to the control you are aiming at brightens, and that control turns silver. Positions mirror when the button changes edges and adjust near corners. Hidden actions keep their saved positions while space is available.

To launch an app in one step from the open menu, go to **Customize menu → App shortcuts**. Search for an installed app and tap its icon. Go back to the board, position the shortcut like any other action, then tap **Save**. Tap its icon in the floating menu, or slide to it and release. The menu has 12 spots. If it’s full, uncheck an action or remove a shortcut first. To remove an app, open **App shortcuts**, tap its remove button, go back and save. The **Apps** panel has its own list. Adding an app to either place leaves the other list unchanged.

For the optional **Show recent apps** list, open **Menu** in setup and turn on **Show recent apps**. Choose **Open usage access**, allow **Navi** (or **Navi Debug**) in Android Settings and return to setup. Open the fan to see up to five recently used apps along the opposite edge, newest first. Tap a row or slide from the button and release on a row. This list uses no menu spots and leaves the Apps panel, saved shortcuts and double-tap action unchanged.

Navi checks the last 24 hours of app activity locally when opening the menu. It skips the current app, Navi, the home launcher and unavailable apps. The list can be shorter on small screens. Without access, eligible apps or enough space, only the controls appear. Navi doesn’t save usage history. Turning off **Show recent apps** stops the lookups. You can also revoke **Usage access** in Android Settings.

- **Microphone** is off by default. In **Customize menu → Actions**, check **Microphone** and tap **Save**. During a call, tap the mic in the floating menu or slide to it and lift. A crossed-out mic and a small red light on the collapsed button mean Android reports the device microphone muted. Tap the crossed-out mic to unmute. Navi leaves incoming audio and volume alone.
- This mute affects **all apps** and may remain on after the call. Unmute before hiding the control. The calling app’s own mute, Android’s microphone privacy switch and headset controls can work independently. If Android declines the change or the other person can still hear you, use the call’s own mute button. Navi uses its existing audio settings permission and never captures audio.
- **Media volume** shows the current media stream level on a slider. Drag or tap along it to set the level, or tap **−** and **+** to move one step at a time. A step button dims at the end of the range. A device with a fixed volume says so.
- **Brightness** shows the display level on a slider with **−** and **+** buttons that each move it a tenth of the range. Direct adjustment requires the optional **Modify system settings** grant. Choose **Allow direct control** to visit the system permission page, then reopen the menu. The **Adaptive brightness** switch turns Android’s automatic brightness on or off. While it is on, the slider and steps set the level Android adapts from. **Display settings** opens Android’s page.
- **Apps** shows the apps you chose as a grid of their icons. Tap an icon to launch the app. In setup, **Choose apps** lists every launchable app by icon. Tap icons to add or remove them, search by name, and move chosen apps up or down to set their order. **Choose apps** at the bottom of the panel opens the same page. An unavailable app stays removable there.
- **Screenshot** asks Android to capture the current screen. Navi briefly hides its overlay. Android handles the image, save location, and any restrictions on protected screens.
- **Recent apps** opens Android’s overview. **Back** navigates in the underlying app. **Home** returns to the Home screen.
- **Notifications** pulls down Android’s notification shade. **Control center** opens Quick Settings.
- **Power** opens Android’s system power menu. Choose Power off or Restart there when the device offers it.
- **Lock screen** uses Android’s accessibility lock action to turn off the display and lock the device.
- Tap the floating button or the space outside the icons to dismiss the fan. The panel’s Close control and Android Back both dismiss it. With TalkBack, the button exposes the assigned action names and Tuck to edge. Activate the tucked button to restore it.

## Phone review

Start with the default gesture assignments. Run the following checks with gesture navigation and three-button navigation. Record phone brand, OS version, navigation mode and any failures.

- Open two levels of Android Settings. Tap Navi once and wait. Exactly one level should close. Double-tap it from a nested page, including taps with a little finger drift, a pair about a quarter second apart, and a pair starting on the tucked tab. Recent apps should open once, on the second touch. A quick tap that rolls a few millimeters should still count as a tap. Return to Settings and verify the original nested page is still open.
- With Usage access denied, cancel **Show recent apps** and check that the fan still works. Allow access, reopen setup and check that the switch is on. Visit two launchable apps, open the fan and confirm that the previous app appears first and the current app is absent. Test both tapping and sliding to launch. Move the button to the other edge and check that the list mirrors. Turn the list off and confirm the original controls still work.
- Check that Microphone is absent until selected. Save it, reopen setup and verify its position. In a test call with a willing partner, start with both parties audible. Mute from Navi over another app. Confirm the partner hears silence and you still hear them. Check the red light, reopen the fan and slide to the crossed-out mic to unmute. Confirm two-way audio returns and the light clears. Verify the call stays connected and restore the original menu.
- Assign each gesture a different action, reopen setup and verify the selections. Check the practice button and the live overlay, then restore the defaults.
- Hold Navi, slide to each control, and release. The controls should spring out of the button and fold back into it. Check the selected panel or saved screenshot. Hold, rest on Media volume until the slider appears, slide up and down, and lift. The volume should follow and no panel should open. Repeat on Brightness with manual brightness and direct control allowed. Hold again, lift in place, then tap the floating button to close the fan. Repeat with Android Back. The underlying page should stay in place. Touches outside the collapsed button should operate the underlying app.
- Drag slowly toward the opposite edge. Pause in the middle for one second with your finger still down. The button should stay under your finger throughout the pause. Continue dragging and release near the other edge. The button should snap there only after release. From the middle of the screen, flick it toward the far edge and toward the near edge. It should continue in the direction of the throw without bouncing. Rotate and return to portrait to confirm it stays inside the display at the saved relative height. A drag or interrupted touch should never issue navigation.
- On a high-refresh phone, run `adb shell dumpsys display | grep mActiveSfDisplayMode` while holding or dragging the button over an app that permits the fastest mode. It should report the display’s peak rate, and the normal rate about a second after release. After several drags, leave the button idle and run `adb shell dumpsys gfxinfo app.navi.android.debug reset`, wait ten seconds, then check `Total frames rendered` in `adb shell dumpsys gfxinfo app.navi.android.debug`. At rest the button redraws its drift about six times a second, so expect a small, steady count. It should read zero while the button is tucked or hidden, with Reduce motion or Android animations off, and in Battery Saver.
- Close setup, then open Navi from the launcher. The splash lens should stay the same size and place as setup takes over, the dashes should spiral outward across the icon’s field, and the lens should land on the header logo. With Reduce motion on, the scene should appear still and fade. Opening **Choose apps** from the Apps panel should skip the intro.
- Add the tile with accessibility off. A tap should open setup and leave access off. Enable the service and tap the tile over Settings. Confirm the button disappears and setup reads **Paused** after reopening. Tap again to restore it. Check a disconnected service separately by interrupting the debug process with its switch still enabled. Tap the tile and verify the button returns or setup shows recovery steps. Verify Back over Settings after reconnecting.
- With the optional grant on Navi Debug, interrupt its process while the button is visible over a nested Settings page. Tap the recovery tile once. Verify that the same page regains focus, the button returns, the list of enabled services is preserved and a tap navigates Back. Repeat without the grant to check the manual fallback. With Navi disabled in Accessibility, tapping the tile must leave access off even with the grant.
- With the button showing, swipe Navi’s card away in Recents. Open a nested Android Settings page without reopening Navi. Long-press the floating button, dismiss the menu, then tap the button to go back one page. Reopen setup and verify that its status matches the button.
- Lock and unlock the device. The active button should return in the saved position only after unlock. Repeat after a normal reboot without opening setup. Repeat with the button paused and with access disabled. In both cases it should stay hidden.
- With TalkBack, focus the button and use the assigned actions and Tuck to edge. Activate the tucked button to restore it. Check menu reading order and focus return after closing. Enlarge system text and confirm setup remains scrollable and actions remain reachable.
- Treat Force Stop separately. Verify manual recovery. Repeat release checks on a second physical Android brand.

## Automated checks

The unit tests exercise gesture deadlines and cancellation, edge placement, preference serialization and system action outcomes. Run the Compose disclosure test on a fresh test device with Navi disabled. The additional system-menu test uses platform UI automation with accessibility services left active. Use a disposable emulator for these checks. The TalkBack check requires TalkBack to be installed. On Android 13 or later, allow its notifications first with `adb -s EMULATOR_SERIAL shell pm grant com.google.android.marvin.talkback android.permission.POST_NOTIFICATIONS`. Otherwise its permission prompt covers the menu.

```sh
./gradlew :app:assembleDebug :app:assembleDebugAndroidTest :app:testDebugUnitTest :app:lintDebug
adb -s EMULATOR_SERIAL install -r app/build/outputs/apk/debug/app-debug.apk
adb -s EMULATOR_SERIAL install -r -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb -s EMULATOR_SERIAL shell am instrument -w -e class dev.navi.SetupTest app.navi.android.debug.test/androidx.test.runner.AndroidJUnitRunner
adb -s EMULATOR_SERIAL shell am instrument -w -e naviEmulator true -e naviTalkBack true -e class dev.navi.ControlsDeviceTest app.navi.android.debug.test/androidx.test.runner.AndroidJUnitRunner
```

## Implementation and distribution

One Kotlin app contains the Compose Material 3 setup screen, its StateFlow ViewModel, a Preferences DataStore, and a system-bound accessibility service. The service owns a small native View overlay and subscribes to no accessibility events. Single-tap confirmation, hold and drag share one gesture interpreter. Settings remain on the device. The app requests no Internet, screen capture, window-content access, or general overlay permission.

The scripts install APKs directly on your device. A Play submission requires a separate accessibility declaration and review. Navi is configured as a general navigation utility. [Google Play accessibility service requirements](https://support.google.com/googleplay/android-developer/answer/10964491)

## Verified debug build

Version 0.2.0 was installed on an Infinix X670 running Android 13. Back, Recent apps and closing the controls menu passed with both gesture navigation and three-button navigation. The service returned after a normal reboot and first unlock without opening setup. Device tests covered TalkBack focus return, media-only volume changes, favorite ordering and launch, a removed favorite, direct brightness and permission denial, adaptive brightness, and Hide/Show. The phone’s settings and saved Navi preferences were restored after testing.

Ten unit tests passed. The Compose disclosure test passed on an Android 16 emulator. On the Infinix, both instrumented controls tests passed in the final run. Android lint reported zero errors and seven warnings. Testing on a second physical Android brand remains a pre-release check.
