package dev.navi.overlay

import kotlin.math.hypot

enum class Command { Back, Recents, OpenMenu }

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
    private val command: (Command) -> Unit,
    private val move: (dx: Float, dy: Float) -> Unit,
    private val finishMove: (save: Boolean) -> Unit,
    private val aim: (Float, Float) -> Unit = { _, _ -> },
    private val releaseHeld: (moved: Boolean) -> Unit = {},
    private val cancelHeld: () -> Unit = {}
) {
    private enum class Phase { Idle, Down, Drag, Held }
    private var phase = Phase.Idle
    private var downX = 0f
    private var downY = 0f
    private var lastUp: Long? = null
    private var second = false
    private var movedWhileHeld = false
    private var cancelHold: (() -> Unit)? = null
    private var cancelSingle: (() -> Unit)? = null

    fun down(x: Float, y: Float, time: Long) {
        val previousUp = lastUp
        second = previousUp != null && time - previousUp in 0..doubleTimeout &&
            hypot(x - downX, y - downY) <= doubleSlop
        clearPending()
        if (previousUp != null && !second) command(Command.Back)
        downX = x
        downY = y
        phase = Phase.Down
        cancelHold = deadlines.schedule(time + holdTimeout) {
            if (phase == Phase.Down) {
                phase = Phase.Held
                movedWhileHeld = false
                command(Command.OpenMenu)
            }
        }
    }

    fun motion(x: Float, y: Float) {
        val dx = x - downX
        val dy = y - downY
        if (phase == Phase.Down && hypot(dx, dy) > slop) {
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
        motion(x, y)
        cancelHold?.invoke()
        val ending = phase
        phase = Phase.Idle
        when (ending) {
            Phase.Drag -> finishMove(true)
            Phase.Held -> releaseHeld(movedWhileHeld)
            Phase.Down -> if (second) command(Command.Recents) else {
                lastUp = time
                cancelSingle = deadlines.schedule(time + doubleTimeout) {
                    lastUp = null
                    cancelSingle = null
                    command(Command.Back)
                }
            }
            else -> Unit
        }
    }

    fun cancel() {
        cancelHold?.invoke()
        cancelHold = null
        clearPending()
        val ending = phase
        phase = Phase.Idle
        if (ending == Phase.Drag) finishMove(false)
        if (ending == Phase.Held) cancelHeld()
    }

    private fun clearPending() {
        cancelSingle?.invoke()
        cancelSingle = null
        lastUp = null
    }
}
