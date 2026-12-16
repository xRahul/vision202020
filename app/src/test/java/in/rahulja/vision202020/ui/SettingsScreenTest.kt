package `in`.rahulja.vision202020.ui

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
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
import `in`.rahulja.vision202020.domain.settings.UserPreferences
import `in`.rahulja.vision202020.domain.settings.VibrationIntensity
import `in`.rahulja.vision202020.ui.settings.SettingsActions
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
                    actions = SettingsActions(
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
                        onVibrationIntensityChanged = {},
                        onStartOnBootChanged = {},
                        onAppThemeChanged = {},
                        onBack = {}
                    )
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
                    actions = SettingsActions(
                        onWorkDurationChanged = {},
                        onRestDurationChanged = {},
                        onNaturalBreakChanged = {},
                        onSnoozeChanged = {},
                        onEnforcementModeChanged = {},
                        onStrictModeChanged = {},
                        onSoundChanged = {},
                        onVibrationIntensityChanged = {},
                        onStartOnBootChanged = {},
                        onAppThemeChanged = {},
                        onBack = {},
                        preferencesErrorEvents = events
                    )
                )
            }
        }

        composeTestRule.onNodeWithText(message).assertDoesNotExist()
        events.tryEmit(Unit)
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText(message).assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w392dp-h1400dp-port")
    fun longBreakOptionsStartOffAndAppearWhenEnabled() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        var enabledChanged: Boolean? = null
        var intervalChanged: Int? = null
        var durationChanged: Int? = null
        var suggestionsChanged: Boolean? = null
        composeTestRule.setContent {
            var prefs by remember { mutableStateOf(UserPreferences()) }
            VisionTheme {
                SettingsScreen(
                    preferences = prefs,
                    actions = SettingsActions(
                        onWorkDurationChanged = {},
                        onRestDurationChanged = {},
                        onNaturalBreakChanged = {},
                        onSnoozeChanged = {},
                        onEnforcementModeChanged = {},
                        onStrictModeChanged = {},
                        onSoundChanged = {},
                        onVibrationIntensityChanged = {},
                        onStartOnBootChanged = {},
                        onAppThemeChanged = {},
                        onLongBreaksEnabledChanged = {
                            enabledChanged = it
                            prefs = prefs.copy(longBreaksEnabled = it)
                        },
                        onLongBreakIntervalChanged = {
                            intervalChanged = it
                            prefs = prefs.copy(longBreakIntervalCycles = it)
                        },
                        onLongBreakDurationChanged = {
                            durationChanged = it
                            prefs = prefs.copy(longBreakDurationMinutes = it)
                        },
                        onBreakSuggestionsChanged = {
                            suggestionsChanged = it
                            prefs = prefs.copy(breakSuggestionsEnabled = it)
                        },
                        onBack = {}
                    )
                )
            }
        }
        val longLabel = context.getString(R.string.long_break_label)
        val longToggle = composeTestRule.onNode(hasText(longLabel) and isToggleable())
        longToggle.performScrollTo().assertIsOff()
        composeTestRule.onNodeWithText(context.getString(R.string.long_break_interval_label)).assertDoesNotExist()
        composeTestRule.onNodeWithText(context.getString(R.string.long_break_duration_label)).assertDoesNotExist()
        val suggestionToggle = composeTestRule.onNode(
            hasText(context.getString(R.string.break_suggestions_label)) and isToggleable()
        )
        suggestionToggle.performScrollTo().assertIsOn()
        suggestionToggle.performClick()
        assertEquals(false, suggestionsChanged)
        suggestionToggle.performScrollTo().performClick()
        longToggle.performScrollTo().performClick()
        assertEquals(true, enabledChanged)
        composeTestRule.onNodeWithText(context.getString(R.string.long_break_interval_label)).performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText(context.getString(R.string.long_break_duration_label)).performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText(context.resources.getQuantityString(R.plurals.long_interval_cycles, 3, 3))
            .performScrollTo()
            .performClick()
        assertEquals(3, intervalChanged)
        composeTestRule.onNodeWithText(context.resources.getQuantityString(R.plurals.long_interval_cycles, 4, 4))
            .performScrollTo()
            .performClick()
        assertEquals(4, intervalChanged)
        assertTrue(durationChanged == null)
    }

    @Test
    @Config(qualifiers = "w392dp-h1200dp-port")
    fun allToggleRowsReflectStateToggleAndAreAtLeast48dp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val changed = mutableMapOf<String, Boolean>()

        composeTestRule.setContent {
            var prefs by remember {
                mutableStateOf(
                    UserPreferences(strictMode = false, soundEnabled = true, startOnBoot = true)
                )
            }
            VisionTheme {
                SettingsScreen(
                    preferences = prefs,
                    actions = SettingsActions(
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
                        onVibrationIntensityChanged = {},
                        onStartOnBootChanged = {
                            changed["boot"] = it
                            prefs = prefs.copy(startOnBoot = it)
                        },
                        onAppThemeChanged = {},
                        onBack = {}
                    )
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

        val boot = toggle(R.string.start_on_boot_label)
        boot.assertExists().assertIsOn()
        boot.performScrollTo().performClick()
        boot.assertIsOff()
        assertEquals(false, changed["boot"])

        for (row in listOf(strict, sound, boot)) {
            row.performScrollTo()
            // Test-semantics bounds are in dp.
            val bounds = row.getUnclippedBoundsInRoot()
            val heightDp = bounds.bottom - bounds.top
            assertTrue("toggle row height $heightDp must be at least 48dp", heightDp >= 48.dp)
        }
    }

    @Test
    @Config(qualifiers = "w392dp-h1200dp-port")
    fun vibrationIntensityChipsSelectAndPreview() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        var changed: VibrationIntensity? = null
        var previewed: VibrationIntensity? = null

        composeTestRule.setContent {
            var prefs by remember { mutableStateOf(UserPreferences()) }
            VisionTheme {
                SettingsScreen(
                    preferences = prefs,
                    actions = SettingsActions(
                        onWorkDurationChanged = {},
                        onRestDurationChanged = {},
                        onNaturalBreakChanged = {},
                        onSnoozeChanged = {},
                        onEnforcementModeChanged = {},
                        onStrictModeChanged = {},
                        onSoundChanged = {},
                        onVibrationIntensityChanged = {
                            changed = it
                            prefs = prefs.copy(vibrationIntensity = it)
                        },
                        onVibrationPreview = { previewed = it },
                        onStartOnBootChanged = {},
                        onAppThemeChanged = {},
                        onBack = {}
                    )
                )
            }
        }

        composeTestRule.onNodeWithText(context.getString(R.string.vibration_medium)).assertIsSelected()
        val low = composeTestRule.onNodeWithText(context.getString(R.string.vibration_low))
        low.performScrollTo().performClick()
        assertEquals(VibrationIntensity.LOW, changed)
        assertEquals(VibrationIntensity.LOW, previewed)
        low.assertIsSelected()

        composeTestRule.onNodeWithText(context.getString(R.string.vibration_off)).performClick()
        assertEquals(VibrationIntensity.OFF, changed)
        assertEquals(VibrationIntensity.OFF, previewed)
    }
}
