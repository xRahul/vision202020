package `in`.rahulja.vision202020

import android.app.Application
import `in`.rahulja.vision202020.app.AppContainer
import `in`.rahulja.vision202020.crash.CrashLogWriter
import `in`.rahulja.vision202020.data.preferences.dataStore
import `in`.rahulja.vision202020.domain.timer.TimerStateStoreImpl
import `in`.rahulja.vision202020.platform.notification.NotificationHelper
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

    /** The one shared timer-state store for the process; owned here so every component agrees. */
    val timerStateStoreImpl = TimerStateStoreImpl()

    /** Manual DI composition root wiring repositories, store, clock and commands. */
    val container: AppContainer by lazy { AppContainer(this, timerStateStoreImpl) }

    override fun onCreate() {
        super.onCreate()
        instance = this
        CrashLogWriter.install(this)
        NotificationHelper(this).createChannels()
        applicationScope.launch {
            // Best effort: a failed legacy clear is retried on the next launch.
            runCatchingCancellable { container.sessionStore.clearLegacy(dataStore) }
        }
    }

    companion object {
        /** Set in [onCreate] before any component runs; backs the service compatibility accessor. */
        @Volatile
        var instance: VisionApplication? = null
            private set
    }
}
