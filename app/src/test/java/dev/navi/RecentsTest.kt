package dev.navi

import dev.navi.actions.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class RecentsTest {
    @Test fun missingActionCanAppearWithoutSendingTwoToggles() = runBlocking {
        val calls = mutableListOf<Int>()
        var listed = false
        val dispatcher = NavigationDispatcher({ listed }, calls::add)
        val result = dispatcher.recents({ true }) { listed = true }
        assertEquals(ActionResult.Accepted, result)
        assertEquals(listOf(3), calls)
    }

    @Test fun neverRepeatAnAttemptOrBypassDenial() = runBlocking {
        for (accepted in listOf(true, false)) {
            var calls = 0
            val result = NavigationDispatcher({ true }, { calls++; accepted })
                .recents({ true }) { fail("Already dispatched") }
            assertEquals(if (accepted) ActionResult.Accepted else ActionResult.Rejected, result)
            assertEquals(1, calls)
        }
        val denied = NavigationDispatcher({ true }, { throw SecurityException() })
        assertEquals(ActionResult.Denied, denied.recents({ true }) { fail("Denied") })
    }

    @Test fun lockOrMissingActionEndsTheRecheck() = runBlocking {
        var checks = 0
        val dispatcher = NavigationDispatcher({ checks++; false }, { error("Unexpected action") })
        var unlocked = true
        assertEquals(ActionResult.Unavailable, dispatcher.recents({ true }) {})
        assertEquals(2, checks)
        assertEquals(ActionResult.Locked, dispatcher.recents({ unlocked }) { unlocked = false })
        assertEquals(3, checks)
    }

    @Test fun observationsRetainNoPackageNamesAndDistinguishUncertainty() {
        assertEquals("Launcher resumed", transitionHint("home", sequenceOf("private", "home")))
        assertEquals("Other transition", transitionHint("home", sequenceOf("private")))
        assertEquals("Possible miss · no resume", transitionHint("home", emptySequence()))
        assertEquals("Launcher unknown", transitionHint(null, sequenceOf("private")))
    }

    @Test fun logEvictsOldestEntries() {
        val entries = (1..123).fold(emptyList<String>()) { lines, i -> appendEntry(lines, i.toString()) }
        assertEquals((123 downTo 24).map(Int::toString), entries)
    }
}
