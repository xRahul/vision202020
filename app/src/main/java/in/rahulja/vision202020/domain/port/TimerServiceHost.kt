package `in`.rahulja.vision202020.domain.port

import `in`.rahulja.vision202020.domain.timer.TimerStatus

/**
 * Narrow host boundary for the Android Service lifecycle used by [TimerSessionController].
 * Implementations own Android foreground-service calls; the controller owns when to call them.
 */
interface TimerServiceHost {
    val isScreenInteractive: Boolean

    /**
     * Posts the foreground notification for [status]. Returns false when Android denies the
     * foreground start (IllegalStateException / ForegroundServiceStartNotAllowedException).
     */
    fun startForeground(status: TimerStatus, snoozeMinutes: Int, strictMode: Boolean): Boolean

    fun stopForeground()

    fun stopSelf()
}
