package dev.navi

import androidx.datastore.preferences.core.mutablePreferencesOf
import dev.navi.actions.*
import dev.navi.overlay.*
import dev.navi.preferences.*
import org.junit.Assert.*
import org.junit.Test

class MenuShortcutTest {
    private val apps = List(12) { AppShortcut("package", "Activity$it", "Name | $it\n✦") }

    @Test fun shortcutsAreExplicitAndIndependentOfTheAppsPanel() {
        val prefs = mutablePreferencesOf(Keys.apps to encodeApps(apps))
        assertEquals(defaultMenuActions, prefs.toSettings().menuActions)
        prefs.putMenu(listOf(apps[3], apps[0]), emptyMap())
        val saved = prefs.toSettings()
        assertEquals(listOf(apps[3], apps[0]), saved.menuActions)
        assertTrue(saved.menuLayout.isEmpty())
        prefs.putMenu(defaultMenuActions, emptyMap())
        assertEquals(defaultMenuActions, prefs.toSettings().menuActions)
        assertEquals(apps, prefs.toSettings().apps)
        assertFalse(Keys.shortcuts in prefs)
    }

    @Test fun firstShortcutFitsWithoutMovingControlsAndCanSwapWithAnyAction() {
        val items = defaultMenuActions + apps.first()
        val layout = MenuSlots.layout(items, emptyMap())
        assertEquals(MenuSlots.defaults.filterKeys { it in defaultMenuActions }, layout.filterKeys { it is NaviAction })
        assertEquals(7, layout[apps.first()])
        val swapped = MenuSlots.move(layout, apps.first(), 8)
        val prefs = mutablePreferencesOf()
        prefs.putMenu(items, swapped)
        assertEquals(swapped, prefs.toSettings().menuLayout)
        assertEquals(7, swapped[NaviAction.Volume])
        prefs.putMenu(items, emptyMap())
        assertTrue(prefs.toSettings().menuLayout.isEmpty())
        assertFalse(Keys.shortcutSlots in prefs)
    }

    @Test fun fullMenuKeepsEachVisibleTargetWhenReplacingActionsWithApps() {
        val prefs = mutablePreferencesOf()
        var saved = MenuSlots.move(MenuSlots.defaults, NaviAction.Home, 7)
        for (count in (1..12) + (11 downTo 1)) {
            val items = defaultMenuActions.take(12 - count) + apps.take(count)
            prefs.putMenu(items, saved)
            val settings = prefs.toSettings()
            assertEquals(items, settings.menuActions)
            assertEquals(MenuSlots.slots.toSet(), settings.menuLayout.values.toSet())
            for (item in items) if (item in saved) assertEquals(saved[item], settings.menuLayout[item])
            saved = settings.menuLayout
        }
    }

    @Test fun malformedOrExcessShortcutRecordsCannotOverflowTheBoard() {
        val prefs = mutablePreferencesOf(Keys.shortcuts to "bad\n" + encodeApps(apps + apps),
            Keys.shortcutSlots to setOf("bad", "${apps.first().id}|999"))
        assertEquals(defaultMenuActions + apps.first(), prefs.toSettings().menuActions)
        assertTrue(prefs.toSettings().menuLayout.isEmpty())
        assertThrows(IllegalArgumentException::class.java) { prefs.putMenu(defaultMenuActions + apps, emptyMap()) }
        assertThrows(IllegalArgumentException::class.java) {
            prefs.putMenu(listOf(apps.first(), apps.first().copy(label = "Renamed")), emptyMap())
        }
    }

    @Test fun allTwelveTargetsFitAtEitherEdgeAndAfterRotation() {
        for ((width, height) in listOf(360 to 720, 720 to 320, 640 to 184)) {
            for (y in listOf(28, height / 2, height - 28)) for (right in listOf(false, true)) {
                val hub = MenuPoint(if (right) width - 28 else 28, y)
                val fitted = fitMenuSlots(MenuSlots.slots, hub, right, width, height, 26, 60)
                assertEquals(12, fitted.size)
                val centers = fitted.values + hub
                for ((index, p) in centers.withIndex()) {
                    assertTrue(p.x in 26..width - 26 && p.y in 26..height - 26)
                    assertTrue(centers.drop(index + 1).none {
                        kotlin.math.abs(it.x - p.x) < 52 && kotlin.math.abs(it.y - p.y) < 52
                    })
                }
            }
        }
    }
}
