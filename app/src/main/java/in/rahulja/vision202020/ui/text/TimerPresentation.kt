package `in`.rahulja.vision202020.ui.text

import android.content.Context
import `in`.rahulja.vision202020.R
import `in`.rahulja.vision202020.domain.policy.BreakActionPolicy
import `in`.rahulja.vision202020.domain.timer.TimeFormatter
import `in`.rahulja.vision202020.domain.timer.TimerStatus

/**
 * Status-to-text presentation shared by glanceable surfaces (widget, tile):
 * titles and action labels derived from [TimerStatus] via [TimeFormatter] and
 * the strict-mode [BreakActionPolicy]. Single owner for these labels.
 */
object TimerPresentation {

    fun title(context: Context, status: TimerStatus): String = when (status) {
        is TimerStatus.Working -> context.getString(
            if (status.isScreenPaused) R.string.widget_paused else R.string.widget_remaining,
            TimeFormatter.format(status.remainingSeconds)
        )

        is TimerStatus.RestBreak -> if (status.kind.isLong) {
            context.getString(R.string.widget_long_break, TimeFormatter.format(status.remainingSeconds))
        } else {
            context.getString(R.string.widget_break, status.remainingSeconds)
        }

        is TimerStatus.Snoozed -> context.getString(
            R.string.widget_snoozed,
            TimeFormatter.format(status.remainingSeconds)
        )

        is TimerStatus.Idle -> context.getString(R.string.widget_idle)
    }

    fun actionLabel(context: Context, status: TimerStatus, strictMode: Boolean): String = context.getString(
        when (status) {
            is TimerStatus.Working -> if (status.isScreenPaused) R.string.widget_resume else R.string.action_pause

            // Strict mode never skips from a tap; the button opens the break screen instead.
            is TimerStatus.RestBreak -> if (
                BreakActionPolicy.tapAction(strictMode, status) == BreakActionPolicy.TapAction.OPEN_BREAK_SCREEN
            ) {
                R.string.widget_open_break
            } else {
                R.string.widget_skip
            }

            is TimerStatus.Snoozed -> R.string.widget_rest_now

            is TimerStatus.Idle -> R.string.widget_start
        }
    )
}
