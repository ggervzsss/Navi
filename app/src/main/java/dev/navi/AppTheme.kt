package dev.navi

import android.app.Activity
import android.app.UiModeManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build

// Android 12+ persists the per-app choice and applies it before drawing the launch window.
// On Android 10 and 11, resolve it before inflating the activity or creating an overlay sheet.
private const val APPEARANCE = "appearance"
private const val DARK = "dark"

internal fun Activity.chooseTheme(dark: Boolean) {
    if (Build.VERSION.SDK_INT >= 31) {
        getSystemService(UiModeManager::class.java).setApplicationNightMode(
            if (dark) UiModeManager.MODE_NIGHT_YES else UiModeManager.MODE_NIGHT_NO)
    } else {
        getSharedPreferences(APPEARANCE, Context.MODE_PRIVATE).edit().putBoolean(DARK, dark).apply()
        recreate()
    }
}

internal fun Context.withAppTheme(): Context {
    if (Build.VERSION.SDK_INT >= 31) return this
    val prefs = getSharedPreferences(APPEARANCE, Context.MODE_PRIVATE)
    if (!prefs.contains(DARK)) return this
    return createConfigurationContext(Configuration().apply {
        uiMode = if (prefs.getBoolean(DARK, false)) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
    })
}
