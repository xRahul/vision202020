package `in`.rahulja.vision202020

import android.app.Application
import `in`.rahulja.vision202020.crash.CrashLogWriter
import `in`.rahulja.vision202020.data.dataStore
import `in`.rahulja.vision202020.data.session.SessionStore
import `in`.rahulja.vision202020.data.session.sessionDataStore
import `in`.rahulja.vision202020.service.NotificationHelper
import `in`.rahulja.vision202020.service.runCatchingCancellable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class VisionApplication : Application() {

    /**
     * Process-lifetime scope. Widget refreshes and session persistence must finish even
     * when the foreground service is stopping or already destroyed.
     */
    val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        CrashLogWriter.install(this)
        NotificationHelper(this).createChannels()
        applicationScope.launch {
            // Best effort: a failed legacy clear is retried on the next launch.
            runCatchingCancellable { SessionStore(sessionDataStore).clearLegacy(dataStore) }
        }
    }
}
