package `in`.rahulja.vision202020.domain.policy

import `in`.rahulja.vision202020.domain.settings.TimerRules
import `in`.rahulja.vision202020.domain.timer.BreakKind

/**
 * Pure decisions for applying changed timer rules to a live session: which
 * duration field governs the active break, and how a pending snoozed break is
 * downgraded when long breaks are switched off mid-snooze.
 */
object PreferenceReconciler {

    /** Only the duration matching the active break kind may resize it. */
    fun matchingDurationChanged(kind: BreakKind, previous: TimerRules, updated: TimerRules): Boolean = if (kind.isLong) {
        updated.longBreakDurationMinutes != previous.longBreakDurationMinutes
    } else {
        updated.restDurationSeconds != previous.restDurationSeconds
    }

    /** A snoozed long break becomes a short break when long breaks are disabled. */
    fun snoozedKindAfterUpdate(kind: BreakKind, updated: TimerRules): BreakKind =
        LongBreakPolicy.pendingKind(kind, updated, dueFromWorking = false)
}
