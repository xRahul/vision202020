package `in`.rahulja.vision202020.platform.notification

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import `in`.rahulja.vision202020.R
import `in`.rahulja.vision202020.domain.settings.UserPreferences
import `in`.rahulja.vision202020.domain.timer.TimeFormatter
import `in`.rahulja.vision202020.domain.timer.TimerStatus
import `in`.rahulja.vision202020.service.VisionTimerService
import `in`.rahulja.vision202020.ui.breakui.BreakLauncher
import `in`.rahulja.vision202020.ui.main.MainActivity

class NotificationHelper(private val context: Context) {

    private val notificationManager =
        context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    private val contentFactory = NotificationContentFactory(context)
    private val actionFactory = NotificationActionFactory(context)

    fun createChannels() {
        // Channel for ongoing timer ticker (low importance, no intrusive sound every second)
        val timerChannel = NotificationChannel(
            CHANNEL_ID_TIMER,
            context.getString(R.string.channel_timer_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = context.getString(R.string.channel_timer_desc)
            setShowBadge(false)
        }

        // Break channel intentionally carries no sound/vibration. SoundAlertHelper owns
        // both so the "Sound" and "Vibration" preferences are the single source of truth.
        // Versioned id so existing installs pick up the silent configuration.
        val breakChannel = NotificationChannel(
            CHANNEL_ID_BREAK,
            context.getString(R.string.channel_break_name),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = context.getString(R.string.channel_break_desc)
            setSound(null, null)
            enableVibration(false)
        }

        notificationManager.deleteNotificationChannel(LEGACY_CHANNEL_ID_BREAK)
        notificationManager.createNotificationChannel(timerChannel)
        notificationManager.createNotificationChannel(breakChannel)
    }

    fun buildTimerNotification(status: TimerStatus, snoozeMinutes: Int = 5, strictMode: Boolean = false): Notification {
        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openAppPendingIntent = PendingIntent.getActivity(
            context,
            0,
            openAppIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val (title, contentText, isOngoing) = contentFactory.timerContent(status)
        val builder = NotificationCompat.Builder(context, CHANNEL_ID_TIMER)
            .setSmallIcon(R.drawable.ic_stat_vision)
            .setContentTitle(title)
            .setContentText(contentText)
            .setContentIntent(openAppPendingIntent)
            .setOngoing(isOngoing)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)

        actionFactory.addTimerActions(builder, status, strictMode, snoozeMinutes)
        return builder.build()
    }

    fun buildBreakAlertNotification(status: TimerStatus.RestBreak, preferences: UserPreferences): Notification {
        val fullScreenPendingIntent = BreakLauncher.pendingIntent(context)

        val builder = NotificationCompat.Builder(context, CHANNEL_ID_BREAK)
            .setSmallIcon(R.drawable.ic_stat_vision)
            .setContentTitle(
                context.getString(
                    if (status.isLongBreak) R.string.break_alert_long_title else R.string.break_alert_title
                )
            )
            .setContentText(
                context.getString(
                    if (status.isLongBreak) R.string.notif_content_long_break else R.string.notif_content_break,
                    TimeFormatter.format(status.remainingSeconds)
                )
            )
            .setSubText(
                context.getString(
                    if (status.isLongBreak) R.string.break_alert_long_content else R.string.break_alert_content
                )
            )
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setSilent(!preferences.soundEnabled)
            .setOnlyAlertOnce(true)
            .setFullScreenIntent(fullScreenPendingIntent, true)
            .setAutoCancel(true)
            // Posted once per break; the system counts down, so no per-second reposts.
            .setWhen(System.currentTimeMillis() + status.remainingSeconds * 1000L)
            .setShowWhen(true)
            .setUsesChronometer(true)
            .setChronometerCountDown(true)
        actionFactory.addBreakAlertActions(builder, status, preferences)
        return builder.build()
    }

    companion object {
        const val CHANNEL_ID_TIMER = "channel_vision_timer"
        const val CHANNEL_ID_BREAK = "channel_vision_break_v2"
        private const val LEGACY_CHANNEL_ID_BREAK = "channel_vision_break"
        const val NOTIFICATION_ID_TIMER = 101
        const val NOTIFICATION_ID_BREAK = 102

        fun formatTime(totalSeconds: Int): String = TimeFormatter.format(totalSeconds)
    }
}
