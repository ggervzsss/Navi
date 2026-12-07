package dev.navi

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.navi.setup.SetupActivity
import dev.navi.actions.*
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SetupTest {
    @get:Rule val rule = createAndroidComposeRule<SetupActivity>()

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
                rule.onNode(hasText(gesture.label) and hasText(action.label)).assertExists()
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

    @Test fun editMenuActionsAndReopenSetup() {
        val repo = (rule.activity.application as NaviApp).settings
        val original = runBlocking { repo.settings.first().menuActions }
        fun open() = rule.onNodeWithText("Open menu actions").performScrollTo().performClick()
        val checkbox = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Checkbox)
        fun option(label: String) = rule.onNode(checkbox and hasText(label))
        fun toggle(label: String) = option(label).performScrollTo().performClick()
        try {
            runBlocking { repo.setMenuActions(allMenuActions) }
            open()
            toggle("Select all")
            rule.onNodeWithText("Save").assertIsNotEnabled()
            toggle("Brightness")
            rule.activityRule.scenario.recreate()
            option("Brightness").assertIsOn()
            rule.onNodeWithText("Save").performClick()
            rule.activityRule.scenario.recreate()
            rule.onNodeWithText("1 of 8 selected").performScrollTo().assertIsDisplayed()
            open()
            option("Brightness").assertIsOn()
            toggle("Back")
            rule.onNodeWithText("Save").performClick()
            rule.onNodeWithText("2 of 8 selected").assertExists()
            open()
            toggle("Select all")
            rule.onNodeWithText("Cancel").performClick()
            open()
            option("Media volume").assertIsOff()
            toggle("Select all")
            rule.onNodeWithText("Save").performClick()
            rule.onNodeWithText("8 of 8 selected").assertExists()
        } finally {
            runBlocking { repo.setMenuActions(original) }
        }
    }

    @Test fun dragSwapCancelAndResetMenuLayout() {
        val repo = (rule.activity.application as NaviApp).settings
        val original = runBlocking { repo.settings.first() }
        fun open() = rule.onNodeWithText("Menu layout").performScrollTo().performClick()
        fun spot(label: String) = rule.onNodeWithContentDescription(label)
        fun save() = rule.onNodeWithText("Save").performClick()
        try {
            runBlocking { repo.setMenuActions(allMenuActions); repo.setMenuLayout(emptyMap()) }
            open()
            val volume = spot("Media volume, Highest")
            val empty = spot("Empty spot, Middle")
            val distance = empty.fetchSemanticsNode().boundsInRoot.center - volume.fetchSemanticsNode().boundsInRoot.center
            volume.performTouchInput { swipe(center, center + distance) }
            spot("Media volume, Middle").assertExists()
            spot("Media volume, Middle").performClick()
            spot("Brightness, High").performClick()
            spot("Brightness, Middle").assertExists()
            rule.activityRule.scenario.recreate()
            spot("Media volume, High").assertExists()
            save()
            rule.activityRule.scenario.recreate()
            open()
            spot("Brightness, Middle").assertExists()
            rule.onNodeWithText("Reset to automatic").performScrollTo().performClick()
            rule.onNodeWithText("Cancel").performClick()
            open()
            spot("Brightness, Middle").assertExists()
            rule.onNodeWithText("Reset to automatic").performScrollTo().performClick()
            save()
            rule.onNodeWithText("Automatic").assertExists()
        } finally {
            runBlocking { repo.setMenuActions(original.menuActions); repo.setMenuLayout(original.menuLayout) }
        }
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
