package `in`.rahulja.vision202020.app

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import `in`.rahulja.vision202020.platform.notification.NotificationTargets
import `in`.rahulja.vision202020.service.VisionTimerService
import `in`.rahulja.vision202020.ui.breakui.BreakActivity
import `in`.rahulja.vision202020.ui.main.MainActivity

/**
 * App-layer wiring of Android component destinations (Activities + service intents).
 * Platform surfaces depend on [NotificationTargets] or this class through [AppContainer],
 * never on UI or service internals directly.
 */
class AppNavigation(private val context: Context) : NotificationTargets {

    fun breakIntent(): Intent = Intent(context, BreakActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
    }

    fun mainIntent(flags: Int = 0): Intent = Intent(context, MainActivity::class.java).apply {
        addFlags(flags)
    }

    override fun openAppPendingIntent(): PendingIntent = PendingIntent.getActivity(
        context,
        0,
        Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        },
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    override fun breakPendingIntent(): PendingIntent = PendingIntent.getActivity(
        context,
        BREAK_REQUEST_CODE,
        breakIntent(),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    override fun servicePendingIntent(requestCode: Int, action: String): PendingIntent = PendingIntent.getForegroundService(
        context,
        requestCode,
        Intent(context, VisionTimerService::class.java).apply { this.action = action },
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    private companion object {
        const val BREAK_REQUEST_CODE = 5
    }
}
