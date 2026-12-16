package `in`.rahulja.vision202020.platform.notification

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import `in`.rahulja.vision202020.R
import `in`.rahulja.vision202020.domain.policy.BreakActionPolicy
import `in`.rahulja.vision202020.domain.settings.UserPreferences
import `in`.rahulja.vision202020.domain.timer.TimerStatus
import `in`.rahulja.vision202020.service.VisionTimerService

/**
 * Notification actions and their pending intents. Strict mode hides the
 * one-tap complete/stop actions: skipping needs the break screen hold.
 */
class NotificationActionFactory(private val context: Context) {

    fun addTimerActions(builder: NotificationCompat.Builder, status: TimerStatus, strictMode: Boolean, snoozeMinutes: Int) {
        when (status) {
            is TimerStatus.Working -> {
                builder.setProgress(status.totalSeconds, status.remainingSeconds, false)
                if (status.isScreenPaused) {
                    builder.addAction(
                        android.R.drawable.ic_media_play,
                        context.getString(R.string.action_resume),
                        servicePendingIntent(1, VisionTimerService.ACTION_RESUME)
                    )
                } else {
                    builder.addAction(
                        android.R.drawable.ic_media_pause,
                        context.getString(R.string.action_pause),
                        servicePendingIntent(2, VisionTimerService.ACTION_PAUSE)
                    )
                }
                builder.addAction(
                    android.R.drawable.ic_media_next,
                    context.getString(R.string.action_take_break),
                    servicePendingIntent(3, VisionTimerService.ACTION_TRIGGER_BREAK)
                )
                builder.addAction(
                    android.R.drawable.ic_menu_revert,
                    context.getString(R.string.action_reset),
                    servicePendingIntent(8, VisionTimerService.ACTION_RESET)
                )
                builder.addAction(
                    android.R.drawable.ic_menu_close_clear_cancel,
                    context.getString(R.string.action_stop),
                    servicePendingIntent(4, VisionTimerService.ACTION_STOP)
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
                        servicePendingIntent(7, VisionTimerService.ACTION_COMPLETE_BREAK)
                    )
                }
                builder.addAction(
                    android.R.drawable.ic_lock_idle_alarm,
                    context.getString(R.string.action_snooze, snoozeMinutes),
                    servicePendingIntent(6, VisionTimerService.ACTION_SNOOZE)
                )
                // Stop would end the break in one tap, so strict mode leaves it to the main app.
                if (BreakActionPolicy.showOneTapCompleteAction(strictMode)) {
                    builder.addAction(
                        android.R.drawable.ic_menu_close_clear_cancel,
                        context.getString(R.string.action_stop),
                        servicePendingIntent(4, VisionTimerService.ACTION_STOP)
                    )
                }
            }

            is TimerStatus.Snoozed -> {
                builder.setProgress(status.totalSeconds, status.remainingSeconds, false)
                builder.addAction(
                    android.R.drawable.ic_media_next,
                    context.getString(R.string.action_take_break),
                    servicePendingIntent(3, VisionTimerService.ACTION_TRIGGER_BREAK)
                )
                builder.addAction(
                    android.R.drawable.ic_menu_close_clear_cancel,
                    context.getString(R.string.action_stop),
                    servicePendingIntent(4, VisionTimerService.ACTION_STOP)
                )
            }

            is TimerStatus.Idle -> {
                builder.addAction(
                    android.R.drawable.ic_media_play,
                    context.getString(R.string.action_start),
                    servicePendingIntent(0, VisionTimerService.ACTION_START)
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
                servicePendingIntent(7, VisionTimerService.ACTION_COMPLETE_BREAK)
            )
        }
        builder.addAction(
            android.R.drawable.ic_lock_idle_alarm,
            context.getString(R.string.action_snooze, preferences.snoozeMinutes),
            servicePendingIntent(6, VisionTimerService.ACTION_SNOOZE)
        )
    }

    private fun servicePendingIntent(requestCode: Int, action: String): PendingIntent {
        val intent = Intent(context, VisionTimerService::class.java).apply { this.action = action }
        // Every service action may promote the service to the foreground, which
        // getService() cannot do from the background.
        return PendingIntent.getForegroundService(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }
}
