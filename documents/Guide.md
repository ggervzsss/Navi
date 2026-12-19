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

Navi checks the last 24 hours of app activity locally when opening the menu. It skips the current app, Navi, the home launcher and unavailable apps. The list can be shorter on small screens. Without access, eligible apps or enough space, only the controls appear. Navi doesn’t save usage history. Turning off **Show recent apps** stops the lookups. You can also revoke **Usage access** in Android Settings.

### Device controls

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
