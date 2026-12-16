package `in`.rahulja.vision202020.ui.text
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import `in`.rahulja.vision202020.domain.timer.BreakKind
import `in`.rahulja.vision202020.domain.timer.PauseReason
import `in`.rahulja.vision202020.domain.timer.TimerStatus
import `in`.rahulja.vision202020.ui.text.TimerPresentation
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class TimerPresentationTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun working(reason: PauseReason = PauseReason.NONE) = TimerStatus.Working(
        remainingSeconds = 1195,
        elapsedSeconds = 5,
        totalSeconds = 1200,
        pauseReason = reason
    )

    private val restBreak = TimerStatus.RestBreak(remainingSeconds = 18, totalSeconds = 20, breakStartedTimestampMs = 1000L)
    private val snoozed = TimerStatus.Snoozed(remainingSeconds = 240, totalSeconds = 300)

    @Test
    fun titleIdle() {
        assertEquals("20-20-20 Ready", TimerPresentation.title(context, TimerStatus.Idle))
    }

    @Test
    fun titleWorking() {
        assertEquals("19:55 remaining", TimerPresentation.title(context, working()))
    }

    @Test
    fun titlePaused() {
        assertEquals("Paused: 19:55", TimerPresentation.title(context, working(PauseReason.MANUAL)))
    }

    @Test
    fun titleBreak() {
        assertEquals("Rest eyes: 18s", TimerPresentation.title(context, restBreak))
    }

    @Test
    fun titleLongBreakUsesFormattedTime() {
        val longBreak = TimerStatus.RestBreak(
            remainingSeconds = 125,
            totalSeconds = 300,
            breakStartedTimestampMs = 1000L,
            kind = BreakKind.LONG
        )
        assertEquals("Long break: 02:05", TimerPresentation.title(context, longBreak))
        assertEquals("Open", TimerPresentation.actionLabel(context, longBreak, strictMode = true))
        assertEquals("Skip", TimerPresentation.actionLabel(context, longBreak, strictMode = false))
    }

    @Test
    fun titleSnoozed() {
        assertEquals("Snoozed: 04:00", TimerPresentation.title(context, snoozed))
    }

    @Test
    fun actionLabelIdle() {
        assertEquals("Start", TimerPresentation.actionLabel(context, TimerStatus.Idle, strictMode = false))
    }

    @Test
    fun actionLabelWorking() {
        assertEquals("Pause", TimerPresentation.actionLabel(context, working(), strictMode = false))
    }

    @Test
    fun actionLabelPaused() {
        assertEquals("Resume", TimerPresentation.actionLabel(context, working(PauseReason.SCREEN_OFF), strictMode = false))
    }

    @Test
    fun actionLabelBreak() {
        assertEquals("Skip", TimerPresentation.actionLabel(context, restBreak, strictMode = false))
    }

    @Test
    fun actionLabelStrictBreakDoesNotPromiseSkip() {
        assertEquals("Open", TimerPresentation.actionLabel(context, restBreak, strictMode = true))
    }

    @Test
    fun actionLabelSnoozed() {
        assertEquals("Rest Now", TimerPresentation.actionLabel(context, snoozed, strictMode = true))
    }
}
