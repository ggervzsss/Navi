package dev.navi

import dev.navi.overlay.*
import dev.navi.actions.Gesture
import org.junit.Assert.*
import org.junit.Test

class GestureTest {
    private val queue = sortedMapOf<Long, () -> Unit>()
    private val commands = mutableListOf<Gesture>()
    private val moves = mutableListOf<Pair<Float, Float>>()
    private val finished = mutableListOf<Boolean>()
    private val aimed = mutableListOf<Pair<Float, Float>>()
    private val releases = mutableListOf<Boolean>()
    private var cancelledHolds = 0
    private var restores = 0
    private val input = GestureInterpreter(object : Deadlines {
        override fun schedule(at: Long, action: () -> Unit): () -> Unit {
            queue[at] = action
            return { queue.remove(at) }
        }
    }, 8f, 30f, 300, 500, commands::add, { x, y -> moves.add(x to y) }, finished::add,
        { x, y -> aimed.add(x to y) }, releases::add, { cancelledHolds++ }, { restores++ })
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
        advance(336)
        assertEquals(listOf(Gesture.SingleTap), commands)
    }
    @Test fun slowValidDoubleSendsRecentsOnly() {
        tap(0); tap(312); advance(2000)
        assertEquals(listOf(Gesture.DoubleTap), commands)
    }
    @Test fun timelySecondTouchDeliveredJustAfterTheDeadlineStillPairs() {
        tap(0)
        advance(328)
        input.down(0f, 0f, 320)
        input.up(0f, 0f, 360)
        advance(1000)
        assertEquals(listOf(Gesture.DoubleTap), commands)
    }
    @Test fun lateSecondTouchDuringDeliveryGraceIsAnIndependentTap() {
        tap(0)
        tap(321)
        advance(1000)
        assertEquals(listOf(Gesture.SingleTap, Gesture.SingleTap), commands)
    }
    @Test fun thumbDriftDuringEitherTapDoesNotStartADrag() {
        input.down(0f, 0f, 0)
        input.motion(9f, 5f)
        input.up(10f, 5f, 50)
        input.down(15f, 5f, 200)
        input.motion(23f, 10f)
        input.up(25f, 11f, 250)
        advance(1000)
        assertEquals(listOf(Gesture.DoubleTap), commands)
        assertTrue(moves.isEmpty())
    }
    @Test fun restoringTapCanStartADoubleWithoutSendingBack() {
        input.down(0f, 0f, 0, tucked = true)
        input.up(9f, 0f, 40)
        assertEquals(1, restores)
        tap(320)
        advance(1000)
        assertEquals(listOf(Gesture.DoubleTap), commands)
    }
    @Test fun restoringOnceOrHoldingTheTabOnlyRestoresIt() {
        input.down(0f, 0f, 0, tucked = true)
        input.up(0f, 0f, 30)
        advance(1000)
        input.down(0f, 0f, 1100, tucked = true)
        advance(1800)
        input.up(0f, 0f, 1850)
        tap(1900)
        advance(3000)
        assertEquals(2, restores)
        assertEquals(listOf(Gesture.SingleTap), commands)
    }
    @Test fun draggingOrCancellingTheTabDoesNotPrimeADouble() {
        input.down(0f, 0f, 0, tucked = true)
        input.up(25f, 0f, 50)
        input.down(0f, 0f, 100, tucked = true)
        input.cancel()
        tap(150)
        advance(1000)
        assertEquals(listOf(true, false), finished)
        assertEquals(0, restores)
        assertEquals(listOf(Gesture.SingleTap), commands)
    }
    @Test fun twoSlowOrDistantTapsStaySeparate() {
        tap(0); tap(400); tap(450, 50f); advance(1000)
        assertEquals(List(3) { Gesture.SingleTap }, commands)
    }
    @Test fun holdDoesNotClickOnRelease() {
        input.down(0f, 0f, 0); advance(500); input.up(0f, 0f, 900); advance(1500)
        assertEquals(listOf(Gesture.Hold), commands)
    }
    @Test fun heldPointerAimsInScreenCoordinatesWithoutMovingTheButton() {
        input.down(100f, 200f, 0)
        advance(500)
        input.motion(70f, 180f)
        input.up(60f, 155f, 700)
        advance(1500)
        assertEquals(listOf(70f to 180f, 60f to 155f), aimed)
        assertEquals(listOf(true), releases)
        assertTrue(moves.isEmpty())
        assertTrue(finished.isEmpty())
        assertEquals(listOf(Gesture.Hold), commands)
    }

    @Test fun stationaryReleaseAndInterruptedHoldDoNotCommitASelection() {
        input.down(100f, 200f, 0)
        advance(500)
        input.up(99f, 200f, 550)
        input.down(100f, 200f, 1000)
        advance(1500)
        input.motion(40f, 100f)
        input.cancel()
        input.up(40f, 100f, 1700)
        assertEquals(listOf(false), releases)
        assertEquals(1, cancelledHolds)
        assertEquals(listOf(Gesture.Hold, Gesture.Hold), commands)
    }

    @Test fun dragCancelsHoldAndSendsNoNavigation() {
        input.down(1f, 1f, 100); input.motion(20f, 1f); advance(900)
        input.up(30f, 1f, 950); advance(1400)
        assertTrue(commands.isEmpty())
        assertEquals(29f to 0f, moves.last())
        assertEquals(listOf(true), finished)
    }
    @Test fun secondTouchOpensRecentsOnContactAndTheRestOfItIsIgnored() {
        tap(0); input.down(1f, 1f, 100)
        assertEquals(listOf(Gesture.DoubleTap), commands)
        input.motion(40f, 1f, 150); advance(900); input.up(60f, 1f, 950); advance(1400)
        assertEquals(listOf(Gesture.DoubleTap), commands)
        assertTrue(moves.isEmpty())
        assertTrue(finished.isEmpty())
    }
    @Test fun holdOutlastedBeforeAStalledSlideStillOpensTheMenu() {
        // The hold timer never runs, as when the UI thread was busy while the finger rested.
        input.down(100f, 200f, 0)
        input.motion(40f, 100f, 800)
        input.up(40f, 100f, 900)
        advance(2000)
        assertEquals(listOf(Gesture.Hold), commands)
        assertEquals(listOf(40f to 100f, 40f to 100f), aimed)
        assertEquals(listOf(true), releases)
        assertTrue(moves.isEmpty())
        assertTrue(finished.isEmpty())
    }
    @Test fun slideThatBeganBeforeTheHoldTimeIsADragEvenWhenDeliveredLate() {
        input.down(0f, 0f, 0); input.motion(40f, 0f, 200); input.motion(80f, 0f, 800); input.up(80f, 0f, 900)
        advance(2000)
        assertTrue(commands.isEmpty())
        assertTrue(aimed.isEmpty())
        assertEquals(listOf(true), finished)
    }
    @Test fun quickTapThatRollsPastTheDragSlopIsStillATap() {
        input.down(0f, 0f, 0); input.motion(14f, 10f, 30); input.up(16f, 12f, 70); advance(1000)
        assertEquals(listOf(Gesture.SingleTap), commands)
        assertTrue(moves.isEmpty())
    }
    @Test fun sameRollAfterTheTapIntervalOrAFastFlickIsADrag() {
        input.down(0f, 0f, 0); input.motion(14f, 10f, 200); input.up(16f, 12f, 260)
        input.down(0f, 0f, 1000); input.motion(30f, 0f, 1030); input.up(60f, 0f, 1060); advance(2000)
        assertTrue(commands.isEmpty())
        assertEquals(listOf(true, true), finished)
    }
    @Test fun cancellationDiscardsPendingTapsHoldsAndDrags() {
        tap(0); input.cancel(); advance(500)
        input.down(0f, 0f, 700); input.cancel(); input.up(0f, 0f, 720)
        input.down(0f, 0f, 800); input.motion(15f, 15f); input.cancel(); advance(1500)
        assertTrue(commands.isEmpty())
        assertEquals(listOf(false), finished)
    }
}
