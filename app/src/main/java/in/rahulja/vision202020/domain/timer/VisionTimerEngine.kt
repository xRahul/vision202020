package `in`.rahulja.vision202020.domain.timer

import `in`.rahulja.vision202020.domain.ideas.BreakIdeaDeck
import `in`.rahulja.vision202020.domain.ideas.BreakIdeaId
import `in`.rahulja.vision202020.domain.policy.BreakPlanFactory
import `in`.rahulja.vision202020.domain.policy.LongBreakPolicy
import `in`.rahulja.vision202020.domain.policy.PreferenceReconciler
import `in`.rahulja.vision202020.domain.settings.TimerRules
import `in`.rahulja.vision202020.domain.settings.UserPreferences
import `in`.rahulja.vision202020.domain.settings.toTimerRules
import `in`.rahulja.vision202020.domain.snapshot.SessionSnapshot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Clock-based 20-20-20 state machine.
 *
 * Every running state stores an absolute deadline, so a late or missed tick (Doze,
 * main-thread jank, process death) cannot stretch the session. Ticks only translate
 * the deadline into display values. All timestamps are monotonic-clock
 * (`SystemClock.elapsedRealtime()` at the platform boundary) milliseconds, so
 * wall-clock changes (NTP, manual, time zone) cannot move a deadline.
 *
 * The engine is pure Kotlin: it consumes [TimerRules] and an injected monotonic
 * [timeProvider]; long-break counting, preference reconciliation and break-plan
 * selection live in `domain.policy`.
 */
class VisionTimerEngine(
    private var rules: TimerRules,
    private val timeProvider: () -> Long,
    private val ideaDeck: BreakIdeaDeck = BreakIdeaDeck()
) {
    constructor(
        preferences: UserPreferences,
        timeProvider: () -> Long,
        ideaDeck: BreakIdeaDeck = BreakIdeaDeck()
    ) : this(preferences.toTimerRules(), timeProvider, ideaDeck)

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
    val lastShortIdeaId: BreakIdeaId? get() = ideaDeck.lastShortIdeaId
    val lastLongIdeaId: BreakIdeaId? get() = ideaDeck.lastLongIdeaId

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
        ideaDeck.restoreLastShortIdeaId(snapshot.lastShortIdeaId)
        ideaDeck.restoreLastLongIdeaId(snapshot.lastLongIdeaId)
        _state.value = snapshot.status.refreshedFromClock(timeProvider())
    }

    /** Settles deadlines that expired while the process was dead using the restored rules. */
    fun reconcileRestoredState() = advance(audible = false)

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
    fun updatePreferences(newPrefs: UserPreferences): Boolean = updateRules(newPrefs.toTimerRules())

    /**
     * Applies new rules and returns true when the snapshot-visible state (status or
     * long-break counter) changed and should be persisted.
     */
    fun updateRules(newRules: TimerRules): Boolean {
        val workDurationChanged = newRules.workDurationMinutes != rules.workDurationMinutes
        val stateBefore = _state.value
        val counterBefore = shortBreakCount
        val previousRules = rules
        rules = newRules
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
                val matchingDurationChanged =
                    PreferenceReconciler.matchingDurationChanged(current.kind, previousRules, newRules)
                if (!matchingDurationChanged) return shortBreakCount != counterBefore || _state.value != stateBefore
                // Keep the break anchored to its start so shortening it can end it now.
                val newTotalSec = newRules.breakDurationSeconds(current.kind)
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
                val updatedKind = PreferenceReconciler.snoozedKindAfterUpdate(current.kind, newRules)
                if (updatedKind != current.kind) {
                    _state.value = current.copy(kind = updatedKind)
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
        val naturalBreakThresholdMs = rules.naturalBreakMinutes * 60 * 1000L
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

    fun snooze(durationSeconds: Int = rules.snoozeMinutes * 60) {
        if (!_isSessionActive) return
        val seconds = durationSeconds.coerceAtLeast(1)
        val pendingKind = when (val current = _state.value) {
            is TimerStatus.RestBreak -> LongBreakPolicy.pendingKind(current.kind, rules, dueFromWorking = false)

            is TimerStatus.Snoozed -> LongBreakPolicy.pendingKind(current.kind, rules, dueFromWorking = false)

            is TimerStatus.Working -> LongBreakPolicy.pendingKind(
                currentKind = null,
                rules = rules,
                dueFromWorking = LongBreakPolicy.isDue(rules, shortBreakCount)
            )

            is TimerStatus.Idle -> BreakKind.SHORT
        }
        _state.value = TimerStatus.Snoozed(
            remainingSeconds = seconds,
            totalSeconds = seconds,
            deadlineTimestampMs = timeProvider() + seconds * 1000L,
            kind = pendingKind
        )
    }

    fun completeBreak() = completeBreak(audible = true)

    private fun completeBreak(audible: Boolean) {
        // Stale notification actions must not start a session out of nothing.
        if (!_isSessionActive) return
        val completedBreak = _state.value as? TimerStatus.RestBreak
        if (completedBreak != null) {
            if (LongBreakPolicy.resetsCycleOnCompletion(completedBreak.kind, rules)) {
                resetLongCycle()
            } else {
                shortBreakCount = LongBreakPolicy.countAfterShortCompletion(rules, shortBreakCount)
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
        val kind = if (current is TimerStatus.Snoozed) {
            LongBreakPolicy.pendingKind(current.kind, rules, dueFromWorking = false)
        } else if (LongBreakPolicy.isDue(rules, shortBreakCount)) {
            BreakKind.LONG
        } else {
            BreakKind.SHORT
        }
        val ideaId = if (kind.isLong) ideaDeck.nextLong() else ideaDeck.nextShort()
        val plan = BreakPlanFactory.plan(kind, rules, ideaId)
        _state.value = TimerStatus.RestBreak(
            remainingSeconds = plan.durationSeconds,
            totalSeconds = plan.durationSeconds,
            breakStartedTimestampMs = timeProvider(),
            kind = plan.kind,
            ideaId = plan.ideaId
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

    private fun TimerStatus.refreshedFromClock(now: Long): TimerStatus = when (this) {
        is TimerStatus.Working -> {
            if (pauseReason != PauseReason.NONE) {
                this
            } else {
                val remainingMs = (deadlineTimestampMs - now).coerceAtLeast(0L)
                val remaining = ceilSeconds(remainingMs).coerceAtMost(totalSeconds)
                val elapsed = (totalSeconds - remaining).coerceAtLeast(0)
                if (remaining != remainingSeconds || elapsed != elapsedSeconds) {
                    copy(remainingSeconds = remaining, elapsedSeconds = elapsed)
                } else {
                    this
                }
            }
        }

        is TimerStatus.RestBreak -> {
            val elapsedSec = ((now - breakStartedTimestampMs) / 1000L).coerceAtLeast(0L).toInt()
            val remaining = (totalSeconds - elapsedSec).coerceAtLeast(0)
            if (remaining != remainingSeconds) copy(remainingSeconds = remaining) else this
        }

        is TimerStatus.Snoozed -> {
            val remainingMs = (deadlineTimestampMs - now).coerceAtLeast(0L)
            val remaining = ceilSeconds(remainingMs).coerceAtMost(totalSeconds)
            if (remaining != remainingSeconds) copy(remainingSeconds = remaining) else this
        }

        is TimerStatus.Idle -> this
    }
    private fun workTotalSeconds(): Int = rules.workTotalSeconds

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

    private fun resetLongCycle() {
        shortBreakCount = 0
    }

    private fun normalizeLongCycle() {
        shortBreakCount = LongBreakPolicy.normalizedCount(rules, shortBreakCount)
    }

    private fun ceilSeconds(ms: Long): Int = ((ms + 999L) / 1000L).toInt()
}
