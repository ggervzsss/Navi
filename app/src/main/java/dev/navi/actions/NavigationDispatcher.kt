package dev.navi.actions

import android.accessibilityservice.AccessibilityService
import android.os.Build
import dev.navi.overlay.Command

internal class NavigationDispatcher(private val available: (Int) -> Boolean, private val perform: (Int) -> Boolean) {
    constructor(service: AccessibilityService) : this(
        { id -> Build.VERSION.SDK_INT < 30 || service.systemActions.any { it.id == id } },
        service::performGlobalAction
    )

    fun run(command: Command): Boolean {
        val id = when (command) {
            Command.Back -> AccessibilityService.GLOBAL_ACTION_BACK
            Command.Recents -> AccessibilityService.GLOBAL_ACTION_RECENTS
            Command.OpenMenu -> return false
        }
        return try { available(id) && perform(id) } catch (_: SecurityException) { false }
    }
}
