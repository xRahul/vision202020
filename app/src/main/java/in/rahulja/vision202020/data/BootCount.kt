package `in`.rahulja.vision202020.data

import android.content.Context
import android.provider.Settings
import android.util.Log

/** Boot counter that scopes a session snapshot to one boot; -1 if the ROM does not expose it. */
fun Context.currentBootCount(): Int {
    return try {
        Settings.Global.getInt(contentResolver, Settings.Global.BOOT_COUNT, -1)
    } catch (e: SecurityException) {
        // Some ROMs restrict access to BOOT_COUNT; treat as unavailable.
        Log.w("BootCount", "SecurityException reading BOOT_COUNT", e)
        -1
    }
}
