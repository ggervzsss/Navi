package dev.navi

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.navi.setup.SetupActivity
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SetupTest {
    @get:Rule val rule = createAndroidComposeRule<SetupActivity>()

    @Test fun setupOffersDisclosureAndLetsUserDecline() {
        rule.onNodeWithText("Enable in Android Settings").performClick()
        rule.onNodeWithText("Allow accessibility access?").assertIsDisplayed()
        rule.onNodeWithText("Cancel").performClick()
        rule.onNodeWithText("Not enabled").assertIsDisplayed()
        rule.onNodeWithText("Gestures").assertExists()
        rule.onNodeWithText("Practice button").performScrollTo().assertIsDisplayed()
    }
}
