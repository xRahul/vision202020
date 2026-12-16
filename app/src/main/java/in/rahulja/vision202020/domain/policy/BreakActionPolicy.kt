package `in`.rahulja.vision202020.domain.policy

import `in`.rahulja.vision202020.domain.timer.TimerStatus

/**
 * Strict-mode action policy, single owner for every surface: whether a break may be
 * completed/skipped from a given source, and what a tile/widget tap does mid-break.
 */
object BreakActionPolicy {

    enum class TapAction {
        /** Delegate to the timer service toggle (start/pause/resume/complete/trigger). */
        TOGGLE_SERVICE,

        /** Open the break screen instead of skipping (strict mode mid-break). */
        OPEN_BREAK_SCREEN
    }

    /**
     * Completing a break: allowed when strict mode is off, or when the request comes
     * from the break screen itself (after its hold/accessibility confirmation).
     */
    fun canCompleteBreak(strictMode: Boolean, fromBreakUi: Boolean): Boolean = !strictMode || fromBreakUi

    /** The break screen may only skip once preferences have actually loaded (fail-closed). */
    fun canSkipFromBreakScreen(preferencesLoaded: Boolean): Boolean = preferencesLoaded

    /** Notification one-tap actions are only offered when completion is allowed without the break UI. */
    fun showOneTapCompleteAction(strictMode: Boolean): Boolean = canCompleteBreak(strictMode, fromBreakUi = false)

    /** Strict breaks require the two-second hold affordance; non-strict breaks use a plain button. */
    fun requiresHoldToSkip(strictMode: Boolean): Boolean = strictMode

    /** Tile/widget tap: strict mode never skips from a tap; it opens the break screen. */
    fun tapAction(strictMode: Boolean, status: TimerStatus): TapAction = if (strictMode && status is TimerStatus.RestBreak) {
        TapAction.OPEN_BREAK_SCREEN
    } else {
        TapAction.TOGGLE_SERVICE
    }
}
