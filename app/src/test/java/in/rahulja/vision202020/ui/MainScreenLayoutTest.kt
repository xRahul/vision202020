package `in`.rahulja.vision202020.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import `in`.rahulja.vision202020.domain.settings.UserPreferences
import `in`.rahulja.vision202020.domain.timer.TimerStatus
import `in`.rahulja.vision202020.ui.main.MainScreen
import `in`.rahulja.vision202020.ui.theme.VisionTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Layout regression tests for the timer action controls.
 *
 * Runs with NATIVE graphics so Robolectric measures real font metrics. The legacy graphics mode
 * reports one pixel per glyph, which hides squeezed labels instead of catching them.
 */
@OptIn(ExperimentalTextApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MainScreenLayoutTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private var textMeasurer: TextMeasurer? = null
    private var labelLarge: TextStyle = TextStyle.Default

    private fun showWorkingScreen(fontScale: Float = 1f) {
        composeTestRule.setContent {
            val platformDensity = LocalDensity.current
            val scaledDensity = Density(platformDensity.density, fontScale)
            CompositionLocalProvider(LocalDensity provides scaledDensity) {
                VisionTheme {
                    textMeasurer = rememberTextMeasurer()
                    labelLarge = MaterialTheme.typography.labelLarge
                    MainScreen(
                        status = TimerStatus.Working(
                            remainingSeconds = 1100,
                            elapsedSeconds = 100,
                            totalSeconds = 1200
                        ),
                        preferences = UserPreferences(),
                        hasOverlayPermission = true,
                        hasNotificationPermission = true,
                        showFullScreenIntentCard = false,
                        onStart = {},
                        onPause = {},
                        onResume = {},
                        onReset = {},
                        onStop = {},
                        onTriggerBreak = {},
                        onOpenSettings = {},
                        onRequestOverlayPermission = {},
                        onRequestNotificationPermission = {},
                        onRequestFullScreenIntent = {}
                    )
                }
            }
        }
        composeTestRule.waitForIdle()
    }

    private fun assertLabelsFit() {
        val measurer = requireNotNull(textMeasurer)
        composeTestRule.assertLabelFitsOnOneLine(
            "Pause",
            labelLarge.copy(fontWeight = FontWeight.Bold),
            measurer
        )
        composeTestRule.assertLabelFitsOnOneLine(
            "Rest Now",
            labelLarge.copy(fontWeight = FontWeight.SemiBold),
            measurer
        )
    }

    @Test
    @Config(qualifiers = "w392dp-h800dp-port")
    fun actionLabelsFitInPortrait() {
        showWorkingScreen()

        assertLabelsFit()
    }

    @Test
    @Config(qualifiers = "w320dp-h640dp-port")
    fun actionLabelsFitAtCompactWidth() {
        showWorkingScreen()

        assertLabelsFit()
        composeTestRule.assertTouchTargetAtLeast(
            composeTestRule.onNodeWithContentDescription("Reset timer"),
            "Reset timer"
        )
        composeTestRule.assertTouchTargetAtLeast(
            composeTestRule.onNodeWithContentDescription("Stop"),
            "Stop"
        )
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp-port")
    fun actionLabelsFitAtDoubleFontScale() {
        showWorkingScreen(fontScale = 2f)

        assertLabelsFit()
    }

    @Test
    @Config(qualifiers = "w1024dp-h768dp-port")
    fun actionLabelsFitOnExpandedWidth() {
        showWorkingScreen()

        assertLabelsFit()
        composeTestRule.assertTouchTargetAtLeast(
            composeTestRule.onNodeWithText("Pause"),
            "Pause"
        )
    }
}
