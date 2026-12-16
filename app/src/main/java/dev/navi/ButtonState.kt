package dev.navi

import android.content.ComponentName
import android.provider.Settings
import dev.navi.overlay.NavigationAccessibilityService
import dev.navi.preferences.UserSettings

// A saved request to show the button can outlive both the process and the accessibility binding.
internal enum class ButtonState(val status: String) {
    Checking("Checking status"), Disabled("Not enabled"), Paused("Paused"),
    Disconnected("Disconnected"), Missing("Button unavailable"), On("On")
}

internal fun buttonState(settings: UserSettings?, enabled: Boolean, connected: Boolean, visible: Boolean) = when {
    settings == null -> ButtonState.Checking
    !enabled || !settings.consent -> ButtonState.Disabled
    !settings.showButton -> ButtonState.Paused
    !connected -> ButtonState.Disconnected
    !visible -> ButtonState.Missing
    else -> ButtonState.On
}

internal fun NaviApp.serviceEntries() =
    Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
        .orEmpty().split(':').filter(String::isNotEmpty)

internal fun NaviApp.isOwnService(entry: String) =
    ComponentName.unflattenFromString(entry) == ComponentName(this, NavigationAccessibilityService::class.java)

internal fun NaviApp.accessEnabled() = serviceEntries().any(::isOwnService)
