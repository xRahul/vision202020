package `in`.rahulja.vision202020.domain.policy

import `in`.rahulja.vision202020.domain.timer.BreakKind
import `in`.rahulja.vision202020.domain.timer.TimerStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BreakActionPolicyTest {

    private val restBreak = TimerStatus.RestBreak(20, 20, 1000L, kind = BreakKind.SHORT)
    private val working = TimerStatus.Working(600, 600, 1200)

    @Test
    fun `only the break screen may complete a strict break`() {
        assertFalse(BreakActionPolicy.canCompleteBreak(strictMode = true, fromBreakUi = false))
        assertTrue(BreakActionPolicy.canCompleteBreak(strictMode = true, fromBreakUi = true))
        assertTrue(BreakActionPolicy.canCompleteBreak(strictMode = false, fromBreakUi = false))
        assertTrue(BreakActionPolicy.canCompleteBreak(strictMode = false, fromBreakUi = true))
    }

    @Test
    fun `one tap complete action mirrors the strict gate`() {
        assertFalse(BreakActionPolicy.showOneTapCompleteAction(strictMode = true))
        assertTrue(BreakActionPolicy.showOneTapCompleteAction(strictMode = false))
    }

    @Test
    fun `skip from the break screen requires loaded preferences`() {
        assertFalse(BreakActionPolicy.canSkipFromBreakScreen(preferencesLoaded = false))
        assertTrue(BreakActionPolicy.canSkipFromBreakScreen(preferencesLoaded = true))
    }

    @Test
    fun `break screen requires hold only in strict mode`() {
        assertTrue(BreakActionPolicy.requiresHoldToSkip(strictMode = true))
        assertFalse(BreakActionPolicy.requiresHoldToSkip(strictMode = false))
    }

    @Test
    fun `tile and widget taps open the break screen only in strict rest breaks`() {
        assertEquals(
            BreakActionPolicy.TapAction.OPEN_BREAK_SCREEN,
            BreakActionPolicy.tapAction(strictMode = true, status = restBreak)
        )
        assertEquals(
            BreakActionPolicy.TapAction.TOGGLE_SERVICE,
            BreakActionPolicy.tapAction(strictMode = false, status = restBreak)
        )
        assertEquals(
            BreakActionPolicy.TapAction.TOGGLE_SERVICE,
            BreakActionPolicy.tapAction(strictMode = true, status = working)
        )
        assertEquals(
            BreakActionPolicy.TapAction.TOGGLE_SERVICE,
            BreakActionPolicy.tapAction(strictMode = true, status = TimerStatus.Idle)
        )
        assertEquals(
            BreakActionPolicy.TapAction.TOGGLE_SERVICE,
            BreakActionPolicy.tapAction(strictMode = true, status = TimerStatus.Snoozed(60, 300, 2000L))
        )
    }
}
