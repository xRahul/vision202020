package `in`.rahulja.vision202020.ui.text

import android.content.Context
import `in`.rahulja.vision202020.R
import `in`.rahulja.vision202020.domain.policy.BreakActionPolicy
import `in`.rahulja.vision202020.domain.timer.StatusPresentation
import `in`.rahulja.vision202020.domain.timer.TimerStatus
import `in`.rahulja.vision202020.domain.timer.toStatusPresentation

/**
 * Status-to-text presentation shared by glanceable surfaces (widget, tile):
 * titles and action labels derived from [StatusPresentation] and the strict-mode
 * [BreakActionPolicy]. Single owner for these labels.
 */
object TimerPresentation {

    fun title(context: Context, status: TimerStatus): String = when (val presentation = status.toStatusPresentation()) {
        StatusPresentation.Idle -> context.getString(R.string.widget_idle)

        is StatusPresentation.Working -> context.getString(
            if (presentation.isScreenPaused) R.string.widget_paused else R.string.widget_remaining,
            presentation.formattedTime
        )

        is StatusPresentation.RestBreak -> if (presentation.kind.isLong) {
            context.getString(R.string.widget_long_break, presentation.formattedTime)
        } else {
            context.getString(R.string.widget_break, presentation.remainingSeconds)
        }

        is StatusPresentation.Snoozed -> context.getString(
            R.string.widget_snoozed,
            presentation.formattedTime
        )
    }

    fun actionLabel(context: Context, status: TimerStatus, strictMode: Boolean): String = context.getString(
        when (val presentation = status.toStatusPresentation()) {
            StatusPresentation.Idle -> R.string.widget_start

            is StatusPresentation.Working -> if (presentation.isScreenPaused) R.string.widget_resume else R.string.action_pause

            is StatusPresentation.RestBreak ->
                if (BreakActionPolicy.tapAction(strictMode, status) == BreakActionPolicy.TapAction.OPEN_BREAK_SCREEN) {
                    R.string.widget_open_break
                } else {
                    R.string.widget_skip
                }

            is StatusPresentation.Snoozed -> R.string.widget_rest_now
        }
    )
}
