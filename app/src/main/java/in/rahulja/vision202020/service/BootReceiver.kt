package `in`.rahulja.vision202020.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import `in`.rahulja.vision202020.data.PreferencesRepositoryImpl
import `in`.rahulja.vision202020.data.SessionStore
import `in`.rahulja.vision202020.data.SessionWriteLane
import `in`.rahulja.vision202020.data.currentBootCount
import `in`.rahulja.vision202020.data.dataStore
import `in`.rahulja.vision202020.data.sessionDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

open class BootReceiver : BroadcastReceiver() {

    /** The in-flight work of the last broadcast; lets tests wait for completion instead of sleeping. */
    internal var workJob: Job? = null

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) return

        // goAsync() keeps the process alive until the preference read completes.
        val pendingResult = goAsync()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        workJob = scope.launch {
            try {
                // A DataStore IOException must end here, not crash the process from a detached coroutine.
                runCatchingCancellable { withTimeout(WORK_TIMEOUT_MS) { handle(context, action) } }
                    .onFailure { Log.w(TAG, "Boot work failed for $action", it) }
            } finally {
                pendingResult?.finish()
                scope.cancel()
            }
        }
    }

    internal open suspend fun handle(context: Context, action: String) {
        val sessionStore = SessionStore(context.applicationContext.sessionDataStore)
        val repository = PreferencesRepositoryImpl(context.applicationContext.dataStore)
        if (action == Intent.ACTION_BOOT_COMPLETED) {
            // elapsedRealtime restarted: any saved session is from the previous boot. Clear it
            // on the shared write lane so no older save can land after the clear. Clear FIRST,
            // before the preference read, so a read failure cannot skip the clear.
            withContext(SessionWriteLane.dispatcher) { runCatchingCancellable { sessionStore.clear() } }
            val prefs = repository.preferencesFlow.first()
            if (prefs.startOnBoot) {
                VisionTimerService.start(context)
            }
        } else if (action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            val prefs = repository.preferencesFlow.first()
            // App updated, not rebooted: boot count hasn't incremented. Don't restore the session
            // from the old boot — just start fresh if startOnBoot is enabled.
            if (prefs.startOnBoot) {
                VisionTimerService.start(context)
            }
        }
    }

    private companion object {
        const val TAG = "BootReceiver"

        /** A broadcast has about 10s; finish() must run before the system gives up on goAsync. */
        const val WORK_TIMEOUT_MS = 8_000L
    }
}
