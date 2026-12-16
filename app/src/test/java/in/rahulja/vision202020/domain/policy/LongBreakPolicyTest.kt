package `in`.rahulja.vision202020.domain.policy

import `in`.rahulja.vision202020.domain.settings.TimerRules
import `in`.rahulja.vision202020.domain.settings.UserPreferences
import `in`.rahulja.vision202020.domain.settings.toTimerRules
import `in`.rahulja.vision202020.domain.timer.BreakKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LongBreakPolicyTest {

    private val rules = TimerRules(
        longBreaksEnabled = true,
        longBreakIntervalCycles = 3,
        restDurationSeconds = 20,
        longBreakDurationMinutes = 5
    )

    @Test
    fun `due only when enabled and the next short completes the interval`() {
        assertFalse(LongBreakPolicy.isDue(rules, 0))
        assertFalse(LongBreakPolicy.isDue(rules, 1))
        assertTrue(LongBreakPolicy.isDue(rules, 2))
        assertFalse(LongBreakPolicy.isDue(rules.copy(longBreaksEnabled = false), 2))
    }

    @Test
    fun `counter normalization clears when disabled and clamps when enabled`() {
        assertEquals(0, LongBreakPolicy.normalizedCount(rules.copy(longBreaksEnabled = false), 2))
        assertEquals(2, LongBreakPolicy.normalizedCount(rules, 2))
        assertEquals(1, LongBreakPolicy.normalizedCount(rules.copy(longBreakIntervalCycles = 2), 2))
        assertEquals(0, LongBreakPolicy.normalizedCount(rules, -3))
    }

    @Test
    fun `completion resets after a long break or while disabled only`() {
        assertTrue(LongBreakPolicy.resetsCycleOnCompletion(BreakKind.LONG, rules))
        assertTrue(LongBreakPolicy.resetsCycleOnCompletion(BreakKind.SHORT, rules.copy(longBreaksEnabled = false)))
        assertFalse(LongBreakPolicy.resetsCycleOnCompletion(BreakKind.SHORT, rules))
        assertEquals(2, LongBreakPolicy.countAfterShortCompletion(rules, 1))
    }

    @Test
    fun `pending kind downgrades a long break when long breaks are disabled`() {
        assertEquals(
            BreakKind.SHORT,
            LongBreakPolicy.pendingKind(BreakKind.LONG, rules.copy(longBreaksEnabled = false), dueFromWorking = false)
        )
        assertEquals(
            BreakKind.LONG,
            LongBreakPolicy.pendingKind(BreakKind.LONG, rules, dueFromWorking = false)
        )
        assertEquals(
            BreakKind.LONG,
            LongBreakPolicy.pendingKind(null, rules, dueFromWorking = true)
        )
        assertEquals(
            BreakKind.SHORT,
            LongBreakPolicy.pendingKind(null, rules, dueFromWorking = false)
        )
    }

    @Test
    fun `timer rules carry only engine inputs from preferences`() {
        val prefs = UserPreferences(
            workDurationMinutes = 25,
            restDurationSeconds = 30,
            naturalBreakMinutes = 7,
            snoozeMinutes = 3,
            longBreaksEnabled = true,
            longBreakIntervalCycles = 4,
            longBreakDurationMinutes = 9,
            strictMode = true
        )
        val mapped = prefs.toTimerRules()
        assertEquals(25, mapped.workDurationMinutes)
        assertEquals(30, mapped.restDurationSeconds)
        assertEquals(7, mapped.naturalBreakMinutes)
        assertEquals(3, mapped.snoozeMinutes)
        assertEquals(true, mapped.longBreaksEnabled)
        assertEquals(4, mapped.longBreakIntervalCycles)
        assertEquals(9, mapped.longBreakDurationMinutes)
        assertEquals(1500, mapped.workTotalSeconds)
        assertEquals(30, mapped.breakDurationSeconds(BreakKind.SHORT))
        assertEquals(540, mapped.breakDurationSeconds(BreakKind.LONG))
    }

    @Test
    fun `break plan factory selects the duration for the kind`() {
        val short = BreakPlanFactory.plan(BreakKind.SHORT, rules, null)
        assertEquals(20, short.durationSeconds)
        val long = BreakPlanFactory.plan(BreakKind.LONG, rules, null)
        assertEquals(300, long.durationSeconds)
    }

    @Test
    fun `reconciler only treats the matching duration change as a resize`() {
        val updated = rules.copy(restDurationSeconds = 45)
        assertTrue(PreferenceReconciler.matchingDurationChanged(BreakKind.SHORT, rules, updated))
        assertFalse(PreferenceReconciler.matchingDurationChanged(BreakKind.LONG, rules, updated))
        val updatedLong = rules.copy(longBreakDurationMinutes = 8)
        assertTrue(PreferenceReconciler.matchingDurationChanged(BreakKind.LONG, rules, updatedLong))
    }
}
