package `in`.rahulja.vision202020.ui
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import `in`.rahulja.vision202020.domain.timer.BreakKind
import `in`.rahulja.vision202020.ui.breakui.BreakScreenContent
import `in`.rahulja.vision202020.ui.theme.VisionTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
class BreakScreenContentTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    @Config(qualifiers = "w392dp-h800dp-port")
    fun testBreakScreenContentRendersInPortrait() {
        var skipped = false
        var snoozed = false

        composeTestRule.setContent {
            VisionTheme {
                BreakScreenContent(
                    remainingSeconds = 15,
                    totalSeconds = 20,
                    strictMode = false,
                    onSkip = { skipped = true },
                    onSnooze = { snoozed = true }
                )
            }
        }

        composeTestRule.onNodeWithText("Rest Your Eyes").assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("15 seconds remaining").assertIsDisplayed()
        composeTestRule.onNodeWithText("Snooze 5m").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("Skip Break").performScrollTo().assertIsDisplayed()

        composeTestRule.onNodeWithText("Skip Break").performClick()
        assertTrue("onSkip should be triggered", skipped)
    }

    @Test
    @Config(qualifiers = "w800dp-h392dp-land")
    fun testBreakScreenContentRendersInLandscape() {
        var snoozed = false

        composeTestRule.setContent {
            VisionTheme {
                BreakScreenContent(
                    remainingSeconds = 12,
                    totalSeconds = 20,
                    strictMode = false,
                    onSkip = {},
                    onSnooze = { snoozed = true }
                )
            }
        }

        composeTestRule.onNodeWithText("Rest Your Eyes").assertIsDisplayed()
        composeTestRule.onNodeWithText("Snooze 5m").assertIsDisplayed()
        composeTestRule.onNodeWithText("Skip Break").assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("15 seconds remaining").assertIsDisplayed()

        composeTestRule.onNodeWithText("Snooze 5m").performClick()
        assertTrue("onSnooze should be triggered", snoozed)
    }

    @Test
    @Config(qualifiers = "w800dp-h392dp-land")
    fun testBreakScreenContentStrictModeInLandscape() {
        composeTestRule.setContent {
            VisionTheme {
                BreakScreenContent(
                    remainingSeconds = 18,
                    totalSeconds = 20,
                    strictMode = true,
                    onSkip = {},
                    onSnooze = {}
                )
            }
        }

        composeTestRule.onNodeWithText("Rest Your Eyes").assertIsDisplayed()
        composeTestRule.onNodeWithText("Snooze 5m").assertIsDisplayed()
        composeTestRule.onNodeWithText("Hold 2s to Skip").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w392dp-h800dp-port")
    fun strictSkipHasAccessibilityAction() {
        var skipped = false
        composeTestRule.setContent {
            VisionTheme {
                BreakScreenContent(
                    remainingSeconds = 18,
                    totalSeconds = 20,
                    strictMode = true,
                    onSkip = { skipped = true },
                    onSnooze = {}
                )
            }
        }

        // The hold-to-skip control is one merged node: label text, content description and a
        // real click action on the SAME node (a plain Box with only a custom action is not a
        // working button for accessibility services).
        composeTestRule.onNode(hasContentDescription("Hold 2s to Skip") and hasClickAction()).assertExists()
        composeTestRule.onNode(hasText("Hold 2s to Skip") and hasClickAction()).assertExists()
        assertEquals(
            1,
            composeTestRule.onAllNodesWithText("Hold 2s to Skip").fetchSemanticsNodes().size
        )
        val node = composeTestRule.onNodeWithContentDescription("Hold 2s to Skip")
        val action = node.fetchSemanticsNode().config[SemanticsActions.CustomActions]
            .single { it.label == "Skip break…" }

        composeTestRule.runOnUiThread { action.action() }
        composeTestRule.waitForIdle()
        assertFalse("opening the confirm must not skip", skipped)
        composeTestRule.onNodeWithText("Skip this break?").assertIsDisplayed()
        composeTestRule.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.PaneTitle)).assertIsFocused()
        assertTrue(
            composeTestRule.onAllNodes(androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(SemanticsProperties.PaneTitle))
                .fetchSemanticsNodes().any { it.config[SemanticsProperties.PaneTitle] == "Skip this break?" }
        )

        composeTestRule.onNodeWithText("Keep resting").performClick()
        assertFalse("cancel must not skip", skipped)
        composeTestRule.onNodeWithText("Skip this break?").assertDoesNotExist()

        composeTestRule.runOnUiThread { action.action() }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Skip").performClick()
        assertTrue("confirming must call onSkip", skipped)
    }

    @Test
    @Config(qualifiers = "w392dp-h800dp-port")
    fun shortBreakShowsSuggestionOnlyWhenEnabled() {
        composeTestRule.setContent {
            VisionTheme {
                BreakScreenContent(
                    remainingSeconds = 15,
                    totalSeconds = 20,
                    suggestionText = "Find the farthest thing you can see.",
                    showSuggestion = true,
                    onSkip = {},
                    onSnooze = {}
                )
            }
        }
        composeTestRule.onNodeWithText("Find the farthest thing you can see.").assertIsDisplayed()
        composeTestRule.onNodeWithText("Rest Your Eyes").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w392dp-h800dp-port")
    fun shortBreakHidesSuggestionWhenDisabled() {
        composeTestRule.setContent {
            VisionTheme {
                BreakScreenContent(
                    remainingSeconds = 15,
                    totalSeconds = 20,
                    suggestionText = "Find the farthest thing you can see.",
                    showSuggestion = false,
                    onSkip = {},
                    onSnooze = {}
                )
            }
        }
        composeTestRule.onNodeWithText("Find the farthest thing you can see.").assertDoesNotExist()
        composeTestRule.onNodeWithText("Rest Your Eyes").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w392dp-h620dp-port")
    fun longBreakShowsTitleBodyAndFormattedCountdown() {
        composeTestRule.setContent {
            VisionTheme {
                BreakScreenContent(
                    remainingSeconds = 125,
                    totalSeconds = 300,
                    kind = BreakKind.LONG,
                    suggestionTitle = "Look far",
                    suggestionText = "Find the farthest point you can see and let your eyes rest there.",
                    showSuggestion = true,
                    onSkip = {},
                    onSnooze = {}
                )
            }
        }
        composeTestRule.onNodeWithText("Long Break").assertIsDisplayed()
        composeTestRule.onNodeWithText("Look far").assertIsDisplayed()
        composeTestRule.onNodeWithText("Find the farthest point you can see and let your eyes rest there.")
            .assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("2 minutes 5 seconds remaining").assertIsDisplayed()
        composeTestRule.onNodeWithText("Snooze 5m").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("Skip Break").performScrollTo().assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w800dp-h392dp-land")
    fun longBreakShowsFallbackWhenSuggestionsDisabled() {
        composeTestRule.setContent {
            VisionTheme {
                BreakScreenContent(
                    remainingSeconds = 300,
                    totalSeconds = 300,
                    kind = BreakKind.LONG,
                    suggestionTitle = "Look far",
                    suggestionText = "Find the farthest point you can see.",
                    showSuggestion = false,
                    onSkip = {},
                    onSnooze = {}
                )
            }
        }
        composeTestRule.onNodeWithText("Long Break").assertIsDisplayed()
        composeTestRule.onNodeWithText("Rest your eyes and look into the distance.").assertIsDisplayed()
        composeTestRule.onNodeWithText("Look far").assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "w392dp-h800dp-port")
    fun countdownIsPoliteLiveRegion() {
        var remaining by mutableIntStateOf(15)
        composeTestRule.setContent {
            VisionTheme {
                BreakScreenContent(
                    remainingSeconds = remaining,
                    totalSeconds = 20,
                    strictMode = false,
                    onSkip = {},
                    onSnooze = {}
                )
            }
        }

        composeTestRule.onNodeWithText("15").assertDoesNotExist()
        // Content description AND polite live region on the SAME countdown node.
        val polite = SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite)
        composeTestRule.onNode(hasContentDescription("15 seconds remaining") and polite).assertExists()
        // Same 5-second bucket: no new announcement text.
        remaining = 14
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("14").assertDoesNotExist()
        composeTestRule.onNodeWithContentDescription("15 seconds remaining").assertExists()
        remaining = 10
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithContentDescription("10 seconds remaining").assertExists()
    }
}
