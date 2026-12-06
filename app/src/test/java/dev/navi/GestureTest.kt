package dev.navi

import dev.navi.overlay.*
import org.junit.Assert.*
import org.junit.Test

class GestureTest {
    private val queue = sortedMapOf<Long, () -> Unit>()
    private val commands = mutableListOf<Command>()
    private val moves = mutableListOf<Pair<Float, Float>>()
    private val finished = mutableListOf<Boolean>()
    private val input = GestureInterpreter(object : Deadlines {
        override fun schedule(at: Long, action: () -> Unit): () -> Unit {
            queue[at] = action
            return { queue.remove(at) }
        }
    }, 8f, 30f, 300, 500, commands::add, { x, y -> moves.add(x to y) }, finished::add)
    private fun advance(time: Long) {
        while (queue.isNotEmpty() && queue.firstKey() <= time) queue.remove(queue.firstKey())!!.invoke()
    }
    private fun tap(time: Long, x: Float = 0f) {
        advance(time)
        input.down(x, 0f, time)
        advance(time + 20)
        input.up(x, 0f, time + 20)
    }
    @Test fun singleWaitsForConfirmation() {
        tap(0); advance(319)
        assertTrue(commands.isEmpty())
        advance(320); advance(999)
        assertEquals(listOf(Command.Back), commands)
    }
    @Test fun slowValidDoubleSendsRecentsOnly() {
        tap(0); tap(312); advance(2000)
        assertEquals(listOf(Command.Recents), commands)
    }
    @Test fun twoSlowOrDistantTapsStaySeparate() {
        tap(0); tap(400); tap(450, 50f); advance(1000)
        assertEquals(List(3) { Command.Back }, commands)
    }
    @Test fun holdDoesNotClickOnRelease() {
        input.down(0f, 0f, 0); advance(500); input.up(0f, 0f, 900); advance(1500)
        assertEquals(listOf(Command.OpenMenu), commands)
    }
    @Test fun dragCancelsSecondTapAndHold() {
        tap(0); input.down(1f, 1f, 100); input.motion(20f, 1f); advance(900)
        input.up(30f, 1f, 950); advance(1400)
        assertTrue(commands.isEmpty())
        assertEquals(29f to 0f, moves.last())
        assertEquals(listOf(true), finished)
    }
    @Test fun cancellationDiscardsPendingTapsHoldsAndDrags() {
        tap(0); input.cancel(); advance(500)
        input.down(0f, 0f, 700); input.cancel(); input.up(0f, 0f, 720)
        input.down(0f, 0f, 800); input.motion(15f, 15f); input.cancel(); advance(1500)
        assertTrue(commands.isEmpty())
        assertEquals(listOf(false), finished)
    }
}
