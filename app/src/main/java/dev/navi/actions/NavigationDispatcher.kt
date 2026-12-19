package dev.navi.actions

import android.accessibilityservice.AccessibilityService
import android.os.Build

internal enum class ActionResult(val label: String) {
    Accepted("Android accepted"), Unavailable("Action unavailable"),
    Rejected("Android declined"), Denied("Access denied"), Locked("Screen locked")
}

internal class NavigationDispatcher(private val available: (Int) -> Boolean, private val perform: (Int) -> Boolean) {
    constructor(service: AccessibilityService) : this(
        { id -> Build.VERSION.SDK_INT < 30 || service.systemActions.any { it.id == id } },
        service::performGlobalAction
    )

    fun backAvailable() = try {
        available(AccessibilityService.GLOBAL_ACTION_BACK)
    } catch (_: SecurityException) { false }

    fun run(action: NaviAction) = dispatch(action) == ActionResult.Accepted

    // Android can briefly omit Recents during a transition. Recheck only if no toggle was sent.
    suspend fun recents(unlocked: () -> Boolean, waitForActions: suspend () -> Unit): ActionResult {
        if (!unlocked()) return ActionResult.Locked
        val first = dispatch(NaviAction.Recents)
        if (first != ActionResult.Unavailable) return first
        waitForActions()
        return if (unlocked()) dispatch(NaviAction.Recents) else ActionResult.Locked
    }

    fun retryRecents() = dispatch(NaviAction.Recents)

    private fun dispatch(action: NaviAction): ActionResult {
        val id = when (action) {
            NaviAction.Back -> AccessibilityService.GLOBAL_ACTION_BACK
            NaviAction.Home -> AccessibilityService.GLOBAL_ACTION_HOME
            NaviAction.Notifications -> AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS
            NaviAction.ControlCenter -> AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS
            NaviAction.Recents -> AccessibilityService.GLOBAL_ACTION_RECENTS
            NaviAction.Power -> AccessibilityService.GLOBAL_ACTION_POWER_DIALOG
            NaviAction.Lock -> AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN
            NaviAction.Screenshot -> AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT
            else -> return ActionResult.Unavailable
        }
        return try {
            when {
                !available(id) -> ActionResult.Unavailable
                perform(id) -> ActionResult.Accepted
                else -> ActionResult.Rejected
            }
        } catch (_: SecurityException) { ActionResult.Denied }
    }
}
