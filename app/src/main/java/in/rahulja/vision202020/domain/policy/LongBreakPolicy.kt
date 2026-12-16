package `in`.rahulja.vision202020.domain.policy

import `in`.rahulja.vision202020.domain.settings.TimerRules
import `in`.rahulja.vision202020.domain.timer.BreakKind

/**
 * Pure long-break cycle rules: when a long break is due, how the completed-short
 * counter moves, and when completing a break resets the cycle. Single owner for
 * every surface and for the engine.
 */
object LongBreakPolicy {

    fun isDue(rules: TimerRules, shortBreaksSinceLongBreak: Int): Boolean = rules.longBreaksEnabled &&
        shortBreaksSinceLongBreak + 1 >= rules.longBreakIntervalCycles

    /** Counter value that counts a completed short break (capped below the interval). */
    fun countAfterShortCompletion(rules: TimerRules, shortBreaksSinceLongBreak: Int): Int =
        (shortBreaksSinceLongBreak + 1).coerceAtMost(rules.longBreakIntervalCycles - 1)

    /** Counter clamped after a preference change, and cleared while long breaks are off. */
    fun normalizedCount(rules: TimerRules, shortBreaksSinceLongBreak: Int): Int = if (!rules.longBreaksEnabled) {
        0
    } else {
        shortBreaksSinceLongBreak.coerceIn(0, rules.longBreakIntervalCycles - 1)
    }

    /** Completing a long break, or any break while long breaks are off, restarts the cycle. */
    fun resetsCycleOnCompletion(kind: BreakKind, rules: TimerRules): Boolean = kind.isLong || !rules.longBreaksEnabled

    /** The kind a pending (snoozed) break keeps: a due long break survives snooze,
     *  but disabling long breaks downgrades a pending long break to short. */
    fun pendingKind(currentKind: BreakKind?, rules: TimerRules, dueFromWorking: Boolean): BreakKind {
        val pending = currentKind ?: if (dueFromWorking) BreakKind.LONG else BreakKind.SHORT
        return if (pending.isLong && !rules.longBreaksEnabled) BreakKind.SHORT else pending
    }
}
