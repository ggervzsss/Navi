# Using Navi

[Build and install](../README.md#build-and-install) · [First use](#first-use) · [Recovery](#quick-settings-and-recovery) · [Menu](#customize-the-menu) · [Recent apps](#recent-apps-list) · [Controls](#device-controls)

## First use

1. Open Navi and try the practice button. A tap, double-tap or hold shows local feedback without leaving setup.
2. Tap **Enable in Android Settings** and read the disclosure. **Cancel** keeps you in setup. **Agree and continue** opens Android Accessibility settings.
3. Select **Navi** or **Navi Debug** under downloaded or installed services. Enable it and confirm Android’s prompt. Labels vary by phone.
4. Return to Navi. **On** means the button is visible. **Button unavailable** means the service is connected but the button has no visible window.

### Gestures and placement

| Gesture | Default action |
| --- | --- |
| Tap | Go back one level |
| Double-tap | Open Android’s Recent apps overview |
| Touch and hold | Open the controls menu |

Tap a row under **Gestures** to assign any built-in control or the menu.

The button starts on the lower right. Drag it across the screen and release to attach it to the nearest edge. Flick it to send it in the direction of the throw. Pull it away from the edge to fade the glass backing.

Drag all the way to either edge to tuck the button into a narrow tab. Tap the tab once to restore the button. Double-tap to restore it and run the assigned double-tap action. Drag inward to reposition it. After unlock, Navi restores the saved visibility, tucked state, side and relative height when Android reconnects the service.

### Visibility and motion

Use **Hide button** to pause and **Show button** to resume. Turning off the service in Android Accessibility settings revokes access.

The button dims at rest. Its particles drift at about six frames per second and stop when tucked or hidden, in Battery Saver or with animations disabled. Touch the button to wake it. **Reduce motion** keeps the particles still, docks the button immediately and opens menus without animation.

### Quick Settings and recovery

Tap **Add to Quick Settings** in setup and confirm the Android prompt. If the phone doesn’t offer a prompt, open Quick Settings, tap **Edit** and add **Navi**. The debug app has a separate **Navi Debug** tile.

The tile follows Android’s accessibility switch. **On** means Navi has access, even if you used **Hide button** in setup or the service is disconnected.

1. Unlock the phone and tap the active tile. Confirm the tile turns off and the floating button disappears. If a particular app requires accessibility to be off, check that **Navi** is off in Android Accessibility settings before opening it. Other enabled services and the app’s own checks may still affect access.
2. Tap again to restore the button at its saved position. With the optional grant below, Navi restores its service and checks that the button can navigate. Otherwise, setup opens so you can enable the service manually.

The tile can only restore access that you turned off with the tile. First use and disabling Navi directly in Android Settings require manual setup. After a Force Stop, open Navi from the launcher.

**Disconnected** in setup means Android lists Navi as enabled but the service hasn’t connected. **Button unavailable** means the service has no usable button. Try **Retry button** when available, or switch the tile off and back on. If that fails, open Accessibility settings, switch Navi off, wait a few seconds and switch it back on. On Android 11 and later, setup can show a previous exit time and reason. This diagnostic stays on the phone.

### Optional one-tap restoration

The broad `WRITE_SECURE_SETTINGS` permission allows changes to protected Android settings. Grant it only to a personal build you trust. Navi uses it for its own accessibility entry when you tap the tile.

With the phone connected, set `SERIAL` to its current serial from `adb devices -l`. Use `app.navi.android.debug` in place of `app.navi.android` for Navi Debug. Each app needs its own grant.

```sh
adb -s "$SERIAL" shell pm grant app.navi.android android.permission.WRITE_SECURE_SETTINGS
```

Reopen setup and look for **Quick Settings switch** under **Accessibility**. During **Reconnecting Navi**, Android binds the service and Navi checks that Back is available. If needed, Navi retries up to three times, reading the latest service list before restoring its entry. If recovery fails, setup opens. If the process stops or the grant is revoked mid-recovery, you may need to enable Navi manually.

To return to manual recovery, revoke the grant while no recovery is running.

```sh
adb -s "$SERIAL" shell pm revoke app.navi.android android.permission.WRITE_SECURE_SETTINGS
```

### Infinix X6895 on Android 16

This phone’s Recents cleaner can kill Navi when you swipe away its card and delay the accessibility service restart. When the floating button is visible, use **Close setup** in Navi to remove setup from Recents and continue using the button in other apps.

If the service stays enabled but the button is missing after a swipe, turn off **Use Navi** in Accessibility settings. In Navi’s **App info**, choose **Force stop**, reopen Navi, then enable **Use Navi** again. This sequence restored the button on the X6895 with its original battery settings.

## Controls and chosen apps

With the default touch-and-hold assignment, hold the floating button on either edge, slide to highlight an icon, then lift to select it. Lift over empty space after sliding to cancel. You can also lift without moving and tap an icon. Volume, Brightness and Apps open a panel near the bottom center. **All controls** reopens the fan. Rest your finger on Media volume or Brightness for about half a second and the slide becomes a slider. Move up or down to set the level, then lift. Slide well to the side to go back to choosing a control. Gesture assignments can still run a hidden action directly.

### Customize the menu

1. Open **Customize menu** in setup. Select the controls you want under **Actions**. Keep at least one action or shortcut.
2. Drag an item on the board, or tap the item and then its destination. Occupied spots swap.
3. Tap **Save** to apply the selection and layout together. **Cancel** or Android Back discards both. To restore the automatic arc, choose **Reset positions** and then **Save**.

On the board and in the menu, a fine line joins the button to every control. The selected line brightens and its control turns silver. Positions mirror when the button changes edges and adjust near corners. Hidden actions keep their saved positions while space is available.

### Direct app shortcuts

To launch an app in one step from the open menu, go to **Customize menu → App shortcuts**. Search for an installed app and tap its icon. Go back to the board, position the shortcut like any other action, then tap **Save**. Tap its icon in the floating menu, or slide to it and release. The menu has 12 spots. If it’s full, uncheck an action or remove a shortcut first. To remove an app, open **App shortcuts**, tap its remove button, go back and save. The **Apps** panel has its own list. Adding an app to either place leaves the other list unchanged.

### Recent apps list

For the optional **Show recent apps** list, open **Menu** in setup and turn on **Show recent apps**. Choose **Open usage access**, allow **Navi** (or **Navi Debug**) in Android Settings and return to setup. Open the fan to see up to five recently used apps along the opposite edge, newest first. Tap a row or slide from the button and release on a row. This list uses no menu spots and leaves the Apps panel, saved shortcuts and double-tap action unchanged.

Navi checks the last 24 hours of app activity locally when opening the menu. It skips the current app, Navi, the home launcher and unavailable apps. The list can be shorter on small screens. Without access, eligible apps or enough space, only the controls appear. Navi doesn’t save usage history. Turning off **Show recent apps** stops those 24-hour lookups. You can also revoke **Usage access** in Android Settings.

### Recents log

Use this when the **Recent apps** action fails to open Android’s app switcher. It works separately from the list of recently used apps in the menu.

1. Check **Gestures** in Navi to see which action each gesture runs. Use the live floating button for testing. The practice button only previews assignments.
2. Open **Diagnostics → Recents log** and turn on **Record Recents attempts**. Recording starts off and stays on until you turn it off.
3. Try the gesture or choose **Recent apps** by tapping or sliding in the menu. If nothing happens, wait two seconds, reopen the log and tap **Mark a missed attempt**. This adds a timestamp for your observation.
4. Use **Copy log** to put the newest 100 events, Navi version, phone model and Android version on the clipboard. Review the text before sharing it. Stop recording when finished. **Clear** removes the saved events from Navi without changing the recording switch.

The log records local times, gesture classifications, menu and service events and Android’s replies. No app names, touch coordinates or screen contents are saved. Nothing is sent automatically.

- **Android accepted** means Android accepted the action. It can still fail to open the switcher. When Android initially omits the action, Navi checks availability again after 120 ms before sending anything.
- With **Usage access**, each accepted request gets its own observation, ending after 1.5 seconds or at the next request, whichever comes first. The result appears on the original row. **Launcher resumed** is consistent with Recents opening. **Other transition** means something else resumed. **Possible miss** means no resume was observed during the full check. **Short check** means the next request arrived before the full interval elapsed and no resume was seen. Opening Home or reusing an activity can make the result misleading.
- Without Usage access the log still records input and Android’s reply. Stopping recording cancels outstanding log updates. Turning off the recent apps list only stops list lookups.

### Retry missed requests on the HOT 70

On the Infinix HOT 70 (X6895) running Android 16, Navi waits 100 ms after the menu gives up focus before sending Recent apps. Direct gestures keep their usual timing.

In **Diagnostics → Recents log**, turn on **Retry missed requests** to let Navi try once more after an accepted request appears to have had no effect. This switch starts off, works independently of recording and requires Usage access and the stock launcher. Choosing one recovery option switches off the others.

Navi checks up to two minutes of activity locally. It retries after about 0.85 seconds only if two checks identify the same recent foreground app and see no intervening app transition, user interaction event or lock. A new Navi touch, overlay removal or stale check cancels the retry. Navi skips recovery when the launcher is already in front or the activity history is inconclusive. No app names are saved. The log labels the second request **retry** when recording is on.

Usage data can arrive late. If the switcher opens and immediately closes, turn off **Retry missed requests** and mark the attempt in the log. Leave recording on to investigate without further retries.

### Swipe on second request

On the Android 16 HOT 70 (X6895), open **Diagnostics → Recents log** and turn on **Swipe on second request**. This option starts off. Enabling it switches off automatic retry. All options need Usage access and the stock launcher. They work with recording off.

1. Request Recent apps with a button gesture, menu tap or slide. Navi sends the usual Android command.
2. If the app stays put, wait two seconds. Request Recent apps again within six seconds of the first request. Keep your other fingers off the screen.
3. If both checks show the same foreground app with no recorded transition, interaction or lock, Navi swipes up and holds at the bottom of the screen. No swipe happens on a timer. If the checks fail, the second request uses the ordinary command.

Use portrait gesture navigation at the original 720 × 1576 display size. Navi skips the swipe when it detects a hidden status bar, a hidden navigation bar with a reported height, an open keyboard or touch exploration. Some HOT 70 configurations report no navigation bar even in Settings, so Navi also checks the system navigation mode. The checks use the same local activity history as automatic retry. A long-idle app may lack recent evidence. A late transition could interrupt a touch or send the swipe to an app. Turn the option off if that happens.

When recording is on, **swipe** identifies the gesture attempt. **Swipe completed** means Android finished the gesture. Check the launcher result separately. No app names or coordinates are logged.

### Swipe automatically

On the Android 16 HOT 70, turn on **Diagnostics → Recents log → Swipe automatically** to use one request instead of repeating it. This switches off both other recovery options. Upgrading keeps your previous choice. To go back to manual recovery, select **Swipe on second request**.

After Android accepts a Recent apps command, Navi checks at about 0.5, 1.5 and 2.1 seconds. Only if all three checks show the same app with no reported interruption does Navi swipe up and hold once. It uses the same Usage access, launcher and display checks as manual swipe. The log labels the gesture **automatic swipe**. There is no further retry.

During the wait, Navi asks Android to signal a new touch outside the button. Navi uses that signal to cancel the swipe without inspecting or saving coordinates. A new touch on Navi, app transition, lock, missing data or slow check also cancels recovery. A late report can still cause an unexpected swipe or interrupt a touch. Keep manual mode if that happens.

## Device controls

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
