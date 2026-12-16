package `in`.rahulja.vision202020.platform.notification

import android.content.Context
import androidx.core.app.NotificationCompat
import `in`.rahulja.vision202020.R
import `in`.rahulja.vision202020.domain.policy.BreakActionPolicy
import `in`.rahulja.vision202020.domain.port.TimerServiceActions
import `in`.rahulja.vision202020.domain.settings.UserPreferences
import `in`.rahulja.vision202020.domain.timer.TimerStatus

/**
 * Notification actions and their pending intents. Strict mode hides the
 * one-tap complete/stop actions: skipping needs the break screen hold.
 */
class NotificationActionFactory(private val context: Context, private val targets: NotificationTargets) {

    fun addTimerActions(builder: NotificationCompat.Builder, status: TimerStatus, strictMode: Boolean, snoozeMinutes: Int) {
        when (status) {
            is TimerStatus.Working -> {
                builder.setProgress(status.totalSeconds, status.remainingSeconds, false)
                if (status.isScreenPaused) {
                    builder.addAction(
                        android.R.drawable.ic_media_play,
                        context.getString(R.string.action_resume),
                        targets.servicePendingIntent(1, TimerServiceActions.RESUME)
                    )
                } else {
                    builder.addAction(
                        android.R.drawable.ic_media_pause,
                        context.getString(R.string.action_pause),
                        targets.servicePendingIntent(2, TimerServiceActions.PAUSE)
                    )
                }
                builder.addAction(
                    android.R.drawable.ic_media_next,
                    context.getString(R.string.action_take_break),
                    targets.servicePendingIntent(3, TimerServiceActions.TRIGGER_BREAK)
                )
                builder.addAction(
                    android.R.drawable.ic_menu_revert,
                    context.getString(R.string.action_reset),
                    targets.servicePendingIntent(8, TimerServiceActions.RESET)
                )
                builder.addAction(
                    android.R.drawable.ic_menu_close_clear_cancel,
                    context.getString(R.string.action_stop),
                    targets.servicePendingIntent(4, TimerServiceActions.STOP)
                )
            }

            is TimerStatus.RestBreak -> {
                builder.setProgress(status.totalSeconds, status.remainingSeconds, false)
                // Strict mode: skipping needs the hold on the break screen, not a one-tap action.
                if (BreakActionPolicy.showOneTapCompleteAction(strictMode)) {
                    builder.addAction(
                        android.R.drawable.ic_menu_view,
                        context.getString(
                            if (status.kind.isLong) R.string.action_break_done else R.string.action_looked_away
                        ),
                        targets.servicePendingIntent(7, TimerServiceActions.COMPLETE_BREAK)
                    )
                }
                builder.addAction(
                    android.R.drawable.ic_lock_idle_alarm,
                    context.getString(R.string.action_snooze, snoozeMinutes),
                    targets.servicePendingIntent(6, TimerServiceActions.SNOOZE)
                )
                // Stop would end the break in one tap, so strict mode leaves it to the main app.
                if (BreakActionPolicy.showOneTapCompleteAction(strictMode)) {
                    builder.addAction(
                        android.R.drawable.ic_menu_close_clear_cancel,
                        context.getString(R.string.action_stop),
                        targets.servicePendingIntent(4, TimerServiceActions.STOP)
                    )
                }
            }

            is TimerStatus.Snoozed -> {
                builder.setProgress(status.totalSeconds, status.remainingSeconds, false)
                builder.addAction(
                    android.R.drawable.ic_media_next,
                    context.getString(R.string.action_take_break),
                    targets.servicePendingIntent(3, TimerServiceActions.TRIGGER_BREAK)
                )
                builder.addAction(
                    android.R.drawable.ic_menu_close_clear_cancel,
                    context.getString(R.string.action_stop),
                    targets.servicePendingIntent(4, TimerServiceActions.STOP)
                )
            }

            is TimerStatus.Idle -> {
                builder.addAction(
                    android.R.drawable.ic_media_play,
                    context.getString(R.string.action_start),
                    targets.servicePendingIntent(0, TimerServiceActions.START)
                )
            }
        }
    }

    fun addBreakAlertActions(builder: NotificationCompat.Builder, status: TimerStatus.RestBreak, preferences: UserPreferences) {
        // Strict mode: only Snooze. Skipping needs the hold on the break screen.
        if (BreakActionPolicy.showOneTapCompleteAction(preferences.strictMode)) {
            builder.addAction(
                android.R.drawable.ic_menu_view,
                context.getString(
                    if (status.kind.isLong) R.string.action_break_done else R.string.action_looked_away
                ),
                targets.servicePendingIntent(7, TimerServiceActions.COMPLETE_BREAK)
            )
        }
        builder.addAction(
            android.R.drawable.ic_lock_idle_alarm,
            context.getString(R.string.action_snooze, preferences.snoozeMinutes),
            targets.servicePendingIntent(6, TimerServiceActions.SNOOZE)
        )
    }
}
