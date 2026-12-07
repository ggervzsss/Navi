package dev.navi.actions

import android.accessibilityservice.AccessibilityService
import android.os.Build

internal class NavigationDispatcher(private val available: (Int) -> Boolean, private val perform: (Int) -> Boolean) {
    constructor(service: AccessibilityService) : this(
        { id -> Build.VERSION.SDK_INT < 30 || service.systemActions.any { it.id == id } },
        service::performGlobalAction
    )

    fun run(action: NaviAction): Boolean {
        val id = when (action) {
            NaviAction.Back -> AccessibilityService.GLOBAL_ACTION_BACK
            NaviAction.Recents -> AccessibilityService.GLOBAL_ACTION_RECENTS
            NaviAction.Power -> AccessibilityService.GLOBAL_ACTION_POWER_DIALOG
            NaviAction.Lock -> AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN
            NaviAction.Screenshot -> AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT
            else -> return false
        }
        return try { available(id) && perform(id) } catch (_: SecurityException) { false }
    }
}
