package `in`.rahulja.vision202020.ui

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import `in`.rahulja.vision202020.R
import `in`.rahulja.vision202020.data.UserPreferences
import `in`.rahulja.vision202020.ui.settings.SettingsScreen
import `in`.rahulja.vision202020.ui.theme.VisionTheme
import kotlinx.coroutines.flow.MutableSharedFlow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
class SettingsScreenTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    @Config(qualifiers = "w392dp-h1200dp-port")
    fun strictModeToggleIsLabeledAndTogglesOnce() {
        var strictChanged: Boolean? = null
        var strictCallCount = 0
        val context = ApplicationProvider.getApplicationContext<Context>()
        val label = context.getString(R.string.strict_mode_label)

        composeTestRule.setContent {
            VisionTheme {
                SettingsScreen(
                    preferences = UserPreferences(),
                    onWorkDurationChanged = {},
                    onRestDurationChanged = {},
                    onNaturalBreakChanged = {},
                    onSnoozeChanged = {},
                    onEnforcementModeChanged = {},
                    onStrictModeChanged = {
                        strictChanged = it
                        strictCallCount++
                    },
                    onSoundChanged = {},
                    onVibrationChanged = {},
                    onStartOnBootChanged = {},
                    onAppThemeChanged = {},
                    onBack = {}
                )
            }
        }

        val toggle = composeTestRule.onNode(hasText(label) and isToggleable())
        toggle.assertExists()
        toggle.performScrollTo().performClick()
        assertEquals(1, strictCallCount)
        assertEquals(true, strictChanged)
    }

    @Test
    @Config(qualifiers = "w392dp-h1200dp-port")
    fun preferencesErrorEventShowsSnackbar() {
        val events = MutableSharedFlow<Unit>(extraBufferCapacity = 8)
        val context = ApplicationProvider.getApplicationContext<Context>()
        val message = context.getString(R.string.preferences_error_message)

        composeTestRule.setContent {
            VisionTheme {
                SettingsScreen(
                    preferences = UserPreferences(),
                    onWorkDurationChanged = {},
                    onRestDurationChanged = {},
                    onNaturalBreakChanged = {},
                    onSnoozeChanged = {},
                    onEnforcementModeChanged = {},
                    onStrictModeChanged = {},
                    onSoundChanged = {},
                    onVibrationChanged = {},
                    onStartOnBootChanged = {},
                    onAppThemeChanged = {},
                    onBack = {},
                    preferencesErrorEvents = events
                )
            }
        }

        composeTestRule.onNodeWithText(message).assertDoesNotExist()
        events.tryEmit(Unit)
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText(message).assertIsDisplayed()
    }
}
