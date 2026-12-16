package dev.navi

import androidx.datastore.preferences.core.*
import dev.navi.actions.*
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
        assertEquals("Disconnected", state.copy(connected = false).status)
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
    @Test fun chosenAppsRoundTripInOrderWithUnusualLabelsAndMissingRecords() {
        val apps = listOf(AppShortcut("com.example", "com.example.A", "Test | ✦\nA"), AppShortcut("com.example", "com.example.B", "B"))
        val encoded = encodeApps(apps)
        assertEquals(apps, decodeApps("bad record\n$encoded\n$encoded"))
        assertEquals(apps.reversed(), decodeApps(encodeApps(apps.reversed())))
    }

    @Test fun favoritesSavedBeforeTheAppsControlCarryOver() {
        val favorite = AppShortcut("com.example", "com.example.Main", "Example")
        val prefs = mutablePreferencesOf(stringPreferencesKey("ordered_favorites") to encodeApps(listOf(favorite)),
            Keys.gestures.getValue(Gesture.DoubleTap) to "favorites", intPreferencesKey("menu_slot_favorites") to 3)
        val settings = prefs.toSettings()
        assertEquals(listOf(favorite), settings.apps)
        assertEquals(NaviAction.Apps, settings.gestures[Gesture.DoubleTap])
        assertEquals(3, settings.menuLayout[NaviAction.Apps])
    }

    @Test fun stepsMoveOneVolumeLevelOrATenthOfBrightness() {
        val volume = Level(7, 0, 15)
        assertEquals(8, volume.stepped(1))
        assertEquals(6, volume.stepped(-1))
        assertEquals(15, Level(15, 0, 15).stepped(1))
        assertEquals(0, Level(0, 0, 15).stepped(-1))
        val brightness = Level(6, 1, 255)
        assertEquals(31, brightness.stepped(1))
        assertEquals(1, brightness.stepped(-1))
        assertEquals(255, Level(250, 1, 255).stepped(1))
        assertFalse(Level(5, 5, 5).adjustable)
        assertFalse(Level(5, 0, 15, fixed = true).adjustable)
        assertTrue(volume.adjustable)
    }

    @Test fun unknownOrMissingGestureAssignmentsKeepTheirOwnDefaults() {
        val prefs = mutablePreferencesOf(Keys.gestures.getValue(Gesture.Hold) to "retired",
            Keys.gestures.getValue(Gesture.SingleTap) to NaviAction.Power.key)
        val gestures = prefs.toSettings().gestures
        assertEquals(NaviAction.Power, gestures[Gesture.SingleTap])
        assertEquals(NaviAction.Recents, gestures[Gesture.DoubleTap])
        assertEquals(NaviAction.OpenMenu, gestures[Gesture.Hold])
    }

    @Test fun menuSelectionUsesSupportedActionsInFanOrder() {
        val prefs = mutablePreferencesOf(Keys.menuActions to setOf("back", "volume", "open_menu", "unknown"))
        assertEquals(listOf(NaviAction.Back, NaviAction.Volume), prefs.toSettings().menuActions)
        prefs[Keys.menuActions] = setOf("retired")
        assertEquals(defaultMenuActions, prefs.toSettings().menuActions)
        assertEquals(defaultMenuActions, emptyPreferences().toSettings().menuActions)
    }

    @Test fun menuSlotsRepairPartialLayoutsAndSwapWithoutLosingHiddenActions() {
        // Two actions claim one spot. The one earlier in action order keeps it.
        val prefs = mutablePreferencesOf(Keys.slots.getValue(NaviAction.Back) to 7,
            Keys.slots.getValue(NaviAction.Volume) to 7, Keys.slots.getValue(NaviAction.Power) to 99)
        val layout = prefs.toSettings().menuLayout
        assertEquals(7, layout[NaviAction.Back])
        assertEquals(allMenuActions.size, layout.values.toSet().size)
        assertTrue(layout.values.all { it in MenuSlots.slots })
        val previous = layout.getValue(NaviAction.Volume)
        val swapped = MenuSlots.move(layout, NaviAction.Volume, 7)
        assertEquals(previous, swapped[NaviAction.Back])
        assertEquals(7, swapped[NaviAction.Volume])
        assertTrue(emptyPreferences().toSettings().menuLayout.isEmpty())
    }

    @Test fun menuSlotsMirrorAndStayReachableAtCornersAfterRotation() {
        val slots = MenuSlots.defaults.values.toList()
        for ((w, h) in listOf(360 to 720, 720 to 320, 640 to 184)) {
            for (y in listOf(28, h / 2, h - 28)) {
                val left = fitMenuSlots(slots, MenuPoint(28, y), false, w, h, 26, 60)
                val right = fitMenuSlots(slots, MenuPoint(w - 28, y), true, w, h, 26, 60)
                val where = "${w}x$h at y=$y"
                assertEquals(where, slots.toSet(), left.keys)
                assertEquals(where, slots.size, left.values.toSet().size)
                for ((slot, p) in left) {
                    assertEquals(where, MenuPoint(w - p.x, p.y), right[slot])
                    assertTrue("$where: $slot at $p is off screen", p.x in 26..w - 26 && p.y in 26..h - 26)
                    // Twelve controls in a window only 184 dp tall fill a third row of the grid, a little past 310 dp.
                    val reach = if (h < 200) 330L else 310L
                    assertTrue("$where: $slot at $p is out of reach", p.distanceSquared(MenuPoint(28, y)) in 52L * 52..reach * reach)
                    val spot = MenuSlots.spots.first { it.id == slot }
                    val preferred = MenuPoint(28 + spot.inward, y + spot.down)
                    if (preferred.y in 26..h - 26) assertEquals(preferred, p)
                    assertTrue(left.values.none { it != p && kotlin.math.abs(it.x - p.x) < 52 && kotlin.math.abs(it.y - p.y) < 52 })
                }
            }
        }
    }

    @Test fun flickChoosesTheEdgeItWasThrownAt() {
        val bounds = Travel(0, 12, 1000, 2000)
        // A slow release snaps to the nearer edge.
        assertFalse(bounds.snapped(300, 500).right)
        assertFalse(bounds.snapped(300, 500, velocityX = 400f).right)
        // A throw toward the far edge carries the button across. A throw back keeps it.
        assertTrue(bounds.snapped(300, 500, velocityX = 4000f).right)
        assertFalse(bounds.snapped(700, 500, velocityX = -4000f).right)
        assertTrue(bounds.snapped(700, 500, velocityX = -400f).right)
        // Speed alone never tucks the button.
        assertFalse(bounds.snapped(300, 500, velocityX = 9000f).tucked)
    }

    @Test fun edgeSpringCarriesVelocityAndSettlesWithoutOscillating() {
        val spring = EdgeSpring()
        assertEquals(400f, spring.position(0f, 400f, 1000f, 3000f), 0f)
        // Shortly after release it has moved about as far as the finger was already travelling.
        assertEquals(400f + 3000f * .01f, spring.position(.01f, 400f, 1000f, 3000f), 4f)
        // From rest it only ever approaches the edge.
        var last = 400f
        for (step in 1..60) {
            val now = spring.position(step / 100f, 400f, 1000f, 0f)
            assertTrue(now >= last && now <= 1000f)
            last = now
        }
        // Within the snap animation it is at rest, even when thrown away from the edge.
        assertEquals(1000f, spring.position(.6f, 400f, 1000f, 0f), .5f)
        assertEquals(1000f, spring.position(.6f, 400f, 1000f, -6000f), .5f)
        assertEquals(0f, spring.position(.6f, 900f, 0f, 6000f), .5f)
    }

    @Test fun automaticFanOrdersEverySelectionAroundTheHubAndEditorStartsAtTheSameSpots() {
        for (count in 1..defaultMenuActions.size) {
            val actions = defaultMenuActions.takeLast(count)
            val layout = MenuSlots.layout(actions, emptyMap())
            val spots = actions.map { a -> MenuSlots.spots.first { it.id == layout[a] } }
            assertEquals(spots.map { -it.down }, spots.reversed().map { it.down })
            assertEquals(spots.map { it.inward }, spots.reversed().map { it.inward })
            assertTrue(spots.zipWithNext().all { (a, b) -> a.down < b.down })
            assertEquals(layout, MenuSlots.layout(actions, layout))
        }
    }

    @Test fun powerAndScreenActionsUseSystemControls() {
        val ids = mutableListOf<Int>()
        val dispatcher = NavigationDispatcher({ true }, ids::add)
        listOf(NaviAction.Power, NaviAction.Lock, NaviAction.Screenshot, NaviAction.Home, NaviAction.Notifications,
            NaviAction.ControlCenter).forEach { assertTrue(dispatcher.run(it)) }
        assertEquals(listOf(6, 8, 9, 2, 4, 5), ids)
        // Panels and the menu are Navi's own. Android has no global action for them.
        for (action in listOf(NaviAction.Volume, NaviAction.Brightness, NaviAction.Apps, NaviAction.Microphone, NaviAction.OpenMenu))
            assertFalse(dispatcher.run(action))
        assertEquals(6, ids.size)
        assertFalse(NavigationDispatcher({ throw SecurityException() }, ids::add).run(NaviAction.Lock))
    }

    @Test fun unavailableOrDeclinedActionNeverRetries() {
        val calls = mutableListOf<Int>()
        assertFalse(NavigationDispatcher({ false }, { calls.add(it) }).run(NaviAction.Back))
        assertTrue(calls.isEmpty())
        assertFalse(NavigationDispatcher({ true }, { calls.add(it); false }).run(NaviAction.Recents))
        assertEquals(listOf(3), calls)
        assertTrue(NavigationDispatcher({ true }, { calls.add(it) }).run(NaviAction.Back))
        assertEquals(listOf(3, 1), calls)
    }
}
