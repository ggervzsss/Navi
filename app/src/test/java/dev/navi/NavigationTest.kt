package dev.navi

import androidx.datastore.preferences.core.*
import dev.navi.actions.NavigationDispatcher
import dev.navi.overlay.*
import dev.navi.preferences.*
import dev.navi.setup.SetupState
import org.junit.Assert.*
import org.junit.Test

class NavigationTest {
    @Test fun enabledServiceOnlyReportsOnWithVisibleButton() {
        val state = SetupState(UserSettings(consent = true), enabled = true, connected = true)
        assertEquals("Button unavailable", state.status)
        assertEquals("On", state.copy(buttonVisible = true).status)
        assertEquals("Enabled but connecting", state.copy(connected = false).status)
        assertEquals("Paused", state.copy(settings = UserSettings(consent = true, showButton = false)).status)
    }

    @Test fun positionsAreRelativeAndClamped() {
        val portrait = Travel(10, 12, 300, 612)
        val saved = portrait.snapped(20, 462)
        assertEquals(Position(false, .75f), saved)
        val landscape = Travel(10, 12, 600, 212)
        assertEquals(10, landscape.x(saved))
        assertEquals(162, landscape.y(saved))
        assertEquals(Position(true, 1f), landscape.snapped(599, 300))
        assertEquals(Position(false, 0f), landscape.snapped(12, -20))
        assertTrue(Travel(0,0,0,0).snapped(0,0).fraction.isFinite())
    }
    @Test fun outwardDragTucksAtPhysicalEdgesAndInteriorReleaseOnlySnaps() {
        val bounds = Travel(0, 12, 300, 612)
        val left = bounds.snapped(0, 312, -60f, 8)
        val right = bounds.snapped(300, 312, 60f, 8)
        assertEquals(Position(false, .5f, tucked = true), left)
        assertEquals(Position(true, .5f, tucked = true), right)
        assertEquals(0, bounds.x(left))
        assertEquals(300, bounds.x(right))
        assertEquals(0, bounds.x(bounds.snapped(25, 312, -60f, 8)))
        assertEquals(300, bounds.x(bounds.snapped(300, 312, 3f, 8)))
        assertFalse(bounds.snapped(0, 312, 35f, 8).tucked)
    }

    @Test fun attachmentTracksDistanceFromEachPhysicalEdge() {
        val bounds = Travel(0, 12, 300, 612)
        assertEquals(-1f, bounds.attachment(0, 24), 0f)
        assertEquals(-.5f, bounds.attachment(12, 24), 0f)
        assertEquals(0f, bounds.attachment(150, 24), 0f)
        assertEquals(.5f, bounds.attachment(288, 24), 0f)
        assertEquals(1f, bounds.attachment(300, 24), 0f)
    }

    @Test fun tuckAndMotionAreIndependentOfVisibility() {
        val prefs = mutablePreferencesOf(Keys.tucked to true, Keys.reduceMotion to true, Keys.shown to false)
        val state = prefs.toSettings()
        assertTrue(state.position.tucked)
        assertTrue(state.reduceMotion)
        assertFalse(state.showButton)
    }

    @Test fun preferencesPreservePauseEdgeAndNormalizedFraction() {
        assertEquals(UserSettings(), emptyPreferences().toSettings())
        val settings = mutablePreferencesOf(Keys.shown to false, Keys.consent to true, Keys.right to false, Keys.fraction to 1.4f)
        assertEquals(UserSettings(false, Position(false, 1f), true), settings.toSettings())
        settings[Keys.fraction] = Float.NaN
        assertEquals(.68f, settings.toSettings().position.fraction, 0f)
    }
    @Test fun favoritesRoundTripInOrderWithUnusualLabelsAndMissingRecords() {
        val apps = listOf(Favorite("com.example", "com.example.A", "Test | ✦\nA"), Favorite("com.example", "com.example.B", "B"))
        val encoded = encodeFavorites(apps)
        assertEquals(apps, decodeFavorites("bad record\n$encoded\n$encoded"))
        assertEquals(apps.reversed(), decodeFavorites(encodeFavorites(apps.reversed())))
    }

    @Test fun unavailableOrDeclinedActionNeverRetries() {
        val calls = mutableListOf<Int>()
        assertFalse(NavigationDispatcher({ false }, { calls.add(it) }).run(Command.Back))
        assertTrue(calls.isEmpty())
        assertFalse(NavigationDispatcher({ true }, { calls.add(it); false }).run(Command.Recents))
        assertEquals(listOf(3), calls)
        assertTrue(NavigationDispatcher({ true }, { calls.add(it) }).run(Command.Back))
        assertEquals(listOf(3, 1), calls)
    }
}
