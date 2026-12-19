package dev.navi.overlay

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityService.GestureResultCallback
import android.accessibilityservice.GestureDescription
import android.accessibilityservice.GestureDescription.StrokeDescription
import android.graphics.Path
import dev.navi.actions.ActionResult
import dev.navi.actions.supportsRecentsRecovery

// Only for the verified 720 x 1576 portrait layout. A plain swipe can land on Home.
// Continue the same pointer with almost no motion so Quickstep detects a hold.
internal fun AccessibilityService.swipeRecents(report: (String) -> Unit): ActionResult {
    if (!supportsRecentsRecovery) return ActionResult.Unavailable
    fun send(stroke: StrokeDescription, moving: Boolean): ActionResult {
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        val callback = object : GestureResultCallback() {
            override fun onCancelled(gestureDescription: GestureDescription) = report("Swipe cancelled")
            override fun onCompleted(gestureDescription: GestureDescription) {
                if (!moving) {
                    report("Swipe completed")
                    return
                }
                val hold = Path().apply { moveTo(350f, 1240f); lineTo(350f, 1237f) }
                val result = send(stroke.continueStroke(hold, 0, 420, false), false)
                if (result != ActionResult.Accepted) report("Swipe hold · ${result.label}")
            }
        }
        return try {
            if (dispatchGesture(gesture, callback, null)) ActionResult.Accepted else ActionResult.Rejected
        } catch (_: SecurityException) {
            ActionResult.Denied
        }
    }
    val up = Path().apply { moveTo(350f, 1574f); lineTo(350f, 1240f) }
    return send(StrokeDescription(up, 0, 335, true), true)
}
