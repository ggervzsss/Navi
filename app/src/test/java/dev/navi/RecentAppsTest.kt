package dev.navi

import androidx.datastore.preferences.core.mutablePreferencesOf
import dev.navi.actions.*
import dev.navi.overlay.*
import dev.navi.preferences.*
import org.junit.Assert.*
import org.junit.Test

class RecentAppsTest {
    private fun shortcut(name: String) = AppShortcut(name, "Launcher", name)

    @Test fun optInDoesNotChangeShortcutsGesturesOrFavorites() {
        val prefs = mutablePreferencesOf(Keys.apps to encodeApps(listOf(shortcut("one"))))
        prefs.putMenu(defaultMenuActions + shortcut("two"), emptyMap())
        val before = prefs.toSettings()
        assertFalse(before.showRecents)
        prefs[Keys.showRecents] = true
        assertEquals(before.copy(showRecents = true), prefs.toSettings())
        prefs[Keys.showRecents] = false
        assertEquals(before, prefs.toSettings())
    }

    @Test fun newestFirstWithOneEntryPerLaunchablePackageAndNoCurrentApp() {
        val events = sequenceOf("old", "a", "b", "c", "d", "current", "e", "a", "home", "navi", "missing", "current")
        val result = recentShortcuts(events, setOf("home", "navi")) { if (it == "missing") null else shortcut(it) }
        assertEquals(listOf("a", "e", "d", "c", "b").map(::shortcut), result)
    }

    @Test fun emptyOrPartialHistoryAndHomeAreSafe() {
        fun apps(vararg names: String) = recentShortcuts(names.asSequence(), setOf("home"), ::shortcut)
        assertTrue(apps().isEmpty())
        assertTrue(apps("only", "only").isEmpty())
        assertEquals(listOf(shortcut("only")), apps("only", "home"))
    }

    @Test fun listMirrorsAndFitsBesideFullFanEvenAtCorners() {
        for ((w, h) in listOf(320 to 640, 360 to 720, 411 to 860, 720 to 320, 640 to 184)) {
            for (y in listOf(28, h / 2, h - 28)) for (right in listOf(false, true)) {
                val hub = MenuPoint(if (right) w - 28 else 28, y)
                val controls = fitMenuSlots(MenuSlots.slots, hub, right, w, h, 26, 60, reserveRecents = true)
                val bounds = fitRecents(w, h, hub, right, controls.values, 5, 1f)
                assertNotNull("${w}x$h y=$y right=$right $controls", bounds)
                val list = requireNotNull(bounds)
                assertTrue(list.top >= 8 && list.top + list.height <= h - 8)
                assertEquals(if (right) 8 else w - 8 - list.width, list.left)
                assertEquals(if (h < 286) 3 else 5, list.count)
                for (point in controls.values) {
                    assertTrue(if (right) point.x - 26 >= list.left + list.width + 8 else point.x + 26 <= list.left - 8)
                }
            }
        }
    }

    @Test fun noEmptySheetAndNoCoveringActionsWhenSpaceRunsOut() {
        val hub = MenuPoint(28, 250)
        assertNull(fitRecents(360, 640, hub, false, emptyList(), 0, 1f))
        assertNull(fitRecents(270, 640, hub, false, listOf(MenuPoint(220, 250)), 5, 1f))
    }
}
