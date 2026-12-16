package `in`.rahulja.vision202020.service

import `in`.rahulja.vision202020.domain.port.SessionRepository
import `in`.rahulja.vision202020.domain.settings.PreferencesRepository
import `in`.rahulja.vision202020.domain.settings.UserPreferences
import `in`.rahulja.vision202020.domain.snapshot.SessionSnapshot
import `in`.rahulja.vision202020.domain.util.runCatchingCancellable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Loads and validates the saved session plus the preferences that governed it,
 * bounded by the restore timeout so a hung DataStore cannot keep a
 * sticky-restarted service alive forever. Applying the outcome (stop/foreground/
 * ticker/delivery) stays with the controller, which owns that state.
 */
class SessionRestorer(
    private val sessionStore: SessionRepository,
    private val preferencesRepository: PreferencesRepository,
    private val bootCountProvider: () -> Int,
    private val elapsedRealtimeProvider: () -> Long
) {

    sealed interface Outcome {
        /** An explicit START/STOP superseded the restore; the controller must do nothing. */
        data object Superseded : Outcome

        /** The bounded reads timed out with no explicit command; nothing can be resumed. */
        data object TimedOut : Outcome

        data class Loaded(val snapshot: SessionSnapshot?, val preferences: UserPreferences?) : Outcome
    }

    fun restore(
        scope: CoroutineScope,
        beforeLoad: (suspend () -> Unit)?,
        beforePreferences: (suspend () -> Unit)?,
        explicitCommandReceived: () -> Boolean,
        onOutcome: (Outcome) -> Unit
    ): Job = scope.launch {
        // Bound both reads: a hung DataStore must not keep a sticky-restarted service
        // (already foreground) alive forever. Null + no explicit command = timeout.
        val loaded = withTimeoutOrNull(RESTORE_TIMEOUT_MS) {
            beforeLoad?.invoke()
            val snapshot = runCatchingCancellable {
                sessionStore.load(bootCountProvider(), elapsedRealtimeProvider())
            }.getOrNull()
            if (explicitCommandReceived()) return@withTimeoutOrNull null
            beforePreferences?.invoke()
            val prefs = runCatchingCancellable {
                preferencesRepository.preferencesFlow.first()
            }.getOrNull()
            if (explicitCommandReceived()) return@withTimeoutOrNull null
            snapshot to prefs
        }
        val outcome = when {
            loaded == null && explicitCommandReceived() -> Outcome.Superseded
            loaded == null -> Outcome.TimedOut
            else -> Outcome.Loaded(loaded.first, loaded.second)
        }
        onOutcome(outcome)
    }

    private companion object {
        const val RESTORE_TIMEOUT_MS = 4_000L
    }
}
