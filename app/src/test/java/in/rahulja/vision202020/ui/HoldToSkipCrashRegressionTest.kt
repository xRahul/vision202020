package `in`.rahulja.vision202020.ui
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import `in`.rahulja.vision202020.platform.overlay.OverlayManager
import `in`.rahulja.vision202020.ui.breakui.BreakScreenContent
import `in`.rahulja.vision202020.ui.theme.VisionTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Regression for the strict-mode hold-to-skip crash. When the 2s hold timeout fired, onSkip()
 * disposed the composition from inside the pointer handler while Compose still held the timed-out
 * pointer awaiter. The window's cancel for the disappearing view then resumed that awaiter a second
 * time: "Already resumed, but proposed with update ... PointerEvent".
 *
 * The cancel is dispatched by hand because Robolectric has no ViewRootImpl to synthesize it.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w392dp-h800dp-port")
class HoldToSkipCrashRegressionTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun holdTimeoutThenDisposalMustNotCrash() {
        var skipCount = 0
        var view: View? = null
        var cancelX = 0f
        var cancelY = 0f
        composeRule.setContent {
            view = LocalView.current
            VisionTheme {
                BreakScreenContent(
                    remainingSeconds = 18,
                    totalSeconds = 20,
                    strictMode = true,
                    onSkip = {
                        skipCount++
                        val composeView = view
                        if (composeView != null) {
                            // What the window system does when the break view goes away mid-press.
                            val now = SystemClock.uptimeMillis()
                            composeView.dispatchTouchEvent(
                                MotionEvent.obtain(now, now, MotionEvent.ACTION_CANCEL, cancelX, cancelY, 0)
                            )
                            // Mimic OverlayManager.dismissOverlay(): detach the ComposeView.
                            (composeView.parent as? ViewGroup)?.removeView(composeView)
                        }
                    },
                    onSnooze = {}
                )
            }
        }

        composeRule.mainClock.autoAdvance = false
        val holdNode = composeRule.onNodeWithContentDescription("Hold 2s to Skip")
        val cancelPoint = holdNode.fetchSemanticsNode().boundsInRoot.center
        cancelX = cancelPoint.x
        cancelY = cancelPoint.y
        holdNode.performTouchInput { down(center) }
        composeRule.mainClock.advanceTimeByFrame()
        // The press must be live before the timeout can matter.
        composeRule.onNodeWithText("Keep holding\u2026").assertExists()

        // Hold past the 2s timeout. Pointer input coroutines run on the test scheduler's virtual
        // clock, so advance it instead of sleeping. The progress animation must not auto-advance
        // waitForIdle straight to the timeout.
        composeRule.mainClock.advanceTimeBy(2_100)
        assertEquals("hold must skip exactly once", 1, skipCount)
    }

    @Test
    fun holdShowsProgressOutsideTheButton() {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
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
        composeRule.mainClock.advanceTimeByFrame()
        val progressNode = composeRule.onNodeWithContentDescription("Hold progress")
        progressNode.assertExists()
        assertEquals(0f, progressNode.progressValue())

        composeRule.onNodeWithContentDescription("Hold 2s to Skip")
            .performTouchInput { down(center) }
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.mainClock.advanceTimeBy(600)
        val halfway = progressNode.progressValue()
        assert(halfway > 0f && halfway < 1f) { "expected partial hold progress, got $halfway" }

        composeRule.onNodeWithContentDescription("Hold 2s to Skip")
            .performTouchInput { cancel() }
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.mainClock.advanceTimeBy(50)
        assertEquals(0f, progressNode.progressValue())
    }

    private fun androidx.compose.ui.test.SemanticsNodeInteraction.progressValue(): Float =
        fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo].current
}
