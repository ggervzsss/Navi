# Navi design

The floating button sits over another app. Keep it visible on light and dark backgrounds while leaving the surrounding screen available for touch. Setup gives each gesture and control a name, a preview and a way to change the selection.

## Setup and themes

Use the [Compose theme](app/src/main/java/dev/navi/setup/NaviTheme.kt) and the [light](app/src/main/res/values/colors.xml) and [dark](app/src/main/res/values-night/colors.xml) color resources. Keep the launch screen, setup and control panels consistent with the saved theme.

| Element | Light | Dark |
| --- | --- | --- |
| Page | `#F1F0ED` | `#191918` |
| Surface | `#FBFAF8` | `#323130` |
| Main text | `#242321` | `#FAF9F6` |
| Supporting text | `#595650` | `#D1CECA` |

Align groups 20 dp from the page edge and inset their contents by 16 dp. Use 30 sp for the app name, 22 and 18 sp for headings, 16 sp for rows and 14 sp for supporting text. Let content scroll at larger font sizes.

## Floating controls

[Glass](app/src/main/java/dev/navi/overlay/Glass.kt) and [ParticleGlass](app/src/main/java/dev/navi/overlay/ParticleGlass.kt) draw the lens, rim and highlights without reading the screen. A slim backing joins the lens to the edge and fades during a drag. Keep the tab reachable when tucked.

Mirror the fan at the opposite edge. Connect each item to the button, brighten the selected trace and show the action label. Keep this relationship on the menu editor board. Make tap selection available alongside sliding and tap-to-move alongside dragging. Preserve the fan if the optional recent apps list cannot fit.

## Motion and feedback

Use the [shared timings](app/src/main/java/dev/navi/overlay/Motion.kt) for touch feedback (120 ms), exits (160 ms), transitions (240 ms) and fan opening or settling (360 ms). Respect Reduce motion and Android animation settings. Check that idle drawing stops when tucked or hidden.

Use the same action names in setup, the overlay and TalkBack. Pair the red mute light with the crossed-out icon and an accessible action label. Android Back should dismiss the open menu, return focus to the button and leave the underlying page in place.

Check both edges, themes, large text, landscape and TalkBack using the [phone review](verification/ACCEPTANCE.md#phone-review).
