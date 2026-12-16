package `in`.rahulja.vision202020.platform.notification

import android.content.Context
import `in`.rahulja.vision202020.R
import `in`.rahulja.vision202020.domain.timer.TimeFormatter
import `in`.rahulja.vision202020.domain.timer.TimerStatus

/**
 * Notification copy: titles and content text per timer status. Branching on
 * status/break kind happens here and in [NotificationActionFactory] only.
 */
class NotificationContentFactory(private val context: Context) {

    fun timerContent(status: TimerStatus): Triple<String, String, Boolean> {
        val (title, contentText, isOngoing) = when (status) {
            is TimerStatus.Working -> {
                val timeStr = TimeFormatter.format(status.remainingSeconds)
                if (status.isScreenPaused) {
                    Triple(
                        context.getString(R.string.notif_title_paused),
                        context.getString(R.string.notif_content_paused, timeStr),
                        true
                    )
                } else {
                    Triple(
                        context.getString(R.string.notif_title_working),
                        context.getString(R.string.notif_content_working, timeStr),
                        true
                    )
                }
            }

            is TimerStatus.RestBreak -> if (status.kind.isLong) {
                Triple(
                    context.getString(R.string.notif_title_long_break),
                    context.getString(R.string.notif_content_long_break, TimeFormatter.format(status.remainingSeconds)),
                    true
                )
            } else {
                Triple(
                    context.getString(R.string.notif_title_break),
                    context.getString(R.string.notif_content_break, TimeFormatter.format(status.remainingSeconds)),
                    true
                )
            }

            is TimerStatus.Snoozed -> Triple(
                context.getString(R.string.notif_title_snoozed),
                context.getString(R.string.notif_content_snoozed, TimeFormatter.format(status.remainingSeconds)),
                true
            )

            is TimerStatus.Idle -> Triple(
                context.getString(R.string.notif_title_idle),
                context.getString(R.string.notif_content_idle),
                false
            )
        }
        return Triple(title, contentText, isOngoing)
    }
}
