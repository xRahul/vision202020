package `in`.rahulja.vision202020.service

import android.app.KeyguardManager
import android.app.NotificationManager
import android.content.Context
import android.os.SystemClock
import androidx.glance.appwidget.updateAll
import `in`.rahulja.vision202020.domain.settings.EnforcementMode
import `in`.rahulja.vision202020.domain.settings.UserPreferences
import `in`.rahulja.vision202020.domain.timer.TimerStatus
import `in`.rahulja.vision202020.domain.timer.VisionTimerEngine
import `in`.rahulja.vision202020.platform.notification.NotificationHelper
import `in`.rahulja.vision202020.platform.overlay.OverlayManager
import `in`.rahulja.vision202020.platform.sound.SoundAlertHelper
import `in`.rahulja.vision202020.service.VisionTimerService
import `in`.rahulja.vision202020.widget.VisionGlanceWidget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Break delivery: timer-notification rebuilds, overlay-vs-alert fallback, break
 * sounds, and throttled widget updates. Owns the delivery state (`breakAlertPosted`,
 * notification rebuild key, previous status) so the session controller stays about
 * session/command/lifecycle rules. WindowManager work stays on the caller's thread.
 */
class BreakDeliveryCoordinator(
    private val context: Context,
    private val notificationHelper: NotificationHelper,
    val overlayManager: OverlayManager,
    private val soundAlertHelper: SoundAlertHelper,
    private val engine: VisionTimerEngine,
    private val ticker: TickerController,
    private val applicationScope: CoroutineScope,
    private val currentPrefs: () -> UserPreferences,
    private val sessionStopped: () -> Boolean,
    private val completeBreakFromUi: () -> Unit
) {

    /** The break alert is posted once per break; the system chronometer does the counting. */
    internal var breakAlertPosted = false

    private var previousStatus: TimerStatus? = null
    private var lastWidgetUpdateMs: Long = 0L
    private var lastTimerNotificationKey: String? = null

    /** A refused strict-mode skip must leave the user a way to the break screen. */
    fun repostBreakAlert() {
        val status = engine.state.value as? TimerStatus.RestBreak ?: return
        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        notificationManager.notify(
            NotificationHelper.NOTIFICATION_ID_BREAK,
            notificationHelper.buildBreakAlertNotification(status, currentPrefs())
        )
        breakAlertPosted = true
    }

    private fun timerNotificationKey(status: TimerStatus): String = when (status) {
        is TimerStatus.Working -> "W:${status.remainingSeconds}:${status.pauseReason}"
        is TimerStatus.RestBreak -> "R:${if (status.isLongBreak) "L" else "S"}:${status.remainingSeconds}"
        is TimerStatus.Snoozed -> "S:${status.remainingSeconds}"
        is TimerStatus.Idle -> "I"
    }

    fun handleStateChange(status: TimerStatus) {
        // After stopTimer() the queued Idle emission must not resurrect a notification.
        if (sessionStopped()) return
        val notificationManager =
            context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        // Only rebuild the timer notification when its content changes.
        val key = timerNotificationKey(status) + currentPrefs().strictMode + ":" + currentPrefs().snoozeMinutes
        if (key != lastTimerNotificationKey) {
            lastTimerNotificationKey = key
            val notification =
                notificationHelper.buildTimerNotification(status, currentPrefs().snoozeMinutes, currentPrefs().strictMode)
            notificationManager.notify(NotificationHelper.NOTIFICATION_ID_TIMER, notification)
        }

        when (status) {
            is TimerStatus.RestBreak -> {
                // A break entered from a paused Working has no ticker running; start it here
                // (guarded against screen-off) or the break would freeze forever.
                if (ticker.isActive.not()) ticker.startIfRunning()
                if (previousStatus !is TimerStatus.RestBreak) {
                    soundAlertHelper.playBreakStarted(
                        currentPrefs().soundEnabled,
                        currentPrefs().vibrationIntensity
                    )
                }

                val locked = (context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager)?.isKeyguardLocked == true
                // Locked: an overlay would sit behind the keyguard, so the full-screen notification delivers the break.
                val wantsOverlay = currentPrefs().enforcementMode == EnforcementMode.BLOCKER_OVERLAY && !locked
                if (wantsOverlay && overlayManager.canDrawOverlays()) {
                    overlayManager.showBreakOverlay(
                        remainingSeconds = status.remainingSeconds,
                        totalSeconds = status.totalSeconds,
                        strictMode = currentPrefs().strictMode,
                        snoozeMinutes = currentPrefs().snoozeMinutes,
                        appTheme = currentPrefs().appTheme,
                        kind = status.kind,
                        ideaId = status.ideaId,
                        showSuggestion = currentPrefs().breakSuggestionsEnabled,
                        onSkip = { completeBreakFromUi() },
                        onSnooze = { engine.snooze(currentPrefs().snoozeMinutes * 60) }
                    )
                } else if (overlayManager.isShowing) {
                    // Overlay no longer wanted/available (mode switched or permission revoked
                    // mid-break): drop the stale showing flag so the fallback below can post.
                    overlayManager.dismissOverlay()
                }
                if (overlayManager.isShowing) {
                    if (breakAlertPosted) {
                        notificationManager.cancel(NotificationHelper.NOTIFICATION_ID_BREAK)
                        breakAlertPosted = false
                    }
                } else if (!breakAlertPosted) {
                    // Locked, no overlay permission, or OEM refused the window: always fall back.
                    val alertNotification =
                        notificationHelper.buildBreakAlertNotification(status, currentPrefs())
                    notificationManager.notify(
                        NotificationHelper.NOTIFICATION_ID_BREAK,
                        alertNotification
                    )
                    breakAlertPosted = true
                }
            }

            is TimerStatus.Working -> {
                breakAlertPosted = false
                overlayManager.dismissOverlay()
                notificationManager.cancel(NotificationHelper.NOTIFICATION_ID_BREAK)
                if (status.isScreenPaused) {
                    ticker.stop()
                } else if (ticker.isActive.not()) {
                    ticker.start()
                }
            }

            is TimerStatus.Snoozed -> {
                breakAlertPosted = false
                overlayManager.dismissOverlay()
                notificationManager.cancel(NotificationHelper.NOTIFICATION_ID_BREAK)
                if (ticker.isActive.not()) ticker.startIfRunning()
            }

            is TimerStatus.Idle -> {
                breakAlertPosted = false
                overlayManager.dismissOverlay()
                notificationManager.cancel(NotificationHelper.NOTIFICATION_ID_BREAK)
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
        val now = SystemClock.uptimeMillis()
        if (!force && now - lastWidgetUpdateMs < VisionTimerService.WIDGET_UPDATE_INTERVAL_MS) return
        lastWidgetUpdateMs = now
        applicationScope.launch {
            runCatchingCancellable { VisionGlanceWidget().updateAll(context) }
        }
    }
}
