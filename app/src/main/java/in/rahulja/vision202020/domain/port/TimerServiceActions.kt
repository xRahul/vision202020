package `in`.rahulja.vision202020.domain.port

/** Stable service intent action strings and extras (API contract). */
object TimerServiceActions {
    const val START = "in.rahulja.vision202020.action.START"
    const val RESTORE = "in.rahulja.vision202020.action.RESTORE"
    const val PAUSE = "in.rahulja.vision202020.action.PAUSE"
    const val RESUME = "in.rahulja.vision202020.action.RESUME"
    const val RESET = "in.rahulja.vision202020.action.RESET"
    const val STOP = "in.rahulja.vision202020.action.STOP"
    const val SNOOZE = "in.rahulja.vision202020.action.SNOOZE"
    const val TRIGGER_BREAK = "in.rahulja.vision202020.action.TRIGGER_BREAK"
    const val COMPLETE_BREAK = "in.rahulja.vision202020.action.COMPLETE_BREAK"
    const val TOGGLE = "in.rahulja.vision202020.action.TOGGLE"
    const val EXTRA_FROM_BREAK_UI = "in.rahulja.vision202020.extra.FROM_BREAK_UI"
}
