package `in`.rahulja.vision202020.domain.port

import `in`.rahulja.vision202020.domain.settings.UserPreferences
import `in`.rahulja.vision202020.domain.timer.TimerStatus

/** Notification posting/cancel boundary used by delivery coordination. */
interface TimerNotifications {
    fun notifyTimer(status: TimerStatus, snoozeMinutes: Int, strictMode: Boolean)
    fun notifyBreakAlert(status: TimerStatus.RestBreak, preferences: UserPreferences)
    fun cancelBreakAlert()
    fun cancelAll()
}
