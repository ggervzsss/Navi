package dev.navi

import androidx.datastore.preferences.core.*
import dev.navi.actions.NavigationDispatcher
import dev.navi.overlay.*
import dev.navi.preferences.*
import org.junit.Assert.*
import org.junit.Test

class NavigationTest {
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
