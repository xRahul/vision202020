package `in`.rahulja.vision202020.domain
import `in`.rahulja.vision202020.domain.ideas.BreakIdeaCatalog
import `in`.rahulja.vision202020.domain.settings.UserPreferences
import `in`.rahulja.vision202020.domain.timer.PauseReason
import `in`.rahulja.vision202020.domain.timer.TimerStatus
import `in`.rahulja.vision202020.domain.timer.VisionTimerEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Characterization of the long-break cycle, snooze carry-over, preference
 * resizing and screen-off rules exactly as shipped (plan §9). These tests pin
 * behavior before any move; refactors must keep them green unchanged in intent.
 */
class CharacterizationEngineTest {

    private var now = 1_000_000L

    private fun prefs(
        longEnabled: Boolean = true,
        interval: Int = 3,
        restSeconds: Int = 20,
        longMinutes: Int = 5,
        naturalMinutes: Int = 5
    ) = UserPreferences(
        workDurationMinutes = 20,
        restDurationSeconds = restSeconds,
        naturalBreakMinutes = naturalMinutes,
        snoozeMinutes = 5,
        longBreaksEnabled = longEnabled,
        longBreakIntervalCycles = interval,
        longBreakDurationMinutes = longMinutes
    )

    private fun engine(p: UserPreferences = prefs()) = VisionTimerEngine(p, timeProvider = { now })

    private fun restBreak(e: VisionTimerEngine): TimerStatus.RestBreak = e.state.value as TimerStatus.RestBreak

    private fun completeShorts(e: VisionTimerEngine, count: Int) {
        repeat(count) {
            e.triggerBreak()
            assertFalse(restBreak(e).isLongBreak)
            e.completeBreak()
        }
    }

    @Test
    fun `third break is long when interval is three and counter resets after it`() {
        val e = engine()
        e.start()
        completeShorts(e, 2)
        assertEquals(2, e.shortBreaksSinceLongBreak)

        e.triggerBreak()
        val long = restBreak(e)
        assertTrue(long.isLongBreak)
        assertEquals(300, long.totalSeconds)
        assertNotNull(long.ideaId)
        assertTrue(BreakIdeaCatalog.longIdea(long.ideaId) != null)

        e.completeBreak()
        assertEquals(0, e.shortBreaksSinceLongBreak)
        e.triggerBreak()
        assertFalse(restBreak(e).isLongBreak)
    }

    @Test
    fun `long breaks never trigger while disabled`() {
        val e = engine(prefs(longEnabled = false))
        e.start()
        completeShorts(e, 5)
        assertEquals(0, e.shortBreaksSinceLongBreak)
        e.triggerBreak()
        val br = restBreak(e)
        assertFalse(br.isLongBreak)
        assertEquals(20, br.totalSeconds)
    }

    @Test
    fun `snooze from working carries a due long break over`() {
        val e = engine()
        e.start()
        completeShorts(e, 2)
        e.snooze(300)
        val snoozed = e.state.value as TimerStatus.Snoozed
        assertTrue(snoozed.isLongBreak)

        now += 300_000L
        e.tickSecond()
        val br = restBreak(e)
        assertTrue(br.isLongBreak)
        assertEquals(300, br.totalSeconds)
    }

    @Test
    fun `snooze from a short rest break stays short`() {
        val e = engine()
        e.start()
        e.triggerBreak()
        e.snooze(120)
        val snoozed = e.state.value as TimerStatus.Snoozed
        assertFalse(snoozed.isLongBreak)
        assertEquals(120, snoozed.totalSeconds)
    }

    @Test
    fun `disabling long breaks converts a snoozed long break to short`() {
        val e = engine()
        e.start()
        completeShorts(e, 2)
        e.triggerBreak()
        assertTrue(restBreak(e).isLongBreak)
        e.snooze(300)
        assertTrue((e.state.value as TimerStatus.Snoozed).isLongBreak)

        e.updatePreferences(prefs(longEnabled = false))
        val snoozed = e.state.value as TimerStatus.Snoozed
        assertFalse(snoozed.isLongBreak)
        assertEquals(0, e.shortBreaksSinceLongBreak)
    }

    @Test
    fun `shrinking the interval clamps the counter into the new range`() {
        val e = engine()
        e.start()
        completeShorts(e, 2)
        e.updatePreferences(prefs(interval = 2))
        assertEquals(1, e.shortBreaksSinceLongBreak)
        e.triggerBreak()
        assertTrue(restBreak(e).isLongBreak)
    }

    @Test
    fun `matching rest duration change resizes an active short break`() {
        val e = engine()
        e.start()
        e.triggerBreak()
        now += 5_000L
        e.updatePreferences(prefs(restSeconds = 30))
        val br = restBreak(e)
        assertEquals(30, br.totalSeconds)
        assertEquals(25, br.remainingSeconds)
    }

    @Test
    fun `non-matching duration change leaves an active short break untouched`() {
        val e = engine()
        e.start()
        e.triggerBreak()
        e.updatePreferences(prefs(longMinutes = 9))
        val br = restBreak(e)
        assertEquals(20, br.totalSeconds)
        assertEquals(20, br.remainingSeconds)
    }

    @Test
    fun `shortening a break past its elapsed time completes it`() {
        val e = engine()
        e.start()
        e.triggerBreak()
        now += 25_000L
        e.updatePreferences(prefs(restSeconds = 15))
        assertTrue(e.state.value is TimerStatus.Working)
    }

    @Test
    fun `stale commands are no-ops while the session is inactive`() {
        val e = engine()
        e.triggerBreak()
        assertEquals(TimerStatus.Idle, e.state.value)
        e.completeBreak()
        assertEquals(TimerStatus.Idle, e.state.value)
        e.snooze(60)
        assertEquals(TimerStatus.Idle, e.state.value)
    }

    @Test
    fun `long screen-off from snoozed counts as rest and restarts work`() {
        val e = engine()
        e.start()
        e.snooze(300)
        e.onScreenOff()
        now += 6 * 60_000L
        e.onScreenOn()
        val working = e.state.value as TimerStatus.Working
        assertEquals(PauseReason.NONE, working.pauseReason)
        assertEquals(1200, working.remainingSeconds)
        assertEquals(0L, e.screenOffAtMs)
    }

    @Test
    fun `manual pause survives a long screen-off`() {
        val e = engine()
        e.start()
        now += 60_000L
        e.tickSecond()
        e.pause()
        e.onScreenOff()
        now += 10 * 60_000L
        e.onScreenOn()
        val working = e.state.value as TimerStatus.Working
        assertEquals(PauseReason.MANUAL, working.pauseReason)
        assertEquals(1140, working.remainingSeconds)
    }

    @Test
    fun `pause and resume preserve the exact remaining time`() {
        val e = engine()
        e.start()
        now += 61_500L
        e.pause()
        val paused = e.state.value as TimerStatus.Working
        assertEquals(1_138_500L, paused.remainingAtPauseMs)
        now += 3_600_000L
        e.resume()
        val resumed = e.state.value as TimerStatus.Working
        assertEquals(1139, resumed.remainingSeconds)
        assertEquals(PauseReason.NONE, resumed.pauseReason)
    }
}
