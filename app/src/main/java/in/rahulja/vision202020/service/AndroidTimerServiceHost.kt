package `in`.rahulja.vision202020.service

import android.annotation.SuppressLint
import android.app.Service
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.PowerManager
import android.util.Log
import androidx.core.app.ServiceCompat
import `in`.rahulja.vision202020.domain.port.NotificationChannels
import `in`.rahulja.vision202020.domain.port.TimerServiceHost
import `in`.rahulja.vision202020.domain.timer.TimerStatus
import `in`.rahulja.vision202020.platform.notification.NotificationHelper

/** Android Service implementation of the controller's narrow host port. */
class AndroidTimerServiceHost(private val service: Service, private val notificationHelper: NotificationHelper) : TimerServiceHost {

    override val isScreenInteractive: Boolean
        get() = (service.getSystemService(Context.POWER_SERVICE) as? PowerManager)?.isInteractive ?: true

    @SuppressLint("InlinedApi") // SPECIAL_USE is masked to a safe value by ServiceCompat below API 34.
    override fun startForeground(status: TimerStatus, snoozeMinutes: Int, strictMode: Boolean): Boolean {
        val initialNotification = notificationHelper.buildTimerNotification(status, snoozeMinutes, strictMode)
        return try {
            ServiceCompat.startForeground(
                service,
                NotificationChannels.TIMER_ID,
                initialNotification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
            true
        } catch (e: IllegalStateException) {
            // ForegroundServiceStartNotAllowedException (API 31+) is a subclass: a sticky restart
            // from the background may be refused. Give up quietly instead of crashing.
            Log.w(TAG, "Foreground start denied; stopping", e)
            false
        }
    }

    override fun stopForeground() {
        service.stopForeground(Service.STOP_FOREGROUND_REMOVE)
    }

    override fun stopSelf() {
        service.stopSelf()
    }

    private companion object {
        const val TAG = "AndroidTimerServiceHost"
    }
}
