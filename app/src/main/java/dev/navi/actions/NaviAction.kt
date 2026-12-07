package dev.navi.actions

import dev.navi.R

// These keys are persisted. Labels and menu order can change independently.
enum class NaviAction(val key: String, val label: String, val icon: Int, val detail: String? = null) {
    OpenMenu("open_menu", "Open menu", R.drawable.menu),
    Volume("volume", "Media volume", R.drawable.volume),
    Brightness("brightness", "Brightness", R.drawable.brightness),
    Favorites("favorites", "Favorite apps", R.drawable.favorite),
    Screenshot("screenshot", "Screenshot", R.drawable.screenshot),
    Recents("recents", "Recent apps", R.drawable.recents),
    Back("back", "Back", R.drawable.back),
    Power("power", "Power", R.drawable.power, "Choose Power off or Restart in Android’s power menu. Available options depend on your device."),
    Lock("lock", "Lock screen", R.drawable.lock, "Turns off the display and locks your device.")
}

val allMenuActions = NaviAction.entries.filter { it != NaviAction.OpenMenu }

enum class Gesture(val key: String, val label: String, val default: NaviAction) {
    SingleTap("single_tap", "Single tap", NaviAction.Back),
    DoubleTap("double_tap", "Double tap", NaviAction.Recents),
    Hold("hold", "Touch and hold", NaviAction.OpenMenu)
}

val defaultGestures = Gesture.entries.associateWith { it.default }
