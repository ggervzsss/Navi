package dev.navi

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class ServiceRecoveryTest {
    private val original = listOf("reader", "navi", "magnifier")
    private var entries = original
    private val writes = mutableListOf<List<String>>()
    private var requested = true
    private var visible = false
    private var accept = true
    private var rejectWrite = 0
    private var onDisconnect: () -> Unit = {}
    private val recovery = ServiceRecovery(
        read = { entries },
        write = {
            writes.add(it)
            val accepted = accept && writes.size != rejectWrite
            if (accepted) entries = it
            accepted
        },
        own = { it == "navi" },
        requested = { requested },
        ready = { visible },
        waitForDisconnect = { onDisconnect() }
    )

    @Test fun neverEnablesAnAbsentServiceOrRestartsAfterPause() = runBlocking {
        entries = listOf("reader")
        assertFalse(recovery.run())
        entries = original
        requested = false
        assertFalse(recovery.run())
        assertTrue(writes.isEmpty())
    }

    @Test fun alreadyRecoveredDoesNotToggleAnything() = runBlocking {
        visible = true
        assertTrue(recovery.run())
        assertTrue(writes.isEmpty())
    }

    @Test fun preservesChangesMadeByOthersDuringRecovery() = runBlocking {
        onDisconnect = { entries = listOf("reader", "new"); visible = true }
        assertTrue(recovery.run())
        assertEquals(listOf(listOf("reader", "magnifier"), listOf("reader", "navi", "new")), writes)
    }

    @Test fun onlyServiceCanBeRestoredAfterCancellation() {
        entries = listOf("navi")
        onDisconnect = { throw CancellationException() }
        assertThrows(CancellationException::class.java) { runBlocking { recovery.run() } }
        assertEquals(listOf("navi"), entries)
    }

    @Test fun secondAttemptHandlesMissingWindowToken() = runBlocking {
        onDisconnect = { visible = writes.size == 3 }
        assertTrue(recovery.run())
        assertEquals(4, writes.size)
        assertEquals(original, entries)
    }

    @Test fun visibleWindowWithoutBackNeedsAnotherCycle() = runBlocking {
        val probe = dev.navi.actions.NavigationDispatcher({ writes.size > 2 }, { error("No input during a probe") })
        onDisconnect = { visible = probe.backAvailable() }
        assertTrue(recovery.run())
        assertEquals(4, writes.size)
    }

    @Test fun recoversWhenFirstTwoConnectionsAreStale() = runBlocking {
        onDisconnect = { visible = writes.size == 5 }
        assertTrue(recovery.run())
        assertEquals(6, writes.size)
        assertEquals(original, entries)
    }

    @Test fun oneRefusedRestoreDoesNotLeaveNaviDisabled() = runBlocking {
        rejectWrite = 2
        onDisconnect = { visible = true }
        assertTrue(recovery.run())
        assertEquals(3, writes.size)
        assertEquals(original.toSet(), entries.toSet())
    }

    @Test fun retriesAreBoundedAndLeaveServiceEnabled() = runBlocking {
        assertFalse(recovery.run())
        assertEquals(6, writes.size)
        assertEquals(original, entries)
    }

    @Test fun deniedWriteStopsImmediately() = runBlocking {
        accept = false
        assertFalse(recovery.run())
        assertEquals(1, writes.size)
        assertEquals(original, entries)
    }

    @Test fun userPauseDuringCyclePreventsSecondAttempt() = runBlocking {
        onDisconnect = { requested = false }
        assertFalse(recovery.run())
        assertEquals(2, writes.size)
        assertEquals(original, entries)
    }
}
