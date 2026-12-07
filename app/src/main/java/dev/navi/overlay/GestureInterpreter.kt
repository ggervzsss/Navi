package dev.navi.overlay

import dev.navi.actions.Gesture
import kotlin.math.hypot

// Let an already-timestamped second DOWN reach the UI thread before committing a single tap.
// Eligibility still uses the double-tap window and the event timestamps.
private const val INPUT_DELIVERY_GRACE_MS = 16L

// A quick tap can roll farther than the drag slop while the fingertip flattens.
// A deliberate drag either lasts longer than this or travels well past the wider slop.
private const val TAP_ROLL_MS = 150L

/** Both callbacks run on the input thread. Cancelling a timer invalidates its callback. */
interface Deadlines {
    fun schedule(at: Long, action: () -> Unit): () -> Unit
}

class GestureInterpreter(
    private val deadlines: Deadlines,
    private val slop: Float,
    private val doubleSlop: Float,
    private val doubleTimeout: Long,
    private val holdTimeout: Long,
    private val onGesture: (Gesture) -> Unit,
    private val move: (dx: Float, dy: Float) -> Unit,
    private val finishMove: (save: Boolean) -> Unit,
    private val aim: (Float, Float) -> Unit = { _, _ -> },
    private val releaseHeld: (moved: Boolean) -> Unit = {},
    private val cancelHeld: () -> Unit = {},
    private val restore: () -> Unit = {}
) {
    private enum class Phase { Idle, Down, Restoring, Drag, Held }
    // A thumb can roll slightly on the small button before lifting. Keep
    // the original slop for aiming once the long-press menu is open.
    private val dragSlop = slop * 1.5f
    private val rollSlop = slop * 3f
    private var phase = Phase.Idle
    private var downX = 0f
    private var downY = 0f
    private var lastUp: Long? = null
    private var singlePending = false
    private var downTime = 0L
    private var movedWhileHeld = false
    private var cancelHold: (() -> Unit)? = null
    private var cancelSingle: (() -> Unit)? = null

    fun down(x: Float, y: Float, time: Long, tucked: Boolean = false) {
        val previousUp = lastUp
        val second = !tucked && previousUp != null && time - previousUp in 0..doubleTimeout &&
            hypot(x - downX, y - downY) <= doubleSlop
        val sendSingle = singlePending && !second
        clearPending()
        if (sendSingle) onGesture(Gesture.SingleTap)
        downX = x
        downY = y
        downTime = time
        if (second) {
            // The double tap fires on contact. The rest of this touch is ignored.
            phase = Phase.Idle
            onGesture(Gesture.DoubleTap)
            return
        }
        if (tucked) {
            phase = Phase.Restoring
            return
        }
        phase = Phase.Down
        cancelHold = deadlines.schedule(time + holdTimeout, ::hold)
    }

    private fun hold() {
        if (phase != Phase.Down) return
        cancelHold?.invoke()
        phase = Phase.Held
        movedWhileHeld = false
        onGesture(Gesture.Hold)
    }

    fun motion(x: Float, y: Float, time: Long = Long.MAX_VALUE) {
        // A busy UI thread can deliver a sample before the hold timer it has already outlasted.
        // The timestamps decide, so a hold followed by a slide never turns into a drag.
        if (time != Long.MAX_VALUE && time - downTime >= holdTimeout) hold()
        val dx = x - downX
        val dy = y - downY
        val limit = if (time - downTime < TAP_ROLL_MS) rollSlop else dragSlop
        if ((phase == Phase.Down || phase == Phase.Restoring) && hypot(dx, dy) > limit) {
            cancelHold?.invoke()
            phase = Phase.Drag
        }
        if (phase == Phase.Drag) move(dx, dy)
        if (phase == Phase.Held) {
            if (hypot(dx, dy) > slop) movedWhileHeld = true
            aim(x, y)
        }
    }

    fun up(x: Float, y: Float, time: Long) {
        motion(x, y, time)
        cancelHold?.invoke()
        val ending = phase
        phase = Phase.Idle
        when (ending) {
            Phase.Drag -> finishMove(true)
            Phase.Held -> releaseHeld(movedWhileHeld)
            Phase.Restoring -> {
                restore()
                if (time - downTime < holdTimeout) awaitSecondTap(time, sendSingle = false)
            }
            Phase.Down -> awaitSecondTap(time, sendSingle = true)
            else -> Unit
        }
    }

    private fun awaitSecondTap(time: Long, sendSingle: Boolean) {
        lastUp = time
        singlePending = sendSingle
        cancelSingle = deadlines.schedule(time + doubleTimeout + INPUT_DELIVERY_GRACE_MS) {
            lastUp = null
            cancelSingle = null
            singlePending = false
            if (sendSingle) onGesture(Gesture.SingleTap)
        }
    }

    fun cancel() {
        cancelHold?.invoke()
        cancelHold = null
        clearPending()
        val ending = phase
        phase = Phase.Idle
        if (ending == Phase.Drag || ending == Phase.Restoring) finishMove(false)
        if (ending == Phase.Held) cancelHeld()
    }

    private fun clearPending() {
        cancelSingle?.invoke()
        cancelSingle = null
        lastUp = null
        singlePending = false
    }
}
