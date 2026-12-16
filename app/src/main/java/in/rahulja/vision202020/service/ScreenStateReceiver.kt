package `in`.rahulja.vision202020.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import `in`.rahulja.vision202020.domain.port.ScreenStateSource

/** Android broadcast-backed screen/user-present source; registration is delegated by the controller. */
class ScreenStateReceiver(private val context: Context) : ScreenStateSource {

    private var receiver: BroadcastReceiver? = null

    override fun register(onScreenOn: () -> Unit, onScreenOff: () -> Unit, onUserPresent: () -> Unit) {
        if (receiver != null) return
        val newReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                when (intent?.action) {
                    Intent.ACTION_SCREEN_ON -> onScreenOn()
                    Intent.ACTION_SCREEN_OFF -> onScreenOff()
                    Intent.ACTION_USER_PRESENT -> onUserPresent()
                }
            }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        ContextCompat.registerReceiver(context, newReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        receiver = newReceiver
    }

    override fun unregister() {
        val current = receiver ?: return
        try {
            context.unregisterReceiver(current)
        } catch (e: IllegalArgumentException) {
            // Already unregistered
        }
        receiver = null
    }
}
