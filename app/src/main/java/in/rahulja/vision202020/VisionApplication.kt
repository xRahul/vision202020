package `in`.rahulja.vision202020

import android.app.Application
import `in`.rahulja.vision202020.app.AppContainer
import `in`.rahulja.vision202020.crash.CrashLogWriter
import `in`.rahulja.vision202020.domain.timer.TimerStateStoreImpl
import `in`.rahulja.vision202020.domain.util.runCatchingCancellable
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
    private val timerStateStoreImpl = TimerStateStoreImpl()

    /** Manual DI composition root wiring repositories, store, clock, commands and platform adapters. */
    val container: AppContainer by lazy { AppContainer(this, timerStateStoreImpl, applicationScope) }

    override fun onCreate() {
        super.onCreate()
        CrashLogWriter.install(this)
        container.notificationHelper.createChannels()
        applicationScope.launch {
            // Best effort: a failed legacy clear is retried on the next launch.
            runCatchingCancellable { container.clearLegacySession() }
        }
    }
}
