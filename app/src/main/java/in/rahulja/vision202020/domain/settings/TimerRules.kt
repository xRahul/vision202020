package `in`.rahulja.vision202020.domain.settings

import `in`.rahulja.vision202020.domain.timer.BreakKind

/**
 * The subset of [UserPreferences] the timer engine actually consumes. Theme,
 * sound, vibration and startup settings never reach the engine.
 */
data class TimerRules(
    val workDurationMinutes: Int = 20,
    val restDurationSeconds: Int = 20,
    val naturalBreakMinutes: Int = 5,
    val snoozeMinutes: Int = 5,
    val longBreaksEnabled: Boolean = false,
    val longBreakIntervalCycles: Int = 3,
    val longBreakDurationMinutes: Int = 5
) {
    val workTotalSeconds: Int get() = workDurationMinutes * 60

    fun breakDurationSeconds(kind: BreakKind): Int = if (kind.isLong) longBreakDurationMinutes * 60 else restDurationSeconds

    companion object {
        fun from(preferences: UserPreferences): TimerRules = TimerRules(
            workDurationMinutes = preferences.workDurationMinutes,
            restDurationSeconds = preferences.restDurationSeconds,
            naturalBreakMinutes = preferences.naturalBreakMinutes,
            snoozeMinutes = preferences.snoozeMinutes,
            longBreaksEnabled = preferences.longBreaksEnabled,
            longBreakIntervalCycles = preferences.longBreakIntervalCycles,
            longBreakDurationMinutes = preferences.longBreakDurationMinutes
        )
    }
}

/** The engine-relevant view of a full preference read model. */
fun UserPreferences.toTimerRules(): TimerRules = TimerRules.from(this)
