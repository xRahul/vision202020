package `in`.rahulja.vision202020.platform.device

import android.app.KeyguardManager
import android.content.Context
import `in`.rahulja.vision202020.domain.port.KeyguardState

/** KeyguardManager-backed keyguard visibility check. */
class AndroidKeyguardState(context: Context) : KeyguardState {
    private val keyguardManager = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager

    override val isKeyguardLocked: Boolean get() = keyguardManager?.isKeyguardLocked == true
}
