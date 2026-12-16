package `in`.rahulja.vision202020.service

import android.annotation.SuppressLint
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import androidx.annotation.VisibleForTesting
import androidx.core.app.ServiceCompat
import `in`.rahulja.vision202020.data.session.currentBootCount
import `in`.rahulja.vision202020.domain.policy.BreakActionPolicy
import `in`.rahulja.vision202020.domain.port.SessionRepository
import `in`.rahulja.vision202020.domain.settings.PreferencesRepository
import `in`.rahulja.vision202020.domain.settings.UserPreferences
import `in`.rahulja.vision202020.domain.settings.strictSafeOnError
import `in`.rahulja.vision202020.domain.timer.PauseReason
import `in`.rahulja.vision202020.domain.timer.TimerStateMutator
import `in`.rahulja.vision202020.domain.timer.TimerStatus
import `in`.rahulja.vision202020.domain.timer.VisionTimerEngine
import `in`.rahulja.vision202020.domain.timer.sessionKey
import `in`.rahulja.vision202020.platform.notification.NotificationChannels
import `in`.rahulja.vision202020.platform.notification.NotificationHelper
import `in`.rahulja.vision202020.platform.overlay.OverlayManager
import `in`.rahulja.vision202020.platform.sound.SoundAlertHelper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Session/command/lifecycle owner extracted from [VisionTimerService], which is now
 * a thin Android adapter (lifecycle + intent mapping + foreground calls delegated here).
 *
 * Owns: engine + ticker, preference collection, snapshot persistence (via
 * [SnapshotWriter]), the bounded restore lane (via [SessionRestorer]), command epochs
 * and pending toggles, the stop-clear lane, and foreground-start denial handling.
 * Break delivery (notifications/overlay/sound/widget) lives in [BreakDeliveryCoordinator].
 */
class TimerSessionController(
    private val service: VisionTimerService,
    internal val engine: VisionTimerEngine,
    private val sessionStore: SessionRepository,
    private val preferencesRepository: PreferencesRepository,
    val overlayManager: OverlayManager,
    private val soundAlertHelper: SoundAlertHelper,
    private val notificationHelper: NotificationHelper,
    val timerStateMutator: TimerStateMutator,
    private val applicationScope: CoroutineScope,
    private val bootCountProvider: () -> Int = { service.currentBootCount() },
    private val elapsedRealtimeProvider: () -> Long = { SystemClock.elapsedRealtime() }
) {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    internal val ticker = TickerController(serviceScope, engine)
    internal val snapshotWriter = SnapshotWriter(engine, sessionStore, applicationScope, bootCountProvider)
    internal val restorer = SessionRestorer(
        sessionStore,
        preferencesRepository,
        bootCountProvider,
        elapsedRealtimeProvider
    )
    internal val delivery = BreakDeliveryCoordinator(
        context = service,
        notificationHelper = notificationHelper,
        overlayManager = overlayManager,
        soundAlertHelper = soundAlertHelper,
        engine = engine,
        ticker = ticker,
        applicationScope = applicationScope,
        currentPrefs = { currentPrefs },
        sessionStopped = { sessionStopped },
        completeBreakFromUi = { if (!sessionStopped) completeBreakGated(fromBreakUi = true) }
    )

    /** The in-flight (or finished) restore decision; null until [start] runs the restore. */
    internal var restoreJob: Job? = null

    // Test seam (annotated at the service facade): lets a test hold the restore open.
    internal var beforeRestoreLoad: (suspend () -> Unit)? = null

    // Test seam (annotated at the service facade), held after the snapshot load.
    internal var beforeRestorePreferences: (suspend () -> Unit)? = null

    private lateinit var screenReceiver: ScreenStateReceiver

    internal var currentPrefs = UserPreferences(strictMode = true)
        private set
    private var foregroundStarted = false
    private var explicitCommandReceived = false
    private var sessionStopped = false

    /** Bumped only by START/STOP handling; deferred commands captured against an older epoch no-op. */
    @Volatile private var commandEpoch = 0

    /** True while [stopTimer]'s awaited lane clear is in flight; blocks a premature stopSelf. */
    private var stopClearInFlight = false

    /** Toggles waiting for restore to finish; a "nothing to resume" restore must not stop the service under them. */
    private var pendingToggles = 0

    /** Wiring run once from the service's onCreate: callbacks, collectors, restore. */
    fun start() {
        engine.onBreakCompleted = { audible ->
            if (audible) {
                soundAlertHelper.playBreakEnded(currentPrefs.soundEnabled, currentPrefs.vibrationIntensity)
            }
        }

        screenReceiver = ScreenStateReceiver(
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
            onUserPresent = { onUserPresent() },
            onScreenOff = {
                val keyBefore = engine.state.value.sessionKey()
                engine.onScreenOff()
                overlayManager.dismissOverlay()
                // Zero wakeups while the screen is off: the engine keeps the deadline.
                ticker.stop()
                // Screen-off emits only for running Working; in every other active state persist
                // the new timestamp directly. A changed key is already saved by the collector.
                if (engine.isSessionActive && engine.state.value.sessionKey() == keyBefore) {
                    snapshotWriter.save(engine.state.value)
                }
            }
        )
        screenReceiver.register(service)
        syncInteractiveState()

        serviceScope.launch {
            runCatchingCancellable {
                preferencesRepository.preferencesFlow
                    // Fail closed and frozen: strict-safe prefs replace last-known (a retained
                    // strictMode=false would fail the gate/notification/overlay open), and the
                    // collector then completes — no recollect/retry loop.
                    .strictSafeOnError(onError = { exception ->
                        Log.w(TAG, "Preferences read failed; applying strict-safe preferences", exception)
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
            }.onFailure { Log.w(TAG, "Preferences read failed; applying strict-safe preferences", it) }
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

    fun handleCommand(intent: Intent?): Int {
        val action = intent?.action
        if (action == null) {
            // OS restarted a sticky service: post foreground immediately (the startForeground
            // contract does not wait for restore), then restoreSessionIfNeeded() decides to
            // resume or stop under its read timeout.
            if (!startForegroundServiceWithNotification()) return Service.START_NOT_STICKY
            return Service.START_STICKY
        }
        // Commands that act on the restored session set the flag themselves, once restore has finished.
        // START and STOP are explicit and immediate: they supersede whatever restore would load,
        // so they bump the command epoch — a command deferred behind restore under the old epoch
        // must not apply to the session START/STOP creates or destroys.
        if (action == VisionTimerService.ACTION_START || action == VisionTimerService.ACTION_STOP) {
            explicitCommandReceived = true
            commandEpoch++
        }
        // Only START revives a stopped session marker; other commands (e.g. a RESTORE after a
        // STOP) must not clear it and resurrect a queued toggle.
        if (action == VisionTimerService.ACTION_START) sessionStopped = false
        // Every path must post a foreground notification promptly (startForegroundService contract).
        if (!startForegroundServiceWithNotification()) return Service.START_NOT_STICKY

        when (action) {
            // onCreate already started the restore; a late RESTORE on a live service has nothing to add.
            VisionTimerService.ACTION_RESTORE -> Unit

            VisionTimerService.ACTION_START -> startTimer()

            VisionTimerService.ACTION_PAUSE -> afterRestore { engine.pause() }

            VisionTimerService.ACTION_RESUME -> afterRestore { engine.resume() }

            VisionTimerService.ACTION_RESET -> afterRestore {
                engine.reset()
                ticker.startIfRunning()
            }

            VisionTimerService.ACTION_STOP -> stopTimer()

            VisionTimerService.ACTION_SNOOZE -> afterRestore { engine.snooze(currentPrefs.snoozeMinutes * 60) }

            VisionTimerService.ACTION_TRIGGER_BREAK -> afterRestore { engine.triggerBreak() }

            VisionTimerService.ACTION_COMPLETE_BREAK -> {
                // Strict mode: only the break screen, after the hold or confirm, may complete a break.
                val fromBreakUi = intent.getBooleanExtra(VisionTimerService.EXTRA_FROM_BREAK_UI, false)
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

            VisionTimerService.ACTION_TOGGLE -> {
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
            action == VisionTimerService.ACTION_RESTORE || action == VisionTimerService.ACTION_TOGGLE ||
                action == VisionTimerService.ACTION_STOP ||
                pendingToggles > 0
        if (!deferred && stopIfNoSession()) {
            // The command skipped restore, so drop the saved session it would have resumed.
            snapshotWriter.clearAsync()
        }
        return Service.START_STICKY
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

    /** Stops the service when no session is live and no command is waiting. Returns whether it stopped. */
    private fun stopIfNoSession(): Boolean {
        // Don't stop while restore is still deciding — it may load a valid session.
        if (restoreJob?.isActive == true) return false
        // Don't stop while stopTimer's awaited clear is in flight — its coroutine owns stopSelf.
        if (stopClearInFlight) return false
        if (pendingToggles > 0 || engine.isSessionActive || engine.state.value !is TimerStatus.Idle) return false
        sessionStopped = true
        foregroundStarted = false
        service.stopForeground(Service.STOP_FOREGROUND_REMOVE)
        service.stopSelf()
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
        overlayManager.dismissOverlay()
        val notificationManager =
            service.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        notificationManager.cancel(NotificationChannels.TIMER_ID)
        notificationManager.cancel(NotificationChannels.BREAK_ID)
        foregroundStarted = false
        delivery.updateWidget(force = true)
        // Await the lane clear (bounded) before stopSelf, so process death in between cannot
        // resurrect the just-stopped session from the snapshot.
        // Residual window: death before the clear lands (or the timeout fires) still resurrects it.
        stopClearInFlight = true
        serviceScope.launch {
            snapshotWriter.clearWithin(STOP_CLEAR_TIMEOUT_MS)
            // A newer START/STOP owns the service now; its stop (if any) clears the flag and stops.
            if (epochAtStop != commandEpoch) return@launch
            stopClearInFlight = false
            timerStateMutator.updateStatus(TimerStatus.Idle)
            service.stopForeground(Service.STOP_FOREGROUND_REMOVE)
            service.stopSelf()
        }
    }

    @SuppressLint("InlinedApi") // SPECIAL_USE is masked to a safe value by ServiceCompat below API 34.
    private fun startForegroundServiceWithNotification(): Boolean {
        if (foregroundStarted) return true
        val initialNotification =
            notificationHelper.buildTimerNotification(
                engine.state.value,
                currentPrefs.snoozeMinutes,
                currentPrefs.strictMode
            )
        try {
            ServiceCompat.startForeground(
                service,
                NotificationChannels.TIMER_ID,
                initialNotification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } catch (e: IllegalStateException) {
            // ForegroundServiceStartNotAllowedException (API 31+) is a subclass: a sticky restart
            // from the background may be refused. Give up quietly instead of crashing.
            Log.w(TAG, "Foreground start denied; stopping", e)
            sessionStopped = true
            service.stopSelf()
            return false
        }
        foregroundStarted = true
        return true
    }

    private fun syncInteractiveState() {
        val powerManager = service.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val isInteractive = powerManager?.isInteractive ?: true
        if (!isInteractive) {
            engine.onScreenOff()
            overlayManager.dismissOverlay()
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
                service.stopForeground(Service.STOP_FOREGROUND_REMOVE)
                service.stopSelf()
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
                    service.stopForeground(Service.STOP_FOREGROUND_REMOVE)
                    service.stopSelf()
                    return
                }
                engine.restore(snapshot)
                outcome.preferences?.let { currentPrefs = it }
                engine.updatePreferences(currentPrefs)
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
        // must not be touched from a background dispatcher. The lateinit guard keeps a partial
        // start (destroy before init finished) from crashing here.
        if (::screenReceiver.isInitialized) screenReceiver.unregister(service)
        overlayManager.dismissOverlay()
        soundAlertHelper.release()
        ticker.stop()
    }

    private companion object {
        const val TAG = "VisionTimerService"
        const val STOP_CLEAR_TIMEOUT_MS = 2_000L
    }
}
