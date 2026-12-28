package `in`.rahulja.vision202020.platform.notification

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import androidx.core.app.NotificationCompat
import `in`.rahulja.vision202020.R
import `in`.rahulja.vision202020.domain.port.NotificationChannels
import `in`.rahulja.vision202020.domain.port.TimerNotifications
import `in`.rahulja.vision202020.domain.settings.UserPreferences
import `in`.rahulja.vision202020.domain.timer.TimeFormatter
import `in`.rahulja.vision202020.domain.timer.TimerStatus

class NotificationHelper(private val context: Context, private val targets: NotificationTargets) : TimerNotifications {

    private val notificationManager =
        context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    private val contentFactory = NotificationContentFactory(context)
    private val actionFactory = NotificationActionFactory(context, targets)

    fun createChannels() {
        // Channel for ongoing timer ticker (low importance, no intrusive sound every second)
        val timerChannel = NotificationChannel(
            NotificationChannels.TIMER,
            context.getString(R.string.channel_timer_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = context.getString(R.string.channel_timer_desc)
            setShowBadge(false)
        }

        // Break channel intentionally carries no sound/vibration. SoundPlayer/VibrationPlayer own
        // both so the "Sound" and "Vibration" preferences are the single source of truth.
        // Versioned id so existing installs pick up the silent configuration.
        val breakChannel = NotificationChannel(
            NotificationChannels.BREAK,
            context.getString(R.string.channel_break_name),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = context.getString(R.string.channel_break_desc)
            setSound(null, null)
            enableVibration(false)
        }

        notificationManager.deleteNotificationChannel(NotificationChannels.LEGACY_BREAK)
        notificationManager.createNotificationChannel(timerChannel)
        notificationManager.createNotificationChannel(breakChannel)
    }

    fun buildTimerNotification(status: TimerStatus, snoozeMinutes: Int = 5, strictMode: Boolean = false): Notification {
        val (title, contentText, isOngoing) = contentFactory.timerContent(status)
        val builder = NotificationCompat.Builder(context, NotificationChannels.TIMER)
            .setSmallIcon(R.drawable.ic_stat_vision)
            .setContentTitle(title)
            .setContentText(contentText)
            .setContentIntent(targets.openAppPendingIntent())
            .setOngoing(isOngoing)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)

        actionFactory.addTimerActions(builder, status, strictMode, snoozeMinutes)
        return builder.build()
    }

    fun buildBreakAlertNotification(status: TimerStatus.RestBreak, preferences: UserPreferences): Notification {
        val builder = NotificationCompat.Builder(context, NotificationChannels.BREAK)
            .setSmallIcon(R.drawable.ic_stat_vision)
            .setContentTitle(
                context.getString(
                    if (status.kind.isLong) R.string.break_alert_long_title else R.string.break_alert_title
                )
            )
            .setContentText(
                context.getString(
                    if (status.kind.isLong) R.string.notif_content_long_break else R.string.notif_content_break,
                    TimeFormatter.format(status.remainingSeconds)
                )
            )
            .setSubText(
                context.getString(
                    if (status.kind.isLong) R.string.break_alert_long_content else R.string.break_alert_content
                )
            )
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setSilent(!preferences.soundEnabled)
            .setOnlyAlertOnce(true)
            .setContentIntent(targets.breakPendingIntent())
            .setFullScreenIntent(targets.breakPendingIntent(), true)
            .setAutoCancel(true)
            // Posted once per break; the system counts down, so no per-second reposts.
            .setWhen(System.currentTimeMillis() + status.remainingSeconds * 1000L)
            .setShowWhen(true)
            .setUsesChronometer(true)
            .setChronometerCountDown(true)
        actionFactory.addBreakAlertActions(builder, status, preferences)
        return builder.build()
    }

    override fun notifyTimer(status: TimerStatus, snoozeMinutes: Int, strictMode: Boolean) {
        notificationManager.notify(NotificationChannels.TIMER_ID, buildTimerNotification(status, snoozeMinutes, strictMode))
    }

    override fun notifyBreakAlert(status: TimerStatus.RestBreak, preferences: UserPreferences) {
        notificationManager.notify(NotificationChannels.BREAK_ID, buildBreakAlertNotification(status, preferences))
    }

    override fun cancelBreakAlert() {
        notificationManager.cancel(NotificationChannels.BREAK_ID)
    }

    override fun cancelAll() {
        notificationManager.cancel(NotificationChannels.TIMER_ID)
        notificationManager.cancel(NotificationChannels.BREAK_ID)
    }
}
