package dev.navi

import android.app.usage.UsageEvents.Event
import dev.navi.actions.*
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

class RecentsRecoveryTest {
    private fun checkForeground(name: String = "app") = ForegroundCheck(1000, "home").apply {
        observe(800, Event.ACTIVITY_RESUMED, name)
    }

    @Test fun emptyHistoryHomeAndPausedAppsCannotTriggerRecovery() {
        assertNull(ForegroundCheck(1000, "home").candidate)
        assertNull(checkForeground("home").candidate)
        assertNull(checkForeground("com.android.systemui").candidate)
        assertNull(checkForeground().apply { observe(900, Event.ACTIVITY_PAUSED, "app") }.candidate)
        assertEquals("app", checkForeground().candidate)
    }

    @Test fun aBriefSwitchLockOrInteractionVetoesTheRetry() {
        for (type in listOf(Event.ACTIVITY_RESUMED, Event.ACTIVITY_PAUSED, Event.USER_INTERACTION,
            Event.KEYGUARD_SHOWN, Event.SCREEN_NON_INTERACTIVE, Event.DEVICE_SHUTDOWN)) {
            val check = checkForeground()
            check.observe(1000, type, "home")
            assertNull(check.candidate)
            check.observe(1100, Event.ACTIVITY_RESUMED, "app")
            assertNull(check.candidate)
        }
    }

    @Test fun onlyTwoMatchingSamplesInsideDeadlinePermitOneRetry() = runBlocking {
        for ((a, b, time) in listOf(Triple("app", "app", 850L), Triple(null, null, 850L),
            Triple("app", "other", 850L), Triple("app", null, 850L), Triple("app", "app", 1101L))) {
            val samples = listOf(a, b).iterator()
            var attempts = 0
            recoverRecents({ true }, { time }, { samples.next() }, wait = {}) { attempts++ }
            assertEquals(if (a != null && a == b && time == 850L) 1 else 0, attempts)
        }
    }

    @Test fun cancelledOrDisabledCheckNeverDispatches() = runBlocking {
        var enabled = true
        recoverRecents({ enabled }, { 850 }, { "app" }, wait = { enabled = false }) { fail() }
        val task = launch(start = CoroutineStart.UNDISPATCHED) {
            recoverRecents({ true }, { 850 }, { "app" }, wait = { awaitCancellation() }) { fail() }
        }
        task.cancelAndJoin()
    }

    @Test fun automaticSwipeRequiresThreeFreshChecksAndWaitsPastSlowOpenings() = runBlocking {
        var time = 0L
        val checks = mutableListOf<Long>()
        assertTrue(automaticSwipeReady({ true }, { time }, {
            checks.add(time)
            time += 15
            "app"
        }, { time += it }))
        assertEquals(listOf(500L, 1500L, 2100L), checks)
    }

    @Test fun automaticSwipeStopsOnLateTransitionOrMissingEvidence() = runBlocking {
        for (missing in 1..3) {
            var time = 0L
            var reads = 0
            assertFalse(automaticSwipeReady({ true }, { time }, {
                if (++reads == missing) null else "app"
            }, { time += it }))
            assertEquals(missing, reads)
        }
        var time = 0L
        assertFalse(automaticSwipeReady({ true }, { time }, {
            if (time >= 1800) "other" else "app"
        }, { time += it }))
    }

    @Test fun automaticSwipeVetoesStaleOrCancelledCheck() = runBlocking {
        for (stale in listOf(false, true)) {
            var time = 0L
            var enabled = true
            assertFalse(automaticSwipeReady({ enabled }, { time }, {
                if (time >= 2100) {
                    if (stale) time += 251 else enabled = false
                }
                "app"
            }, { time += it }))
        }
        val job = launch(start = CoroutineStart.UNDISPATCHED) {
            automaticSwipeReady({ true }, { 0L }, { "app" }, { awaitCancellation() })
            fail("An interrupted wait must not dispatch a gesture")
        }
        job.cancelAndJoin()
    }

    @Test fun deliberateRepeatConsumesOneOpportunity() = runBlocking {
        val swipe = SwipeWindow()
        suspend fun repeatAt(age: Long) = swipe.consume({ 1000 + age }, { 10 + age }) { start ->
            assertEquals(1000L, start)
            "app"
        }
        assertFalse(repeatAt(2000))
        for (age in listOf(1799L, 1800L, 2500L, 6000L, 6001L)) {
            swipe.remember(1000, 10, "app")
            assertEquals(age in 1800L..6000L, repeatAt(age))
            assertFalse(repeatAt(2500))
        }
    }

    @Test fun swipeNeedsMatchingEvidenceAndAnUninterruptedAttempt() = runBlocking {
        val swipe = SwipeWindow()
        for ((first, second) in listOf(null to "app", "app" to null, "app" to "other")) {
            swipe.remember(1000, 10, first)
            assertFalse(swipe.consume({ 3500 }, { 2510 }) { second })
        }
        swipe.remember(1000, 10, "app")
        swipe.clear()
        assertFalse(swipe.consume({ 3500 }, { 2510 }) { "app" })
    }

    @Test fun staleReadAndClockJumpVetoSwipes() = runBlocking {
        val swipe = SwipeWindow()
        var elapsed = 2510L
        swipe.remember(1000, 10, "app")
        assertFalse(swipe.consume({ 3500 }, { elapsed }) { elapsed += 251; "app" })
        swipe.remember(1000, 10, "app")
        assertFalse(swipe.consume({ 9000 }, { elapsed }) { "app" })
    }

    @Test fun shortenedObservationCanStillIdentifyALauncher() {
        assertEquals("Launcher resumed", transitionHint("home", sequenceOf("home"), short = true))
        assertEquals("Short check · no resume", transitionHint("home", emptySequence(), short = true))
    }
}
