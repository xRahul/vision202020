package `in`.rahulja.vision202020.domain.snapshot

import `in`.rahulja.vision202020.domain.timer.TimerStatus

/**
 * Survives process death. Absolute timestamps make restore accurate: the engine
 * recomputes remaining time from the deadline instead of trusting a tick count.
 */
data class SessionSnapshot(
    val status: TimerStatus,
    val isSessionActive: Boolean,
    /** `Settings.Global.BOOT_COUNT` at save time, -1 if unavailable. */
    val bootCount: Int,
    /** elapsedRealtime at screen-off; 0 means the screen is on. */
    val screenOffAtMs: Long,
    val shortBreaksSinceLongBreak: Int = 0,
    val lastShortIdeaId: String? = null,
    val lastLongIdeaId: String? = null
) {
    /** A restored session is only meaningful if it was active and not already Idle. */
    val isResumable: Boolean get() = isSessionActive && status !is TimerStatus.Idle
}
