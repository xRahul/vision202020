package `in`.rahulja.vision202020.domain.timer

/**
 * Shared status classification and formatting for glanceable surfaces (widget, tile).
 * Surfaces keep only their own string resources; state/kind/time branches live here.
 */
sealed interface StatusPresentation {
    data object Idle : StatusPresentation

    data class Working(val formattedTime: String, val isScreenPaused: Boolean) : StatusPresentation

    data class RestBreak(val kind: BreakKind, val remainingSeconds: Int, val formattedTime: String) : StatusPresentation

    data class Snoozed(val formattedTime: String) : StatusPresentation
}

fun TimerStatus.toStatusPresentation(): StatusPresentation = when (this) {
    is TimerStatus.Idle -> StatusPresentation.Idle

    is TimerStatus.Working -> StatusPresentation.Working(
        formattedTime = TimeFormatter.format(remainingSeconds),
        isScreenPaused = isScreenPaused
    )

    is TimerStatus.RestBreak -> StatusPresentation.RestBreak(
        kind = kind,
        remainingSeconds = remainingSeconds,
        formattedTime = TimeFormatter.format(remainingSeconds)
    )

    is TimerStatus.Snoozed -> StatusPresentation.Snoozed(
        formattedTime = TimeFormatter.format(remainingSeconds)
    )
}
