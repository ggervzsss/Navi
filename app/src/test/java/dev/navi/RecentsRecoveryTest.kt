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

    @Test fun shortenedObservationCanStillIdentifyALauncher() {
        assertEquals("Launcher resumed", transitionHint("home", sequenceOf("home"), short = true))
        assertEquals("Short check · no resume", transitionHint("home", emptySequence(), short = true))
    }
}
