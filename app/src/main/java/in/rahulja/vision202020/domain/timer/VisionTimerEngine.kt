package `in`.rahulja.vision202020.domain.timer

import android.os.SystemClock
import `in`.rahulja.vision202020.domain.ideas.BreakIdeaPicker
import `in`.rahulja.vision202020.domain.settings.UserPreferences
import `in`.rahulja.vision202020.domain.snapshot.SessionSnapshot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Clock-based 20-20-20 state machine.
 *
 * Every running state stores an absolute deadline, so a late or missed tick (Doze,
 * main-thread jank, process death) cannot stretch the session. Ticks only translate
 * the deadline into display values. All timestamps are `SystemClock.elapsedRealtime()`
 * milliseconds, so wall-clock changes (NTP, manual, time zone) cannot move a deadline.
 */
class VisionTimerEngine(
    private var prefs: UserPreferences,
    private val timeProvider: () -> Long = { SystemClock.elapsedRealtime() },
    private val ideaPicker: BreakIdeaPicker = BreakIdeaPicker()
) {
    private val _state = MutableStateFlow<TimerStatus>(TimerStatus.Idle)
    val state: StateFlow<TimerStatus> = _state.asStateFlow()

    private var _isSessionActive: Boolean = false
    val isSessionActive: Boolean get() = _isSessionActive

    var onBreakCompleted: ((audible: Boolean) -> Unit)? = null

    private var screenOffTimestampMs: Long = 0L

    /** elapsedRealtime at the last screen-off, or 0 while the screen is on. */
    val screenOffAtMs: Long get() = screenOffTimestampMs

    private var shortBreakCount: Int = 0

    /** Completed short breaks since the last long break; always in `0 until interval`. */
    val shortBreaksSinceLongBreak: Int get() = shortBreakCount
    val lastShortIdeaId: String? get() = ideaPicker.lastShortIdeaId
    val lastLongIdeaId: String? get() = ideaPicker.lastLongIdeaId

    fun start() {
        _isSessionActive = true
        screenOffTimestampMs = 0L
        resetLongCycle()
        _state.value = freshWorking(PauseReason.NONE)
    }

    /** Restart the current cycle without ending the session. */
    fun reset() {
        if (!_isSessionActive) return
        resetLongCycle()
        _state.value = freshWorking(PauseReason.NONE)
    }

    fun restore(snapshot: SessionSnapshot) {
        _isSessionActive = snapshot.isSessionActive
        screenOffTimestampMs = snapshot.screenOffAtMs
        shortBreakCount = snapshot.shortBreaksSinceLongBreak
        ideaPicker.restoreLastShortIdeaId(snapshot.lastShortIdeaId)
        ideaPicker.restoreLastLongIdeaId(snapshot.lastLongIdeaId)
        _state.value = snapshot.status
    }

    fun pause() {
        val current = _state.value
        if (current is TimerStatus.Working && !current.isScreenPaused) {
            _state.value = current.copy(
                pauseReason = PauseReason.MANUAL,
                remainingAtPauseMs = (current.deadlineTimestampMs - timeProvider()).coerceAtLeast(0L)
            )
        }
    }

    fun resume() {
        val current = _state.value
        if (current is TimerStatus.Working && current.isScreenPaused) {
            val remainingMs = current.remainingAtPauseMs.coerceAtLeast(0L)
            val remainingSeconds = ceilSeconds(remainingMs)
            _state.value = current.copy(
                pauseReason = PauseReason.NONE,
                deadlineTimestampMs = timeProvider() + remainingMs,
                remainingAtPauseMs = 0L,
                remainingSeconds = remainingSeconds,
                elapsedSeconds = (current.totalSeconds - remainingSeconds).coerceAtLeast(0)
            )
        }
    }

    fun stop() {
        _isSessionActive = false
        screenOffTimestampMs = 0L
        resetLongCycle()
        _state.value = TimerStatus.Idle
    }

    /**
     * Applies preferences and returns true when the snapshot-visible state (status or
     * long-break counter) changed and should be persisted.
     */
    fun updatePreferences(newPrefs: UserPreferences): Boolean {
        val workDurationChanged = newPrefs.workDurationMinutes != prefs.workDurationMinutes
        val restDurationChanged = newPrefs.restDurationSeconds != prefs.restDurationSeconds
        val longDurationChanged = newPrefs.longBreakDurationMinutes != prefs.longBreakDurationMinutes
        val stateBefore = _state.value
        val counterBefore = shortBreakCount
        prefs = newPrefs
        normalizeLongCycle()

        when (val current = _state.value) {
            is TimerStatus.Working -> {
                if (!workDurationChanged) return shortBreakCount != counterBefore || _state.value != stateBefore
                val newTotalSec = workTotalSeconds()
                // Derive elapsed from the deadline, never from a possibly stale tick count.
                val remainingMsNow = if (current.isScreenPaused) {
                    current.remainingAtPauseMs
                } else {
                    (current.deadlineTimestampMs - timeProvider()).coerceAtLeast(0L)
                }
                val elapsedSec = (current.totalSeconds - ceilSeconds(remainingMsNow)).coerceAtLeast(0)
                if (elapsedSec >= newTotalSec) {
                    triggerBreak()
                } else {
                    val newRemaining = newTotalSec - elapsedSec
                    _state.value = if (current.isScreenPaused) {
                        current.copy(
                            remainingSeconds = newRemaining,
                            elapsedSeconds = elapsedSec,
                            totalSeconds = newTotalSec,
                            remainingAtPauseMs = newRemaining * 1000L
                        )
                    } else {
                        current.copy(
                            remainingSeconds = newRemaining,
                            elapsedSeconds = elapsedSec,
                            totalSeconds = newTotalSec,
                            deadlineTimestampMs = timeProvider() + newRemaining * 1000L
                        )
                    }
                }
            }

            is TimerStatus.RestBreak -> {
                val matchingDurationChanged = if (current.isLongBreak) longDurationChanged else restDurationChanged
                if (!matchingDurationChanged) return shortBreakCount != counterBefore || _state.value != stateBefore
                // Keep the break anchored to its start so shortening it can end it now.
                val newTotalSec = if (current.isLongBreak) {
                    newPrefs.longBreakDurationMinutes * 60
                } else {
                    newPrefs.restDurationSeconds
                }
                val elapsedSec = ((timeProvider() - current.breakStartedTimestampMs) / 1000L).toInt()
                val newRemaining = (newTotalSec - elapsedSec).coerceAtLeast(0)
                if (newRemaining <= 0) {
                    completeBreak()
                } else {
                    _state.value = current.copy(
                        remainingSeconds = newRemaining,
                        totalSeconds = newTotalSec
                    )
                }
            }

            is TimerStatus.Snoozed -> {
                if (!newPrefs.longBreaksEnabled && current.isLongBreak) {
                    _state.value = current.copy(isLongBreak = false)
                }
            }

            else -> Unit
        }
        return shortBreakCount != counterBefore || _state.value != stateBefore
    }

    fun onScreenOff() {
        // A duplicate broadcast or a restore while the screen is off must not reset the off-duration.
        if (screenOffTimestampMs == 0L) screenOffTimestampMs = timeProvider()
        val current = _state.value
        if (current is TimerStatus.Working && !current.isScreenPaused) {
            _state.value = current.copy(
                pauseReason = PauseReason.SCREEN_OFF,
                remainingAtPauseMs = (current.deadlineTimestampMs - timeProvider()).coerceAtLeast(0L)
            )
        }
    }

    fun onScreenOn() {
        val wasOff = screenOffTimestampMs > 0L
        // A restored screen-off time in the future must not yield a negative duration.
        val offDurationMs = if (wasOff) (timeProvider() - screenOffTimestampMs).coerceAtLeast(0L) else 0L
        val naturalBreakThresholdMs = prefs.naturalBreakMinutes * 60 * 1000L
        screenOffTimestampMs = 0L

        if (!_isSessionActive) return

        when (val current = _state.value) {
            is TimerStatus.RestBreak, is TimerStatus.Snoozed -> {
                if (current is TimerStatus.Snoozed && wasOff && offDurationMs >= naturalBreakThresholdMs) {
                    // Long enough away counts as rest, same as from Working.
                    resetLongCycle()
                    _state.value = freshWorking(PauseReason.NONE)
                } else {
                    // Break/snooze countdown advances while the screen is off. A break that
                    // ended meanwhile completes silently: the user is only now looking.
                    advance(audible = false)
                }
            }

            is TimerStatus.Working -> {
                if (wasOff && offDurationMs >= naturalBreakThresholdMs) {
                    // A natural break restarts the cycle, but an explicit user pause keeps
                    // its exact position: only screen-off pausing is auto-managed.
                    if (current.pauseReason != PauseReason.MANUAL) {
                        resetLongCycle()
                        _state.value = freshWorking(PauseReason.NONE)
                    }
                } else if (current.pauseReason == PauseReason.SCREEN_OFF) {
                    resume()
                }
                // Manual pause is preserved: only the user can clear it.
            }

            is TimerStatus.Idle -> {
                resetLongCycle()
                _state.value = freshWorking(PauseReason.NONE)
            }
        }
    }

    fun snooze(durationSeconds: Int = prefs.snoozeMinutes * 60) {
        if (!_isSessionActive) return
        val seconds = durationSeconds.coerceAtLeast(1)
        val pendingLongBreak = when (val current = _state.value) {
            is TimerStatus.RestBreak -> current.isLongBreak
            is TimerStatus.Snoozed -> current.isLongBreak
            is TimerStatus.Working -> isLongBreakDue()
            is TimerStatus.Idle -> false
        } && prefs.longBreaksEnabled
        _state.value = TimerStatus.Snoozed(
            remainingSeconds = seconds,
            totalSeconds = seconds,
            deadlineTimestampMs = timeProvider() + seconds * 1000L,
            isLongBreak = pendingLongBreak
        )
    }

    fun completeBreak() = completeBreak(audible = true)

    private fun completeBreak(audible: Boolean) {
        // Stale notification actions must not start a session out of nothing.
        if (!_isSessionActive) return
        val completedBreak = _state.value as? TimerStatus.RestBreak
        if (completedBreak != null) {
            if (completedBreak.isLongBreak || !prefs.longBreaksEnabled) {
                resetLongCycle()
            } else {
                shortBreakCount = (shortBreakCount + 1).coerceAtMost(prefs.longBreakIntervalCycles - 1)
            }
        }
        val isScreenCurrentlyOff = screenOffTimestampMs > 0L
        _state.value = freshWorking(
            if (isScreenCurrentlyOff) PauseReason.SCREEN_OFF else PauseReason.NONE
        )
        onBreakCompleted?.invoke(audible)
    }

    fun triggerBreak() {
        if (!_isSessionActive) return
        val current = _state.value
        val isLongBreak = if (current is TimerStatus.Snoozed) {
            current.isLongBreak && prefs.longBreaksEnabled
        } else {
            isLongBreakDue()
        }
        val seconds = if (isLongBreak) prefs.longBreakDurationMinutes * 60 else prefs.restDurationSeconds
        val ideaId = if (isLongBreak) ideaPicker.nextLong() else ideaPicker.nextShort()
        _state.value = TimerStatus.RestBreak(
            remainingSeconds = seconds,
            totalSeconds = seconds,
            breakStartedTimestampMs = timeProvider(),
            isLongBreak = isLongBreak,
            ideaId = ideaId
        )
    }

    fun tickSecond() = advance(audible = true)

    private fun advance(audible: Boolean) {
        val now = timeProvider()
        when (val current = _state.value) {
            is TimerStatus.Working -> {
                if (current.pauseReason != PauseReason.NONE) return
                val remainingMs = current.deadlineTimestampMs - now
                if (remainingMs <= 0L) {
                    triggerBreak()
                } else {
                    val remainingSeconds = ceilSeconds(remainingMs)
                    val elapsedSeconds = (current.totalSeconds - remainingSeconds).coerceAtLeast(0)
                    if (remainingSeconds != current.remainingSeconds || elapsedSeconds != current.elapsedSeconds) {
                        _state.value = current.copy(
                            remainingSeconds = remainingSeconds,
                            elapsedSeconds = elapsedSeconds
                        )
                    }
                }
            }

            is TimerStatus.RestBreak -> {
                val elapsedSec = ((now - current.breakStartedTimestampMs) / 1000L).toInt()
                val newRemaining = (current.totalSeconds - elapsedSec).coerceAtLeast(0)
                if (newRemaining <= 0) {
                    completeBreak(audible)
                } else if (newRemaining != current.remainingSeconds) {
                    _state.value = current.copy(remainingSeconds = newRemaining)
                }
            }

            is TimerStatus.Snoozed -> {
                val remainingMs = current.deadlineTimestampMs - now
                if (remainingMs <= 0L) {
                    triggerBreak()
                } else {
                    val remainingSeconds = ceilSeconds(remainingMs)
                    if (remainingSeconds != current.remainingSeconds) {
                        _state.value = current.copy(remainingSeconds = remainingSeconds)
                    }
                }
            }

            is TimerStatus.Idle -> Unit
        }
    }

    private fun workTotalSeconds(): Int = prefs.workDurationMinutes * 60

    private fun freshWorking(pauseReason: PauseReason): TimerStatus.Working {
        val totalSec = workTotalSeconds()
        return if (pauseReason == PauseReason.NONE) {
            TimerStatus.Working(
                remainingSeconds = totalSec,
                elapsedSeconds = 0,
                totalSeconds = totalSec,
                pauseReason = PauseReason.NONE,
                deadlineTimestampMs = timeProvider() + totalSec * 1000L
            )
        } else {
            TimerStatus.Working(
                remainingSeconds = totalSec,
                elapsedSeconds = 0,
                totalSeconds = totalSec,
                pauseReason = pauseReason,
                remainingAtPauseMs = totalSec * 1000L
            )
        }
    }

    private fun isLongBreakDue(): Boolean = prefs.longBreaksEnabled && shortBreakCount + 1 >= prefs.longBreakIntervalCycles

    private fun resetLongCycle() {
        shortBreakCount = 0
    }

    private fun normalizeLongCycle() {
        shortBreakCount = if (!prefs.longBreaksEnabled) {
            0
        } else {
            shortBreakCount.coerceIn(0, prefs.longBreakIntervalCycles - 1)
        }
    }

    private fun ceilSeconds(ms: Long): Int = ((ms + 999L) / 1000L).toInt()
}
