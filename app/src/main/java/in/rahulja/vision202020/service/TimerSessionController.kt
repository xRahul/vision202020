package `in`.rahulja.vision202020.service

import `in`.rahulja.vision202020.domain.policy.BreakActionPolicy
import `in`.rahulja.vision202020.domain.port.BreakOverlay
import `in`.rahulja.vision202020.domain.port.ScreenStateSource
import `in`.rahulja.vision202020.domain.port.SoundPlayer
import `in`.rahulja.vision202020.domain.port.TimerServiceActions
import `in`.rahulja.vision202020.domain.port.TimerServiceHost
import `in`.rahulja.vision202020.domain.port.VibrationPlayer
import `in`.rahulja.vision202020.domain.settings.PreferencesRepository
import `in`.rahulja.vision202020.domain.settings.UserPreferences
import `in`.rahulja.vision202020.domain.settings.strictSafeOnError
import `in`.rahulja.vision202020.domain.timer.PauseReason
import `in`.rahulja.vision202020.domain.timer.TimerStateMutator
import `in`.rahulja.vision202020.domain.timer.TimerStatus
import `in`.rahulja.vision202020.domain.timer.VisionTimerEngine
import `in`.rahulja.vision202020.domain.timer.sessionKey
import `in`.rahulja.vision202020.domain.util.runCatchingCancellable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.launch

enum class ServiceCommandResult {
    START_STICKY,
    START_NOT_STICKY
}

/**
 * Session/command/lifecycle owner extracted from [VisionTimerService], which is now
 * a thin Android adapter (lifecycle + intent mapping + foreground calls delegated here).
 *
 * Pure Kotlin: all Android/DataStore/effect access goes through injected collaborators and
 * narrow domain ports, so the concurrency/restore/stop rules unit-test with fakes and
 * `StandardTestDispatcher`.
 */
class TimerSessionController(
    internal val engine: VisionTimerEngine,
    private val preferencesRepository: PreferencesRepository,
    private val delivery: BreakDeliveryCoordinator,
    internal val ticker: TickerController,
    private val snapshotWriter: SnapshotWriter,
    private val restorer: SessionRestorer,
    private val host: TimerServiceHost,
    private val screenStateSource: ScreenStateSource,
    val timerStateMutator: TimerStateMutator,
    private val soundPlayer: SoundPlayer,
    private val vibrationPlayer: VibrationPlayer,
    private val serviceScope: CoroutineScope,
    private val stopClearTimeoutMs: Long = STOP_CLEAR_TIMEOUT_MS,
    private val logWarning: (String, Throwable?) -> Unit = { _, _ -> }
) {

    /** The in-flight (or finished) restore decision; null until [start] runs the restore. */
    internal var restoreJob: Job? = null

    // Test seam (annotated at the service facade): lets a test hold the restore open.
    internal var beforeRestoreLoad: (suspend () -> Unit)? = null

    // Test seam (annotated at the service facade), held after the snapshot load.
    internal var beforeRestorePreferences: (suspend () -> Unit)? = null

    internal var currentPrefs = UserPreferences(strictMode = true)
        private set
    private var foregroundStarted = false
    private var explicitCommandReceived = false

    internal var sessionStopped = false
        private set

    /** Bumped only by START/STOP handling; deferred commands captured against an older epoch no-op. */
    @Volatile
    private var commandEpoch = 0

    /** True while [stopTimer]'s awaited lane clear is in flight; blocks a premature stopSelf. */
    private var stopClearInFlight = false

    /** Toggles waiting for restore to finish; a "nothing to resume" restore must not stop the service under them. */
    private var pendingToggles = 0

    internal val overlay: BreakOverlay get() = delivery.overlay

    /** Wiring run once from the service's onCreate: callbacks, collectors, restore. */
    fun start() {
        engine.onBreakCompleted = { audible ->
            if (audible) {
                soundPlayer.playBreakEnded(currentPrefs.soundEnabled)
                vibrationPlayer.playBreakEnded(currentPrefs.vibrationIntensity)
            }
        }

        screenStateSource.register(
            onScreenOn = {
                val keyBefore = engine.state.value.sessionKey()
                engine.onScreenOn()
                if (engine.isSessionActive) {
                    ticker.startIfRunning()
                }
                delivery.handleStateChange(engine.state.value)
                // Screen-on may not emit a new state (RestBreak/Snoozed/paused): persist the
                // cleared timestamp directly. A changed key is already saved by the collector.
                if (engine.isSessionActive && engine.state.value.sessionKey() == keyBefore) {
                    snapshotWriter.save(engine.state.value)
                }
            },
            onScreenOff = {
                val keyBefore = engine.state.value.sessionKey()
                engine.onScreenOff()
                delivery.dismissOverlay()
                // Zero wakeups while the screen is off: the engine keeps the deadline.
                ticker.stop()
                // Screen-off emits only for running Working; in every other active state persist
                // the new timestamp directly. A changed key is already saved by the collector.
                if (engine.isSessionActive && engine.state.value.sessionKey() == keyBefore) {
                    snapshotWriter.save(engine.state.value)
                }
            },
            onUserPresent = { onUserPresent() }
        )
        syncInteractiveState()

        serviceScope.launch {
            runCatchingCancellable {
                preferencesRepository.preferencesFlow
                    // Fail closed and frozen: strict-safe prefs replace last-known (a retained
                    // strictMode=false would fail the gate/notification/overlay open), and the
                    // collector then completes — no recollect/retry loop.
                    .strictSafeOnError(onError = { exception ->
                        logWarning("Preferences read failed; applying strict-safe preferences", exception)
                    })
                    .collect { prefs ->
                        val enforcementChanged = prefs.enforcementMode != currentPrefs.enforcementMode
                        val breakPresentationChanged = prefs.strictMode != currentPrefs.strictMode ||
                            prefs.snoozeMinutes != currentPrefs.snoozeMinutes ||
                            prefs.appTheme != currentPrefs.appTheme ||
                            prefs.breakSuggestionsEnabled != currentPrefs.breakSuggestionsEnabled
                        currentPrefs = prefs
                        val snapshotChanged = engine.updatePreferences(prefs)
                        if (snapshotChanged && engine.isSessionActive) snapshotWriter.save(engine.state.value)
                        if (enforcementChanged ||
                            (breakPresentationChanged && engine.state.value is TimerStatus.RestBreak)
                        ) {
                            delivery.handleStateChange(engine.state.value)
                        }
                    }
            }.onFailure { logWarning("Preferences read failed; applying strict-safe preferences", it) }
        }

        serviceScope.launch {
            engine.state.collect { status ->
                timerStateMutator.updateStatus(status)
                delivery.handleStateChange(status)
            }
        }

        // Persist only real transitions, not every one-second tick. Screen-off/on changes that
        // emit no new state are saved directly by the receiver callbacks above.
        serviceScope.launch {
            engine.state
                .distinctUntilChangedBy { it.sessionKey() }
                .collect { status ->
                    // The initial Idle must not overwrite the saved session before restore has read it.
                    if (restoreJob?.isActive == true && status is TimerStatus.Idle && !engine.isSessionActive) {
                        return@collect
                    }
                    snapshotWriter.save(status)
                }
        }

        restoreJob = restorer.restore(
            scope = serviceScope,
            beforeLoad = beforeRestoreLoad,
            beforePreferences = beforeRestorePreferences,
            explicitCommandReceived = { explicitCommandReceived },
            onOutcome = { outcome -> applyRestoreOutcome(outcome) }
        )
    }

    fun handleCommand(action: String?, fromBreakUi: Boolean = false): ServiceCommandResult {
        if (action == null) {
            // OS restarted a sticky service: post foreground immediately (the startForeground
            // contract does not wait for restore), then restoreSessionIfNeeded() decides to
            // resume or stop under its read timeout.
            return if (!startForegroundServiceWithNotification()) {
                ServiceCommandResult.START_NOT_STICKY
            } else {
                ServiceCommandResult.START_STICKY
            }
        }
        // Commands that act on the restored session set the flag themselves, once restore has finished.
        // START and STOP are explicit and immediate: they supersede whatever restore would load,
        // so they bump the command epoch — a command deferred behind restore under the old epoch
        // must not apply to the session START/STOP creates or destroys.
        if (action == TimerServiceActions.START || action == TimerServiceActions.STOP) {
            explicitCommandReceived = true
            commandEpoch++
        }
        // Only START revives a stopped session marker; other commands (e.g. a RESTORE after a
        // STOP) must not clear it and resurrect a queued toggle.
        if (action == TimerServiceActions.START) sessionStopped = false
        // Every path must post a foreground notification promptly (startForegroundService contract).
        if (!startForegroundServiceWithNotification()) return ServiceCommandResult.START_NOT_STICKY

        when (action) {
            // onCreate already started the restore; a late RESTORE on a live service has nothing to add.
            TimerServiceActions.RESTORE -> Unit

            TimerServiceActions.START -> startTimer()

            TimerServiceActions.PAUSE -> afterRestore { engine.pause() }

            TimerServiceActions.RESUME -> afterRestore { engine.resume() }

            TimerServiceActions.RESET -> afterRestore {
                engine.reset()
                ticker.startIfRunning()
            }

            TimerServiceActions.STOP -> stopTimer()

            TimerServiceActions.SNOOZE -> afterRestore { engine.snooze(currentPrefs.snoozeMinutes * 60) }

            TimerServiceActions.TRIGGER_BREAK -> afterRestore { engine.triggerBreak() }

            TimerServiceActions.COMPLETE_BREAK -> {
                // Strict mode: only the break screen, after the hold or confirm, may complete a break.
                if (restoreJob?.isActive == true) {
                    // Prefs and the break itself are only known once restore finishes.
                    pendingToggles++
                    val epochAtEnqueue = commandEpoch
                    serviceScope.launch {
                        try {
                            restoreJob?.join()
                            explicitCommandReceived = true
                            if (epochAtEnqueue == commandEpoch && !sessionStopped) completeBreakGated(fromBreakUi)
                        } finally {
                            pendingToggles--
                            stopIfNoSession()
                        }
                    }
                } else {
                    completeBreakGated(fromBreakUi)
                }
            }

            TimerServiceActions.TOGGLE -> {
                pendingToggles++
                val epochAtEnqueue = commandEpoch
                serviceScope.launch {
                    try {
                        restoreJob?.join()
                        explicitCommandReceived = true
                        // A STOP (or START) queued behind this toggle wins by epoch; do not
                        // start or pause a session that is not the one this toggle queued behind.
                        if (epochAtEnqueue == commandEpoch && !sessionStopped) resolveToggle()
                    } finally {
                        pendingToggles--
                    }
                }
            }
        }
        // A command that cannot produce a live session must not leave a foreground service.
        // Clear the flags first so a command arriving before destruction starts foreground cleanly.
        // RESTORE and TOGGLE are exempt: the engine is still Idle while the restore coroutine reads the store.
        // A COMPLETE_BREAK waiting on restore is exempt too.
        val deferred =
            action == TimerServiceActions.RESTORE || action == TimerServiceActions.TOGGLE ||
                action == TimerServiceActions.STOP ||
                pendingToggles > 0
        if (!deferred && stopIfNoSession()) {
            // The command skipped restore, so drop the saved session it would have resumed.
            snapshotWriter.clearAsync()
        }
        return ServiceCommandResult.START_STICKY
    }

    /** Runs [block] against the restored session: immediately when restore is done, else once it finishes. */
    private fun afterRestore(block: () -> Unit) {
        if (restoreJob?.isActive != true) {
            block()
            return
        }
        // Counts as a waiting command so a "nothing to resume" restore does not stop the service under it.
        pendingToggles++
        val epochAtEnqueue = commandEpoch
        serviceScope.launch {
            try {
                restoreJob?.join()
                explicitCommandReceived = true
                if (epochAtEnqueue == commandEpoch && !sessionStopped) block()
            } finally {
                pendingToggles--
                stopIfNoSession()
            }
        }
    }

    private fun completeBreakGated(fromBreakUi: Boolean) {
        // A stale action must not reset a Working or Snoozed session or play the break-ended alert.
        if (engine.state.value !is TimerStatus.RestBreak) return
        if (BreakActionPolicy.canCompleteBreak(currentPrefs.strictMode, fromBreakUi)) {
            engine.completeBreak()
        } else {
            delivery.repostBreakAlert()
        }
    }

    /** Complete callback invoked by the overlay/break screen (fromBreakUi=true). */
    internal fun completeBreakFromUiForDelivery() {
        if (!sessionStopped) completeBreakGated(fromBreakUi = true)
    }

    /** Stops the service when no session is live and no command is waiting. Returns whether it stopped. */
    private fun stopIfNoSession(): Boolean {
        // Don't stop while restore is still deciding — it may load a valid session.
        if (restoreJob?.isActive == true) return false
        // Don't stop while stopTimer's awaited clear is in flight — its coroutine owns stopSelf.
        if (stopClearInFlight) return false
        if (pendingToggles > 0 || engine.isSessionActive || engine.state.value !is TimerStatus.Idle) return false
        sessionStopped = true
        foregroundStarted = false
        host.stopForeground()
        host.stopSelf()
        return true
    }

    /** Tile/widget toggle, resolved against the restored state. Never destroys an active session by accident. */
    internal fun resolveToggle() {
        when (val status = engine.state.value) {
            is TimerStatus.Idle -> startTimer()

            is TimerStatus.Working -> if (status.isScreenPaused) engine.resume() else engine.pause()

            is TimerStatus.RestBreak ->
                if (BreakActionPolicy.canCompleteBreak(currentPrefs.strictMode, fromBreakUi = false)) {
                    engine.completeBreak()
                } else {
                    delivery.repostBreakAlert()
                }

            is TimerStatus.Snoozed -> engine.triggerBreak()
        }
    }

    /** Unlocked mid-break: the overlay takes over from the lock-screen notification. */
    internal fun onUserPresent() {
        if (engine.state.value is TimerStatus.RestBreak) delivery.handleStateChange(engine.state.value)
    }

    internal fun onConfigurationChanged() {
        delivery.onConfigurationChanged()
    }

    private fun startTimer() {
        sessionStopped = false
        stopClearInFlight = false
        engine.start()
        syncInteractiveState()
        ticker.startIfRunning()
        delivery.handleStateChange(engine.state.value)
    }

    private fun stopTimer() {
        val epochAtStop = commandEpoch
        sessionStopped = true
        ticker.stop()
        engine.stop()
        // Publish Idle synchronously so widget/UI render the stopped state even though
        // the state collector is cancelled in onDestroy.
        timerStateMutator.updateStatus(TimerStatus.Idle)
        delivery.dismissOverlay()
        delivery.cancelAllNotifications()
        foregroundStarted = false
        delivery.updateWidget(force = true)
        // Await the lane clear (bounded) before stopSelf, so process death in between cannot
        // resurrect the just-stopped session from the snapshot.
        // Residual window: death before the clear lands (or the timeout fires) still resurrects it.
        stopClearInFlight = true
        serviceScope.launch {
            val cleared = snapshotWriter.clearWithin(stopClearTimeoutMs)
            // A newer START/STOP owns the service now; its stop (if any) clears the flag and stops.
            if (epochAtStop != commandEpoch) return@launch
            if (!cleared) {
                logWarning("Session snapshot clear failed or timed out before stopping", null)
            }
            stopClearInFlight = false
            timerStateMutator.updateStatus(TimerStatus.Idle)
            host.stopForeground()
            host.stopSelf()
        }
    }

    private fun startForegroundServiceWithNotification(): Boolean {
        if (foregroundStarted) return true
        if (!host.startForeground(engine.state.value, currentPrefs.snoozeMinutes, currentPrefs.strictMode)) {
            sessionStopped = true
            host.stopSelf()
            return false
        }
        foregroundStarted = true
        return true
    }

    private fun syncInteractiveState() {
        if (!host.isScreenInteractive) {
            engine.onScreenOff()
            delivery.dismissOverlay()
            ticker.stop()
        } else {
            val current = engine.state.value
            // A restored session may carry a stale screen-off time whatever its status; clear it now
            // so a later break completion does not think the screen is off.
            if (engine.screenOffAtMs != 0L ||
                (current is TimerStatus.Working && current.pauseReason == PauseReason.SCREEN_OFF)
            ) {
                engine.onScreenOn()
                if (engine.isSessionActive) {
                    ticker.startIfRunning()
                }
            }
        }
    }

    private fun applyRestoreOutcome(outcome: SessionRestorer.Outcome) {
        when (outcome) {
            SessionRestorer.Outcome.Superseded -> Unit

            SessionRestorer.Outcome.TimedOut -> {
                sessionStopped = true
                foregroundStarted = false
                host.stopForeground()
                host.stopSelf()
            }

            is SessionRestorer.Outcome.Loaded -> {
                val snapshot = outcome.snapshot
                if (snapshot == null || !snapshot.isResumable) {
                    // A toggle waiting on this restore will start a fresh session; keep the service alive for it.
                    if (pendingToggles > 0) return
                    // Nothing to resume and no pending commands: stop the service.
                    // Tile/widget can start it again via startForegroundService.
                    sessionStopped = true
                    foregroundStarted = false
                    host.stopForeground()
                    host.stopSelf()
                    return
                }
                engine.restore(snapshot)
                outcome.preferences?.let { currentPrefs = it }
                engine.updatePreferences(currentPrefs)
                engine.reconcileRestoredState()
                if (engine.isSessionActive) snapshotWriter.save(engine.state.value)
                syncInteractiveState()
                if (!startForegroundServiceWithNotification()) return
                ticker.startIfRunning()
                delivery.handleStateChange(engine.state.value)
            }
        }
    }

    /** First half of the original onDestroy body, in the original order. */
    fun destroy() {
        serviceScope.cancel()
        // Synchronous on the main thread: dismissOverlay drives a LifecycleRegistry, which
        // must not be touched from a background dispatcher.
        screenStateSource.unregister()
        delivery.dismissOverlay()
        soundPlayer.release()
        vibrationPlayer.release()
        ticker.stop()
    }

    internal companion object {
        internal const val STOP_CLEAR_TIMEOUT_MS = 2_000L
    }
}
