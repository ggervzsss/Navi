package dev.navi.actions

import dev.navi.R

/** Both kinds of menu target can be moved on the board. Only built-in actions can be assigned to gestures. */
sealed interface MenuItem : java.io.Serializable {
    val label: String
}

/** Keep the label so a removed launcher activity remains identifiable. */
data class AppShortcut(val packageName: String, val activityName: String, override val label: String) : MenuItem {
    val id get() = "$packageName/$activityName"
}

// These keys are persisted. Labels and order can change independently. With nothing customized, the fan
// places actions from top to bottom in this order, so related actions sit together.
// Apps keeps the key of the favorites list it replaced, so saved gestures and menu positions carry over.
enum class NaviAction(val key: String, override val label: String, val icon: Int, val detail: String? = null) : MenuItem {
    OpenMenu("open_menu", "Open menu", R.drawable.menu),
    Notifications("notifications", "Notifications", R.drawable.notifications),
    ControlCenter("control_center", "Control center", R.drawable.control_center, "Opens Android’s Quick Settings."),
    Home("home", "Home", R.drawable.home),
    Back("back", "Back", R.drawable.back),
    Recents("recents", "Recent apps", R.drawable.recents),
    Volume("volume", "Media volume", R.drawable.volume),
    Brightness("brightness", "Brightness", R.drawable.brightness),
    Apps("favorites", "Apps", R.drawable.apps, "Opens the apps you chose in setup."),
    Screenshot("screenshot", "Screenshot", R.drawable.screenshot),
    Power("power", "Power", R.drawable.power, "Choose Power off or Restart in Android’s power menu. Available options depend on your device."),
    Lock("lock", "Lock screen", R.drawable.lock, "Turns off the display and locks your device."),
    Microphone("microphone", "Microphone", R.drawable.microphone,
        "Mutes the microphone for all apps. It may stay muted after a call. Tap again to unmute.")
}

val allMenuActions = NaviAction.entries.filter { it != NaviAction.OpenMenu }

// The original eleven leave one spot free for an optional control or app, including on upgrade.
val defaultMenuActions = allMenuActions - NaviAction.Microphone

/** Actions Android performs at once. The menu leaves the screen immediately so nothing covers the result. */
val systemActions = setOf(NaviAction.Screenshot, NaviAction.Notifications, NaviAction.ControlCenter, NaviAction.Home,
    NaviAction.Recents, NaviAction.Back, NaviAction.Power, NaviAction.Lock)

enum class Gesture(val key: String, val label: String, val default: NaviAction) {
    SingleTap("single_tap", "Single tap", NaviAction.Back),
    DoubleTap("double_tap", "Double tap", NaviAction.Recents),
    Hold("hold", "Touch and hold", NaviAction.OpenMenu)
}

val defaultGestures = Gesture.entries.associateWith { it.default }
