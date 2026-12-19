package dev.navi

import dev.navi.preferences.UserSettings
import org.junit.Assert.assertEquals
import org.junit.Test

class TileActionTest {
    private val saved = UserSettings(consent = true)

    @Test fun enabledAccessAlwaysTurnsOffEvenWithAHiddenButton() {
        for (granted in listOf(false, true)) {
            assertEquals(TileAction.Disable, tileAction(saved, true, granted))
            assertEquals(TileAction.Disable, tileAction(saved.copy(showButton = false), true, granted))
        }
    }

    @Test fun firstUseAndManualDisableRequireSetupEvenWithGrant() {
        assertEquals(TileAction.Setup, tileAction(UserSettings(), false, true))
        assertEquals(TileAction.Setup, tileAction(saved, false, true))
    }

    @Test fun restoreRequiresTileOffDisclosureAndCurrentGrant() {
        val off = saved.copy(offFromTile = true)
        assertEquals(TileAction.Restore, tileAction(off, false, true))
        assertEquals(TileAction.Setup, tileAction(off.copy(consent = false), false, true))
        assertEquals(TileAction.Setup, tileAction(off, false, false))
        assertEquals(TileAction.Disable, tileAction(off, true, true))
    }
}
