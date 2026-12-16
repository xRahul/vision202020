package `in`.rahulja.vision202020.service

import `in`.rahulja.vision202020.domain.port.BreakOverlay
import `in`.rahulja.vision202020.domain.port.KeyguardState
import `in`.rahulja.vision202020.domain.port.OverlayPresentation
import `in`.rahulja.vision202020.domain.port.SoundPlayer
import `in`.rahulja.vision202020.domain.port.TimerNotifications
import `in`.rahulja.vision202020.domain.port.VibrationPlayer
import `in`.rahulja.vision202020.domain.port.WidgetUpdater
import `in`.rahulja.vision202020.domain.settings.EnforcementMode
import `in`.rahulja.vision202020.domain.settings.UserPreferences
import `in`.rahulja.vision202020.domain.timer.TimerStatus
import `in`.rahulja.vision202020.domain.timer.VisionTimerEngine
import `in`.rahulja.vision202020.domain.util.runCatchingCancellable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Break delivery: timer-notification rebuilds, overlay-vs-alert fallback, break
 * sounds, and throttled widget updates. Owns the delivery state (`breakAlertPosted`,
 * notification rebuild key, previous status) so the session controller stays about
 * session/command/lifecycle rules. All platform work goes through narrow ports.
 */
class BreakDeliveryCoordinator(
    private val notifications: TimerNotifications,
    val overlay: BreakOverlay,
    private val keyguardState: KeyguardState,
    private val soundPlayer: SoundPlayer,
    private val vibrationPlayer: VibrationPlayer,
    private val widgetUpdater: WidgetUpdater,
    private val engine: VisionTimerEngine,
    private val ticker: TickerController,
    private val applicationScope: CoroutineScope,
    private val currentPrefs: () -> UserPreferences,
    private val sessionStopped: () -> Boolean,
    private val completeBreakFromUi: () -> Unit,
    private val uptimeMs: () -> Long
) {

    /** The break alert is posted once per break; the system chronometer does the counting. */
    internal var breakAlertPosted = false

    private var previousStatus: TimerStatus? = null
    private var lastWidgetUpdateMs: Long = 0L
    private var lastTimerNotificationKey: String? = null

    /** A refused strict-mode skip must leave the user a way to the break screen. */
    fun repostBreakAlert() {
        val status = engine.state.value as? TimerStatus.RestBreak ?: return
        notifications.notifyBreakAlert(status, currentPrefs())
        breakAlertPosted = true
    }

    private fun timerNotificationKey(status: TimerStatus): String = when (status) {
        is TimerStatus.Working -> "W:${status.remainingSeconds}:${status.pauseReason}"
        is TimerStatus.RestBreak -> "R:${if (status.kind.isLong) "L" else "S"}:${status.remainingSeconds}"
        is TimerStatus.Snoozed -> "S:${status.remainingSeconds}"
        is TimerStatus.Idle -> "I"
    }

    fun handleStateChange(status: TimerStatus) {
        // After stopTimer() the queued Idle emission must not resurrect a notification.
        if (sessionStopped()) return

        // Only rebuild the timer notification when its content changes.
        val prefs = currentPrefs()
        val key = timerNotificationKey(status) + prefs.strictMode + ":" + prefs.snoozeMinutes
        if (key != lastTimerNotificationKey) {
            lastTimerNotificationKey = key
            notifications.notifyTimer(status, prefs.snoozeMinutes, prefs.strictMode)
        }

        when (status) {
            is TimerStatus.RestBreak -> {
                // A break entered from a paused Working has no ticker running; start it here
                // (guarded against screen-off) or the break would freeze forever.
                if (ticker.isActive.not()) ticker.startIfRunning()
                if (previousStatus !is TimerStatus.RestBreak) {
                    soundPlayer.playBreakStarted(prefs.soundEnabled)
                    vibrationPlayer.playBreakStarted(prefs.vibrationIntensity)
                }

                // Locked: an overlay would sit behind the keyguard, so the full-screen notification delivers the break.
                val wantsOverlay = prefs.enforcementMode == EnforcementMode.BLOCKER_OVERLAY && !keyguardState.isKeyguardLocked
                if (wantsOverlay && overlay.canDrawOverlays()) {
                    overlay.showBreakOverlay(
                        OverlayPresentation(
                            remainingSeconds = status.remainingSeconds,
                            totalSeconds = status.totalSeconds,
                            strictMode = prefs.strictMode,
                            snoozeMinutes = prefs.snoozeMinutes,
                            appTheme = prefs.appTheme,
                            kind = status.kind,
                            ideaId = status.ideaId,
                            showSuggestion = prefs.breakSuggestionsEnabled
                        ),
                        onSkip = { completeBreakFromUi() },
                        onSnooze = { engine.snooze(prefs.snoozeMinutes * 60) }
                    )
                } else if (overlay.isShowing) {
                    // Overlay no longer wanted/available (mode switched or permission revoked
                    // mid-break): drop the stale showing flag so the fallback below can post.
                    overlay.dismissOverlay()
                }
                if (overlay.isShowing) {
                    if (breakAlertPosted) {
                        notifications.cancelBreakAlert()
                        breakAlertPosted = false
                    }
                } else if (!breakAlertPosted) {
                    // Locked, no overlay permission, or OEM refused the window: always fall back.
                    notifications.notifyBreakAlert(status, prefs)
                    breakAlertPosted = true
                }
            }

            is TimerStatus.Working -> {
                breakAlertPosted = false
                overlay.dismissOverlay()
                notifications.cancelBreakAlert()
                if (status.isScreenPaused) {
                    ticker.stop()
                } else if (ticker.isActive.not()) {
                    ticker.start()
                }
            }

            is TimerStatus.Snoozed -> {
                breakAlertPosted = false
                overlay.dismissOverlay()
                notifications.cancelBreakAlert()
                if (ticker.isActive.not()) ticker.startIfRunning()
            }

            is TimerStatus.Idle -> {
                breakAlertPosted = false
                overlay.dismissOverlay()
                notifications.cancelBreakAlert()
                ticker.stop()
            }
        }

        val isStatusClassChanged = previousStatus?.javaClass != status.javaClass
        val isScreenPausedChanged = (previousStatus as? TimerStatus.Working)?.isScreenPaused !=
            (status as? TimerStatus.Working)?.isScreenPaused
        val isForce = status is TimerStatus.Idle || isStatusClassChanged || isScreenPausedChanged

        previousStatus = status

        // Idle or state transition: never throttle or the widget can stay stale forever.
        updateWidget(force = isForce)
    }

    fun updateWidget(force: Boolean) {
        val now = uptimeMs()
        if (!force && now - lastWidgetUpdateMs < WidgetUpdater.UPDATE_INTERVAL_MS) return
        lastWidgetUpdateMs = now
        applicationScope.launch {
            runCatchingCancellable { widgetUpdater.update() }
        }
    }

    fun dismissOverlay() {
        overlay.dismissOverlay()
    }

    fun cancelAllNotifications() {
        notifications.cancelAll()
    }

    fun onConfigurationChanged() {
        overlay.onConfigurationChanged()
    }
}
