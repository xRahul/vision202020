package `in`.rahulja.vision202020.platform.notification

import android.app.PendingIntent

/** PendingIntent destinations for notification rows/actions, wired by the app composition root. */
interface NotificationTargets {
    fun openAppPendingIntent(): PendingIntent
    fun breakPendingIntent(): PendingIntent
    fun servicePendingIntent(requestCode: Int, action: String): PendingIntent
}
