package dev.navi

import dev.navi.preferences.UserSettings
import dev.navi.setup.isMemoryReclaim
import org.junit.Assert.*
import org.junit.Test

class ButtonStateTest {
    private val saved = UserSettings(consent = true)

    @Test fun permissionAndDisclosureTakePrecedenceOverStaleWindows() {
        assertEquals(ButtonState.Checking, buttonState(null, true, true, true))
        assertEquals(ButtonState.Disabled, buttonState(saved, false, true, true))
        assertEquals(ButtonState.Disabled, buttonState(UserSettings(), true, true, true))
    }

    @Test fun intentionalPauseSurvivesProcessDeath() {
        assertEquals(ButtonState.Paused, buttonState(saved.copy(showButton = false), true, false, false))
        assertEquals(ButtonState.Disconnected, buttonState(saved, true, false, false))
        assertEquals(ButtonState.Missing, buttonState(saved, true, true, false))
        assertEquals(ButtonState.On, buttonState(saved, true, true, true))
    }

    @Test fun distinguishXosMemoryReclamationFromOtherCleanup() {
        assertTrue(isMemoryReclaim("[Process eclaim scene memory threshold] reclaim_process_avail"))
        assertTrue(isMemoryReclaim("reclaim_process_avail"))
        assertFalse(isMemoryReclaim("too many empty"))
        assertFalse(isMemoryReclaim(null))
    }
}
