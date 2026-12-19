# Verifying Navi

Use the [build prerequisites](../README.md#build-and-install) and [setup guide](../documents/Guide.md). For a documentation-only edit, check the changed instructions, paths and links. Exercise changed procedures where feasible.

## Build and select the device

1. Define the starting state, action and expected result. Choose a failure or boundary case and a neighboring feature that could regress.
2. From the project root, run the following checks on the exact revision. Resolve build failures and investigate new lint findings.

```sh
./gradlew :app:assembleDebug :app:assembleDebugAndroidTest :app:testDebugUnitTest :app:lintDebug
adb devices -l
```

3. Prefer an authorized physical device. Check the connection if none appears. Ask which phone to use if the target is unclear. If no phone is reachable, run available checks on an emulator and flag pending physical tests.
4. Set `SERIAL` to the selected serial. Record the model, Android version, navigation mode and relevant starting state. Confirm authorization before rebooting, clearing data, changing TalkBack or altering system settings on a personal phone. Check that you can restore affected state before starting.

```sh
adb -s "$SERIAL" install -r app/build/outputs/apk/debug/app-debug.apk
adb -s "$SERIAL" shell am start -W -n app.navi.android.debug/dev.navi.setup.SetupActivity
```

## Smoke check

Start at the normal entry point. Check that setup reports the actual service state. With the service enabled, open the fan over a nested Android Settings page. Press Android Back. The fan should close and the same page should remain open. Tap Navi with the default assignment and verify that exactly one level closes.

Exercise the feature, its failure case and the neighboring flow. Use Compose for setup, UI automation for labeled controls and ADB input for timing, holds and drags. Reopen saved preferences, rotate for placement changes and check both grant and denial for permissions. Run the applicable checks below and the affected automated tests.

## Phone review

Start with the default gesture assignments. Run the following checks with gesture navigation and three-button navigation. Record phone brand, OS version, navigation mode and any failures.

- Open two levels of Android Settings. Tap Navi once and wait. Exactly one level should close. Double-tap it from a nested page, including taps with a little finger drift, a pair about a quarter second apart, and a pair starting on the tucked tab. Recent apps should open once, on the second touch. A quick tap that rolls a few millimeters should still count as a tap. Return to Settings and verify the original nested page is still open.
- Turn on [Recents logging](../documents/Guide.md#recents-log) with an empty log. From two other apps, trigger Recent apps by gesture, menu tap and slide. Check Overview and Back independently of the log. Compare each source, Android reply and transition hint with what actually appeared. Dismiss a menu without selecting anything and check there is no request. Mark a miss, reopen setup and inspect the log. With Usage access denied, the log should still show Android’s reply. Check that stopping prevents further entries and clearing cancels pending observations. Restore the initial assignments and logging state. Keep existing user logs and clipboard contents intact.
- On the Android 16 HOT 70 with the stock launcher, check that **Retry missed requests** starts off and requires Usage access. With it on, alternate between two test apps via Recents, then toggle out of Recents. Check that successful requests do not trigger another toggle after a second. Repeat with logging off. For rapid requests, verify each accepted row gets its own observation and an earlier check cannot claim a later launcher resume. Test cancellation on new input and restore user settings. Pause logging during bulk tests to avoid evicting existing entries.
- On a HOT 70 in portrait gesture mode, enable **Swipe on second request** in the Recents log. Verify that automatic retry switches off and the choice survives reopening. Confirm ordinary openings and deliberate switches still use normal commands. In a disposable debug copy, simulate acceptance without sending the first command. Wait two seconds, repeat within six seconds and check the launcher settles on Recents. Verify Back returns to the starting app. Change apps between attempts and check that no swipe fires. Never ship the simulated acceptance path. Confirm the swipe option is absent on other models.
- For **Swipe automatically**, use a disposable debug copy on the HOT 70 to simulate an accepted command with no transition. Send one request. Check the original app at one second, then verify a single opening and return with Back. Repeat while touching an inert area of Display settings, opening the fan or switching apps during the wait. Confirm that each cancels the swipe. Check normal switching with the unmodified build and preserve the original recovery choice.
- With Usage access denied, cancel **Show recent apps** and check that the fan still works. Allow access, reopen setup and check that the switch is on. Visit two launchable apps, open the fan and confirm that the previous app appears first and the current app is absent. Test both tapping and sliding to launch. Move the button to the other edge and check that the list mirrors. Turn the list off and confirm the original controls still work.
- Check that Microphone is absent until selected. Save it, reopen setup and verify its position. In a test call with a willing partner, start with both parties audible. Mute from Navi over another app. Confirm the partner hears silence and you still hear them. Check the red light, reopen the fan and slide to the crossed-out mic to unmute. Confirm two-way audio returns and the light clears. Verify the call stays connected and restore the original menu.
- Assign each gesture a different action, reopen setup and verify the selections. Check the practice button and the live overlay, then restore the defaults.
- Hold Navi, slide to each control, and release. The controls should spring out of the button and fold back into it. Check the selected panel or saved screenshot. Hold, rest on Media volume until the slider appears, slide up and down, and lift. The volume should follow and no panel should open. Repeat on Brightness with manual brightness and direct control allowed. Hold again, lift in place, then tap the floating button to close the fan. Repeat with Android Back. The underlying page should stay in place. Touches outside the collapsed button should operate the underlying app.
- Drag slowly toward the opposite edge. Pause in the middle for one second with your finger still down. The button should stay under your finger throughout the pause. Continue dragging and release near the other edge. The button should snap there only after release. From the middle of the screen, flick it toward the far edge and toward the near edge. It should continue in the direction of the throw without bouncing. Rotate and return to portrait to confirm it stays inside the display at the saved relative height. A drag or interrupted touch should never issue navigation.
- On a high-refresh phone, run `adb -s "$SERIAL" shell dumpsys display | grep mActiveSfDisplayMode` while holding or dragging the button over an app that permits the fastest mode. It should report the display’s peak rate, and the normal rate about a second after release. After several drags, leave the button idle and run `adb -s "$SERIAL" shell dumpsys gfxinfo app.navi.android.debug reset`, wait ten seconds, then check `Total frames rendered` in `adb -s "$SERIAL" shell dumpsys gfxinfo app.navi.android.debug`. At rest the button redraws its drift about six times a second, so expect a small, steady count. It should read zero while the button is tucked or hidden, with Reduce motion or Android animations off, and in Battery Saver.
- Close setup, then open Navi from the launcher. The splash lens should stay the same size and place as setup takes over, the dashes should spiral outward across the icon’s field, and the lens should land on the header logo. With Reduce motion on, the scene should appear still and fade. Opening **Choose apps** from the Apps panel should skip the intro.
- With access off, tap the tile before first use and after manually disabling Navi. Both should open setup without granting access. Enable Navi normally. Use **Hide button** and **Show button** in setup. The tile should stay active during this pause.
- Tap the active tile over a nested Settings page. Check that Android removes Navi from its enabled services, other services remain enabled, the tile goes inactive and the overlay disappears. Without the grant, a second tap should open setup. With the grant, verify that the second tap restores Navi, shows the themed reconnect panel, returns to the original page and restores Back. Repeat after closing the app while off. Check the static panel with Reduce motion. An enabled but disconnected service should switch off with the grant.
- With the button showing, swipe Navi’s card away in Recents. Open a nested Android Settings page without reopening Navi. Long-press the floating button, dismiss the menu, then tap the button to go back one page. Reopen setup and verify that its status matches the button.
- Lock and unlock the device. The active button should return in the saved position only after unlock. Repeat after a normal reboot without opening setup. Repeat with the button paused and with access disabled. In both cases it should stay hidden.
- With TalkBack, focus the button and use the assigned actions and Tuck to edge. Activate the tucked button to restore it. Check menu reading order and focus return after closing. Enlarge system text and confirm setup remains scrollable and actions remain reachable.
- Treat Force Stop separately. Verify manual recovery. Repeat release checks on a second physical Android brand.

## Automated checks

The unit tests exercise gesture deadlines and cancellation, edge placement, preference serialization and system action outcomes. Use a disposable emulator with Navi disabled for the full suite. These tests can change accessibility services, brightness, permissions and microphone state. Set `SERIAL` to the emulator serial from `adb devices -l` for this section. The TalkBack check requires TalkBack to be installed. On Android 13 or later, allow its notifications first with `adb -s "$SERIAL" shell pm grant com.google.android.marvin.talkback android.permission.POST_NOTIFICATIONS`. Otherwise its permission prompt covers the menu.

```sh
adb -s "$SERIAL" install -r app/build/outputs/apk/debug/app-debug.apk
adb -s "$SERIAL" install -r -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb -s "$SERIAL" shell am instrument -w -e class dev.navi.SetupTest app.navi.android.debug.test/androidx.test.runner.AndroidJUnitRunner
adb -s "$SERIAL" shell am instrument -w -e class dev.navi.ParticleGlassTest app.navi.android.debug.test/androidx.test.runner.AndroidJUnitRunner
adb -s "$SERIAL" shell am instrument -w -e naviEmulator true -e naviTalkBack true -e class dev.navi.ControlsDeviceTest app.navi.android.debug.test/androidx.test.runner.AndroidJUnitRunner
```

Check the instrumentation output for failures, crashes and skipped assumptions. The [controls suite](../app/src/androidTest/java/dev/navi/ControlsDeviceTest.kt) gates cases by device and arguments. Rotation needs `-e naviRotate true`. The microphone case requires an emulator model containing `sdk_gphone`. The phone opt-in `naviPhoneReview` does not authorize settings changes. Run only the approved cases on a personal phone.

## Failures and cleanup

Record reproducible failures in the task report with the build, device, starting state, shortest steps, expected and observed behavior, impact and minimal evidence. Keep identifiers and unrelated screen content out of project records. Distinguish app defects from harness or environment failures. Fix in-scope defects, add regression coverage when useful, rebuild, reinstall and repeat the original and neighboring flows. A crash or skip leaves that case unverified.

Even on failure, restore affected preferences, permissions, services and system settings. Remove temporary fixtures and verify the final state. Report the build, device, checks, fixes, results and remaining gaps. For a release, summarize the evidence in a versioned report linked from the [version history](../README.md#version-history).
