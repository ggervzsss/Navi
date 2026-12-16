package dev.navi

import androidx.datastore.preferences.core.mutablePreferencesOf
import dev.navi.actions.*
import dev.navi.overlay.MenuSlots
import dev.navi.preferences.*
import org.junit.Assert.*
import org.junit.Test

class MicrophoneTest {
    @Test fun legacyMenuKeepsItsShortcutAndOptingInPreservesPositions() {
        val shortcut = AppShortcut("pkg", "Activity", "App")
        val prefs = mutablePreferencesOf(Keys.shortcuts to encodeApps(listOf(shortcut)))
        assertEquals(11, defaultMenuActions.size)
        assertFalse(NaviAction.Microphone in defaultMenuActions)
        assertEquals(defaultMenuActions + shortcut, prefs.toSettings().menuActions)
        val layout = MenuSlots.layout(defaultMenuActions + shortcut, emptyMap())
        prefs.putMenu(allMenuActions, layout)
        val saved = prefs.toSettings()
        assertEquals(allMenuActions, saved.menuActions)
        assertEquals(7, saved.menuLayout[NaviAction.Microphone])
        defaultMenuActions.forEach { assertEquals(layout[it], saved.menuLayout[it]) }
        prefs.putMenu(defaultMenuActions, saved.menuLayout)
        assertFalse(NaviAction.Microphone in prefs.toSettings().menuActions)
    }

    @Test fun togglesBothWaysAndNeverInvertsAnExternalChange() {
        var muted = false
        var writes = 0
        val mic = Microphone({ muted }, { muted = it; writes++ })
        mic.toggle(mic.read())
        assertTrue(muted)
        mic.toggle(false)
        assertTrue(muted)
        assertEquals(1, writes)
        mic.toggle(mic.read())
        assertFalse(muted)
    }

    @Test fun blockedAndUnknownStatesNeverReportSuccess() {
        val ignored = Microphone({ false }, {})
        assertTrue(ignored.toggle(false).contains("Couldn’t mute"))
        val blocked = Microphone({ true }, { throw SecurityException() })
        assertTrue(blocked.toggle(true).contains("still muted"))
        val unavailable = Microphone({ throw SecurityException() }, { fail("Unexpected write") })
        assertNull(unavailable.read())
        assertTrue(unavailable.toggle(null).contains("unavailable"))
        assertTrue(unavailable.toggle(false).contains("confirm"))
    }
}
