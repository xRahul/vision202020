package `in`.rahulja.vision202020.ui

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import `in`.rahulja.vision202020.R
import `in`.rahulja.vision202020.data.UserPreferences
import `in`.rahulja.vision202020.ui.settings.SettingsScreen
import `in`.rahulja.vision202020.ui.theme.VisionTheme
import kotlinx.coroutines.flow.MutableSharedFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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

    @Test
    @Config(qualifiers = "w392dp-h1200dp-port")
    fun allToggleRowsReflectStateToggleAndAreAtLeast48dp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val changed = mutableMapOf<String, Boolean>()

        composeTestRule.setContent {
            var prefs by remember {
                mutableStateOf(
                    UserPreferences(strictMode = false, soundEnabled = true, vibrationEnabled = false, startOnBoot = true)
                )
            }
            VisionTheme {
                SettingsScreen(
                    preferences = prefs,
                    onWorkDurationChanged = {},
                    onRestDurationChanged = {},
                    onNaturalBreakChanged = {},
                    onSnoozeChanged = {},
                    onEnforcementModeChanged = {},
                    onStrictModeChanged = {
                        changed["strict"] = it
                        prefs = prefs.copy(strictMode = it)
                    },
                    onSoundChanged = {
                        changed["sound"] = it
                        prefs = prefs.copy(soundEnabled = it)
                    },
                    onVibrationChanged = {
                        changed["vibration"] = it
                        prefs = prefs.copy(vibrationEnabled = it)
                    },
                    onStartOnBootChanged = {
                        changed["boot"] = it
                        prefs = prefs.copy(startOnBoot = it)
                    },
                    onAppThemeChanged = {},
                    onBack = {}
                )
            }
        }

        fun toggle(labelRes: Int) = composeTestRule.onNode(hasText(context.getString(labelRes)) and isToggleable())

        val strict = toggle(R.string.strict_mode_label)
        strict.assertExists().assertIsOff()
        strict.performScrollTo().performClick()
        strict.assertIsOn()
        assertEquals(true, changed["strict"])

        val sound = toggle(R.string.sound_label)
        sound.assertExists().assertIsOn()
        sound.performScrollTo().performClick()
        sound.assertIsOff()
        assertEquals(false, changed["sound"])

        val vibration = toggle(R.string.vibration_label)
        vibration.assertExists().assertIsOff()
        vibration.performScrollTo().performClick()
        vibration.assertIsOn()
        assertEquals(true, changed["vibration"])

        val boot = toggle(R.string.start_on_boot_label)
        boot.assertExists().assertIsOn()
        boot.performScrollTo().performClick()
        boot.assertIsOff()
        assertEquals(false, changed["boot"])

        for (row in listOf(strict, sound, vibration, boot)) {
            row.performScrollTo()
            // Test-semantics bounds are in dp.
            val bounds = row.getUnclippedBoundsInRoot()
            val heightDp = bounds.bottom - bounds.top
            assertTrue("toggle row height $heightDp must be at least 48dp", heightDp >= 48.dp)
        }
    }
}
