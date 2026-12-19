package dev.navi

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.navi.setup.SetupActivity
import dev.navi.actions.*
import dev.navi.overlay.ControlPage
import dev.navi.overlay.ControlsPanel
import dev.navi.overlay.dp
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SetupTest {
    @get:Rule val rule = createAndroidComposeRule<SetupActivity>()

    // A saved setting reaches setup from DataStore a moment after the control that saved it closes.
    private fun awaitNode(matcher: SemanticsMatcher) =
        rule.waitUntil(10_000) { rule.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }

    @Test fun recentsLogIsOptionalAndClearCancelsThePendingCheck() {
        val app = rule.activity.application as NaviApp
        val log = app.recentsLog
        val original = runBlocking { app.settings.settings.first() }
        check(!log.enabled.value && log.entries.value.isEmpty())
        fun open() {
            rule.onNodeWithText("Recents log").performScrollTo().performClick()
            awaitNode(hasText("Record Recents attempts"))
        }
        try {
            open()
            if (supportsRecentsRecovery && !app.hasUsageAccess()) {
                rule.onNodeWithText("Retry missed requests").assertIsNotEnabled()
                rule.onNodeWithText("Swipe on second request").assertIsNotEnabled()
                rule.onNodeWithText("Swipe automatically").assertIsOff().assertIsNotEnabled()
            }
            rule.onNodeWithText("Record Recents attempts").assertIsOff().performClick()
            rule.onNodeWithText("Mark a missed attempt").performScrollTo().performClick()
            rule.onNodeWithText("User reported a miss").assertExists()
            rule.activityRule.scenario.recreate()
            awaitNode(hasText("Record Recents attempts") and isOn())
            rule.onNodeWithText("Copy log").assertIsEnabled()
            if (!app.hasUsageAccess()) {
                rule.runOnIdle {
                    val start = System.currentTimeMillis()
                    for (i in 3 downTo 1) log.result("Menu tap", start - i * 100, ActionResult.Accepted)
                }
                rule.waitUntil(5000) {
                    log.entries.value.count { it.endsWith("Menu tap · Android accepted · No usage access") } == 3
                }
                rule.runOnIdle { check(!log.report().contains("interrupted")) }
            }
            rule.runOnIdle {
                log.result("Double tap", System.currentTimeMillis(), ActionResult.Accepted)
            }
            rule.onNodeWithText("Clear").performScrollTo().performClick()
            rule.onNodeWithText("No events yet").assertExists()
            rule.onNodeWithText("Copy log").assertIsNotEnabled()
            Thread.sleep(1800)
            rule.onNodeWithText("No events yet").assertExists()
            rule.onNodeWithText("Record Recents attempts").performScrollTo().performClick()
            rule.runOnIdle { log.record("Disabled") }
            rule.onNodeWithText("No events yet").assertExists()
            rule.onNodeWithContentDescription("Back to setup").performClick()
            assertEquals(original, runBlocking { app.settings.settings.first() })
        } finally {
            rule.runOnIdle { log.enable(false); log.clear() }
        }
    }

    @Test fun recentAppsCanBeDeclinedOrToggledWithoutChangingTheMenu() {
        val repo = (rule.activity.application as NaviApp).settings
        val original = runBlocking { repo.settings.first() }
        fun toggle() = rule.onNodeWithText("Show recent apps").performScrollTo()
        try {
            runBlocking { repo.showRecents(false) }
            awaitNode(hasText("Show recent apps") and isOff())
            toggle().performClick()
            if (!rule.activity.hasUsageAccess()) {
                rule.onNodeWithText("Show recent apps?").assertIsDisplayed()
                rule.onNodeWithText("Cancel").performClick()
                toggle().assertIsOff()
            } else {
                awaitNode(hasText("Show recent apps") and isOn())
                rule.activityRule.scenario.recreate()
                toggle().assertIsOn().performClick()
                awaitNode(hasText("Show recent apps") and isOff())
            }
            val saved = runBlocking { repo.settings.first() }
            assertEquals(false, saved.showRecents)
            assertEquals(original.menuActions, saved.menuActions)
            assertEquals(original.apps, saved.apps)
        } finally {
            runBlocking { repo.showRecents(original.showRecents) }
        }
    }

    @Test fun allGestureAssignmentsPersistAndCanBeCancelled() {
        val repo = (rule.activity.application as NaviApp).settings
        val original = runBlocking { repo.settings.first().gestures }
        val assignments = mapOf(Gesture.SingleTap to NaviAction.Volume, Gesture.DoubleTap to NaviAction.Brightness,
            Gesture.Hold to NaviAction.Lock)
        val radio = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton)
        fun open(gesture: Gesture) = rule.onNodeWithText(gesture.label).performScrollTo().performClick()
        try {
            for ((gesture, action) in assignments) {
                open(gesture)
                rule.onNode(radio and hasText(action.label)).performScrollTo().performClick()
                awaitNode(hasText(gesture.label) and hasText(action.label))
            }
            rule.activityRule.scenario.recreate()
            for ((gesture, action) in assignments) {
                open(gesture)
                rule.onNode(radio and hasText(action.label)).assertIsSelected()
                rule.onNodeWithText("Cancel").performClick()
            }
        } finally {
            runBlocking { original.forEach { (gesture, action) -> repo.assign(gesture, action) } }
        }
    }

    private fun openMenuEditor() = rule.onNodeWithText("Customize menu").performScrollTo().performClick()
    private fun spot(label: String) = rule.onNodeWithContentDescription(label)
    private fun save() = rule.onNodeWithText("Save").performClick()

    @Test fun chooseMenuActionsOnTheLayoutPageAndReopenSetup() {
        val repo = (rule.activity.application as NaviApp).settings
        val original = runBlocking { repo.settings.first() }
        val checkbox = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Checkbox)
        fun option(label: String) = rule.onNode(checkbox and hasText(label))
        fun toggle(label: String) = option(label).performScrollTo().performClick()
        try {
            runBlocking { repo.setMenu(defaultMenuActions, emptyMap()) }
            openMenuEditor()
            // The board follows the choices: an unticked action leaves it at once.
            spot("Notifications, Highest").assertExists()
            for (action in defaultMenuActions) toggle(action.label)
            spot("Notifications, Highest").assertDoesNotExist()
            rule.onNodeWithText("Save").assertIsNotEnabled()
            rule.onNodeWithText("Choose at least one action").assertExists()
            toggle("Brightness")
            spot("Brightness, Near middle").assertExists()
            rule.activityRule.scenario.recreate()
            option("Brightness").assertIsOn()
            save()
            rule.activityRule.scenario.recreate()
            rule.onNodeWithText("1 of 12 shown").performScrollTo().assertIsDisplayed()
            openMenuEditor()
            option("Brightness").assertIsOn()
            toggle("Back")
            save()
            awaitNode(hasText("2 of 12 shown"))
            openMenuEditor()
            toggle("Brightness")
            rule.onNodeWithText("Cancel").performClick()
            openMenuEditor()
            option("Brightness").assertIsOn()
            option("Media volume").assertIsOff()
            for (action in defaultMenuActions - NaviAction.Brightness - NaviAction.Back) toggle(action.label)
            save()
            awaitNode(hasText("11 of 12 shown"))
        } finally {
            runBlocking { repo.setMenu(original.menuActions, original.menuLayout) }
        }
    }

    @Test fun microphoneIsOptionalAndFillsTheLastSpotOnlyAfterSaving() {
        val repo = (rule.activity.application as NaviApp).settings
        val original = runBlocking { repo.settings.first() }
        fun microphone() = rule.onNodeWithText("Microphone").performScrollTo()
        try {
            runBlocking { repo.setMenu(defaultMenuActions, emptyMap()) }
            openMenuEditor()
            microphone().assertIsOff().performClick()
            spot("Microphone, Near middle").assertExists()
            rule.onNodeWithText("Cancel").performClick()
            openMenuEditor()
            microphone().assertIsOff().performClick()
            save()
            awaitNode(hasText("12 of 12 shown"))
            rule.activityRule.scenario.recreate()
            openMenuEditor()
            microphone().assertIsOn().performClick()
            save()
            awaitNode(hasText("11 of 12 shown"))
        } finally {
            runBlocking { repo.setMenu(original.menuActions, original.menuLayout) }
        }
    }

    @Test fun dragSwapCancelAndResetMenuPositions() {
        val repo = (rule.activity.application as NaviApp).settings
        val original = runBlocking { repo.settings.first() }
        try {
            runBlocking { repo.setMenu(defaultMenuActions, emptyMap()) }
            openMenuEditor()
            val volume = spot("Media volume, Middle")
            val empty = spot("Empty spot, Near middle")
            val distance = empty.fetchSemanticsNode().boundsInRoot.center - volume.fetchSemanticsNode().boundsInRoot.center
            volume.performTouchInput { swipe(center, center + distance) }
            spot("Media volume, Near middle").assertExists()
            spot("Media volume, Near middle").performClick()
            spot("Brightness, Lower middle").performClick()
            spot("Brightness, Near middle").assertExists()
            rule.activityRule.scenario.recreate()
            spot("Media volume, Lower middle").assertExists()
            // A choice and a position made on the same page are saved together.
            rule.onNode(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Checkbox) and hasText("Power"))
                .performScrollTo().performClick()
            save()
            rule.waitUntil(10_000) { runBlocking { repo.settings.first() }.let {
                NaviAction.Power !in it.menuActions && it.menuLayout[NaviAction.Brightness] == 7 } }
            rule.activityRule.scenario.recreate()
            awaitNode(hasText("10 of 12 shown"))
            openMenuEditor()
            spot("Brightness, Near middle").assertExists()
            rule.onNodeWithText("Reset positions").performScrollTo().performClick()
            rule.onNodeWithText("Cancel").performClick()
            openMenuEditor()
            spot("Brightness, Near middle").assertExists()
            rule.onNodeWithText("Reset positions").performScrollTo().performClick()
            save()
            rule.waitUntil(10_000) { runBlocking { repo.settings.first() }.menuLayout.isEmpty() }
        } finally {
            runBlocking { repo.setMenu(original.menuActions, original.menuLayout) }
        }
    }

    @Test fun shortcutDraftCanBeMovedSavedCancelledAndRemovedIndependently() {
        val app = rule.activity.application as NaviApp
        val repo = app.settings
        val original = runBlocking { repo.settings.first() }
        val target = app.launcher.list().first { it.packageName == "com.android.settings" }
        val checkbox = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Checkbox)
        fun shortcuts() = rule.onNodeWithText("App shortcuts").performScrollTo().performClick()
        fun done() = rule.onNodeWithContentDescription("Back to menu").performClick()
        fun remove() = rule.onNodeWithContentDescription("Remove ${target.label}").performClick()
        try {
            runBlocking {
                repo.setMenu(defaultMenuActions, emptyMap())
                repo.editApps { listOf(target) }
            }
            openMenuEditor()
            spot("Empty spot, Near middle").assertExists()
            shortcuts()
            rule.onNodeWithText("Search installed apps").performTextInput(target.packageName)
            val match = checkbox and hasText(target.label)
            awaitNode(match)
            rule.onNode(match).assertIsOff().performClick()
            rule.onNodeWithText("Shortcuts · 1 of 1").assertExists()
            rule.onNodeWithText("Menu full.", substring = true).assertExists()
            done()
            spot("${target.label}, Near middle").performClick()
            spot("Media volume, Middle").performClick()
            rule.activityRule.scenario.recreate()
            spot("${target.label}, Middle").assertExists()
            save()
            awaitNode(hasText("11 actions · 1 app"))
            rule.activityRule.scenario.recreate()
            openMenuEditor()
            spot("${target.label}, Middle").assertExists()
            shortcuts()
            remove()
            done()
            rule.onNodeWithText("Cancel").performClick()
            openMenuEditor()
            spot("${target.label}, Middle").assertExists()
            shortcuts()
            remove()
            done()
            save()
            awaitNode(hasText("11 of 12 shown"))
            val saved = runBlocking { repo.settings.first() }
            assertEquals(defaultMenuActions, saved.menuActions)
            assertEquals(listOf(target), saved.apps)
        } finally {
            runBlocking {
                repo.setMenu(original.menuActions, original.menuLayout)
                repo.editApps { original.apps }
            }
        }
    }

    @Test fun appsPanelLoadsAnUncachedShortcutOnFirstRender() {
        val launcher = AppLauncher(rule.activity)
        val item = launcher.list().first()
        val size = rule.activity.dp(48)
        val panel = rule.runOnIdle {
            ControlsPanel(rule.activity, launcher, { listOf(item) }, ControlPage.Apps, {}, {}, {})
        }
        rule.waitUntil(10_000) { launcher.cachedIcon(item, size) != null }
        rule.runOnIdle { panel.appsChanged() }
    }

    @Test fun pickerReleasesCachedIconsAndCanLoadThemAgain() {
        val launcher = (rule.activity.application as NaviApp).launcher
        val item = launcher.list().first()
        rule.onNodeWithText("Choose apps").performScrollTo().performClick()
        awaitNode(hasContentDescription("Back to setup"))
        val size = 55
        org.junit.Assert.assertNotNull(launcher.icon(item, size))
        org.junit.Assert.assertNotNull(launcher.cachedIcon(item, size))
        rule.onNodeWithContentDescription("Back to setup").performClick()
        awaitNode(hasText("Add to Quick Settings"))
        org.junit.Assert.assertNull(launcher.cachedIcon(item, size))
        org.junit.Assert.assertNotNull(launcher.icon(item, size))
        launcher.clearIcons()
    }

    @Test fun setupOffersDisclosureAndLetsUserDecline() {
        rule.onNodeWithText("Enable in Android Settings").performClick()
        rule.onNodeWithText("Allow accessibility access?").assertIsDisplayed()
        rule.onNodeWithText("Cancel").performClick()
        rule.onNodeWithText("Not enabled").assertIsDisplayed()
        rule.onNodeWithText("Gestures").assertExists()
        rule.onNodeWithText("Practice button").performScrollTo().assertIsDisplayed()
    }
}
